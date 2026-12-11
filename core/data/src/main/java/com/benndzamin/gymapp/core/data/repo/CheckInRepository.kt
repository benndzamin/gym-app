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
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Ulazi u teretanu: provjera QR koda, prisutni, današnji ulazi. */
@Singleton
class CheckInRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) {
    /**
     * Provjerava sken na telefonu radnika i upisuje ulaz. [payload] je sadržaj QR koda; za ručni
     * unos proslijedi [memberUid]. Isti [requestId] vraća isti rezultat (sigurno za ponavljanje).
     * Bez mreže baca grešku, pa pozivalac sken odgađa.
     */
    suspend fun checkIn(payload: String?, memberUid: String?, requestId: String, scannedAt: Long): CheckInResult {
        var code: String? = null
        val uid = if (payload != null) {
            val parsed = Totp.parsePayload(payload)
                ?: return CheckInResult(CheckInStatus.DENIED, "Ovo nije QR kod ove teretane.", null, null, scannedAt)
            code = parsed.second
            parsed.first
        } else {
            memberUid ?: error("Član nije odabran.")
        }
        return withTimeout(TIMEOUT_MS) { record(uid, code, requestId, scannedAt) }
    }

    private suspend fun record(uid: String, code: String?, requestId: String, scannedAt: Long): CheckInResult {
        val staffUid = auth.currentUser?.uid ?: error("Nisi prijavljen.")
        val staffName = db.collection("users").document(staffUid).get().await().str("name")

        val previousAt = db.collection("checkins")
            .whereEqualTo("uid", uid)
            .whereGreaterThanOrEqualTo("at", Timestamp(Date(scannedAt - PRESENCE_MINUTES * 60_000L)))
            .orderBy("at", Query.Direction.DESCENDING)
            .limit(5)
            .get(Source.SERVER)
            .await()
            .documents
            .firstOrNull { it.id != requestId && it.getString("result") != "denied" }
            ?.millis("at")

        val checkInRef = db.collection("checkins").document(requestId)
        val userRef = db.collection("users").document(uid)
        val secretRef = db.collection("qrSecrets").document(uid)

        return db.runTransaction { tx ->
            val existing = tx.get(checkInRef)
            val user = tx.get(userRef)
            val member = if (user.exists()) user.toMember() else null
            if (existing.exists()) {
                return@runTransaction CheckInResult(
                    status = parseStatus(existing.getString("result")),
                    reason = existing.getString("reason"),
                    member = member,
                    previousAt = existing.millis("previousAt"),
                    at = existing.millis("at") ?: scannedAt,
                )
            }
            val secretDoc = if (code != null) tx.get(secretRef) else null

            var status = CheckInStatus.ALLOWED
            var reason: String? = null
            var usedStep: Long? = null

            if (member == null) {
                status = CheckInStatus.DENIED
                reason = "Član nije pronađen."
            } else if (code != null) {
                val secret = secretDoc?.getString("secret")?.let { Base64.decode(it, Base64.NO_WRAP) }
                usedStep = secret?.let { Totp.matchStep(it, code, scannedAt) }
                val lastStep = secretDoc?.getLong("lastStep") ?: 0L
                if (usedStep == null) {
                    status = CheckInStatus.DENIED
                    reason = "Kod nije važeći ili je istekao. Neka član osvježi QR."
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
            CheckInResult(status, reason, member, previousAt, scannedAt)
        }.await()
    }

    private fun DocumentSnapshot.toMember() = CheckInMember(
        uid = id,
        name = str("name"),
        memberNo = getLong("memberNo"),
        planName = getString("planName"),
        activeUntil = millis("activeUntil"),
    )

    /** Ko je trenutno u teretani: skenirani (i pušteni) u zadnjih [minutes] minuta. Vide samo radnik i admin. */
    fun presentNow(minutes: Int = PRESENCE_MINUTES): Flow<List<CheckIn>> {
        val since = Timestamp(Date(System.currentTimeMillis() - minutes * 60_000L))
        return db.collection("checkins")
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
        db.collection("checkins")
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
