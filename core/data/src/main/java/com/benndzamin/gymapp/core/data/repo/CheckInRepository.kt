package com.benndzamin.gymapp.core.data.repo

import android.util.Base64
import com.benndzamin.gymapp.core.data.model.CheckIn
import com.benndzamin.gymapp.core.data.model.CheckInMember
import com.benndzamin.gymapp.core.data.model.CheckInResult
import com.benndzamin.gymapp.core.data.model.CheckInStatus
import com.benndzamin.gymapp.core.data.qr.Totp
import com.benndzamin.gymapp.core.data.util.millis
import com.benndzamin.gymapp.core.data.util.parseStatus
import com.benndzamin.gymapp.core.data.util.snapshots
import com.benndzamin.gymapp.core.data.util.str
import com.benndzamin.gymapp.core.data.util.toCheckIn
import com.benndzamin.gymapp.core.domain.EntryCode
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** Ulazi u teretanu: provjera QR koda, prisutni, današnji ulazi. */
@Singleton
class CheckInRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val session: SessionStore,
) {
    private val checkInsRef get() = db.collection("gyms").document(session.gymId).collection("checkins")

    /**
     * Provjerava sken na telefonu radnika i upisuje ulaz. [payload] je sadržaj QR ili bar koda; za ručni
     * unos proslijedi [memberUid]. Isti [requestId] vraća isti rezultat (sigurno za ponavljanje).
     * Bez mreže baca grešku, pa pozivalac sken odgađa i kasnije šalje s istim [gymId].
     */
    suspend fun checkIn(
        payload: String?,
        memberUid: String?,
        requestId: String,
        scannedAt: Long,
        gymId: String = session.gymId,
    ): CheckInResult = withTimeout(TIMEOUT_MS) {
        val gymRef = db.collection("gyms").document(gymId)
        if (payload == null) {
            return@withTimeout record(gymRef, memberUid ?: error("Član nije odabran."), null, requestId, scannedAt)
        }
        when (val entry = EntryCode.parse(payload)) {
            null -> denied("Ovo nije kod iz ove aplikacije.", scannedAt)
            is EntryCode.ByUid -> record(gymRef, entry.uid, entry.code, requestId, scannedAt)
            is EntryCode.ByMemberNo -> {
                val uid = gymRef.collection("members").whereEqualTo("memberNo", entry.memberNo).limit(1)
                    .get(Source.SERVER).await().documents.firstOrNull()?.id
                if (uid == null) denied("Nema člana s ovim brojem.", scannedAt) else record(gymRef, uid, entry.code, requestId, scannedAt)
            }
        }
    }

    private fun denied(reason: String, at: Long) =
        CheckInResult(status = CheckInStatus.DENIED, reason = reason, member = null, previousAt = null, at = at)

    private suspend fun record(
        gymRef: DocumentReference,
        uid: String,
        code: String?,
        requestId: String,
        scannedAt: Long,
    ): CheckInResult {
        val staffUid = auth.currentUser?.uid ?: error("Nisi prijavljen.")
        val staffName = gymRef.collection("staff").document(staffUid).get().await().str("name")
        val checkIns = gymRef.collection("checkins")

        val previousAt = checkIns
            .whereEqualTo("uid", uid)
            .whereGreaterThanOrEqualTo("at", Timestamp(Date(scannedAt - PRESENCE_MINUTES * 60_000L)))
            .orderBy("at", Query.Direction.DESCENDING)
            .limit(5)
            .get(Source.SERVER)
            .await()
            .documents
            .firstOrNull { it.id != requestId && it.getString("result") != "denied" }
            ?.millis("at")

        val checkInRef = checkIns.document(requestId)
        val memberRef = gymRef.collection("members").document(uid)
        val blockedRef = db.collection("blocked").document(uid)
        val secretRef = db.collection("qrSecrets").document(uid)

        return db.runTransaction { tx ->
            val existing = tx.get(checkInRef)
            val memberDoc = tx.get(memberRef)
            val member = if (memberDoc.exists()) memberDoc.toCheckInMember() else null
            if (existing.exists()) {
                return@runTransaction CheckInResult(
                    status = parseStatus(existing.getString("result")),
                    reason = existing.getString("reason"),
                    member = member,
                    previousAt = existing.millis("previousAt"),
                    at = existing.millis("at") ?: scannedAt,
                )
            }
            // Ključ smije čitati samo osoblje teretane čiji je član, pa se za ostale i ne traži.
            val secretDoc = if (code != null && member != null) tx.get(secretRef) else null
            val isBlocked = tx.get(blockedRef).exists()

            var status = CheckInStatus.ALLOWED
            var reason: String? = null
            var usedStep: Long? = null

            if (member == null) {
                status = CheckInStatus.DENIED
                reason = "Još nije član. Dodaj člana i upiši uplatu."
            } else if (isBlocked) {
                status = CheckInStatus.DENIED
                reason = "Račun ovog člana je blokiran."
            } else if (code != null) {
                val secret = secretDoc?.getString("secret")?.let { Base64.decode(it, Base64.NO_WRAP) }
                usedStep = secret?.let { Totp.matchStep(it, code, scannedAt) }
                val lastStep = secretDoc?.getLong("lastStep") ?: 0L
                if (usedStep == null) {
                    status = CheckInStatus.DENIED
                    reason = "Kod nije važeći ili je istekao. Neka član otvori aplikaciju i pokaže novi kod."
                } else if (usedStep <= lastStep) {
                    status = CheckInStatus.DENIED
                    reason = "Ovaj kod je već iskorišten."
                }
            }

            if (status != CheckInStatus.DENIED && member != null) {
                val activeUntil = member.activeUntil
                if (activeUntil == null || activeUntil < scannedAt) {
                    status = CheckInStatus.DENIED
                    reason = if (activeUntil == null) {
                        "Članarina nije aktivirana."
                    } else {
                        "Članarina istekla ${SimpleDateFormat("d.M.yyyy.", Locale.ROOT).format(Date(activeUntil))}"
                    }
                }
            }

            if (status == CheckInStatus.ALLOWED && previousAt != null) {
                status = CheckInStatus.REPEAT
                reason = "Član je već ušao u zadnjih 90 minuta."
            }

            if (usedStep != null && status != CheckInStatus.DENIED) tx.update(secretRef, "lastStep", usedStep)
            tx.set(
                checkInRef,
                mapOf(
                    "uid" to uid,
                    "name" to (member?.name ?: ""),
                    "planName" to member?.planName,
                    "at" to Timestamp(Date(scannedAt)),
                    "previousAt" to previousAt?.let { Timestamp(Date(it)) },
                    "staffUid" to staffUid,
                    "staffName" to staffName,
                    "result" to status.name.lowercase(Locale.ROOT),
                    "reason" to reason,
                    "manual" to (code == null),
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            CheckInResult(
                status = status,
                reason = reason,
                member = member,
                newPersonUid = uid.takeIf { member == null },
                previousAt = previousAt,
                at = scannedAt,
            )
        }.await()
    }

    private fun DocumentSnapshot.toCheckInMember() = CheckInMember(
        uid = id,
        name = str("name"),
        memberNo = getLong("memberNo"),
        planName = getString("planName"),
        activeUntil = millis("activeUntil"),
    )

    /** Ko je trenutno u teretani: skenirani (i pušteni) u zadnjih [minutes] minuta. Vide samo radnik i admin. */
    fun presentNow(minutes: Int = PRESENCE_MINUTES): Flow<List<CheckIn>> {
        val since = Timestamp(Date(System.currentTimeMillis() - minutes * 60_000L))
        return checkInsRef
            .whereGreaterThanOrEqualTo("at", since)
            .orderBy("at", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap ->
                snap.documents.map { it.toCheckIn() }
                    .filter { it.status != CheckInStatus.DENIED }
                    .distinctBy { it.uid }
            }
    }

    fun today(): Flow<List<CheckIn>> = since(startOfDay(0))

    /** Ulazi od [fromMillis] do sada (za statistiku). */
    fun since(fromMillis: Long): Flow<List<CheckIn>> =
        checkInsRef
            .whereGreaterThanOrEqualTo("at", Timestamp(Date(fromMillis)))
            .orderBy("at", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.map { it.toCheckIn() } }

    companion object {
        const val PRESENCE_MINUTES = 90
        private const val TIMEOUT_MS = 15_000L

        fun startOfDay(daysAgo: Long): Long =
            LocalDate.now().minusDays(daysAgo).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}
