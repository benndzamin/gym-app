package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.model.CheckIn
import com.benndzamin.gymapp.core.data.model.CheckInMember
import com.benndzamin.gymapp.core.data.model.CheckInResult
import com.benndzamin.gymapp.core.data.model.CheckInStatus
import com.benndzamin.gymapp.core.data.util.parseStatus
import com.benndzamin.gymapp.core.data.util.snapshots
import com.benndzamin.gymapp.core.data.util.toCheckIn
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/** Ulazi u teretanu: provjera QR koda, prisutni, današnji ulazi. */
@Singleton
class CheckInRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val functions: FirebaseFunctions,
) {
    /**
     * Pošalji sken serveru. [payload] je sadržaj QR koda; za ručni unos proslijedi [memberUid].
     * [requestId] mora biti jedinstven po skenu (isti id = isti rezultat, sigurno za ponavljanje).
     */
    suspend fun checkIn(payload: String?, memberUid: String?, requestId: String, scannedAt: Long): CheckInResult {
        val data = buildMap<String, Any> {
            if (payload != null) put("payload", payload)
            if (memberUid != null) put("uid", memberUid)
            put("requestId", requestId)
            put("scannedAt", scannedAt)
        }
        val res = functions.getHttpsCallable("checkIn").call(data).await().data as Map<*, *>
        val m = res["member"] as? Map<*, *>
        return CheckInResult(
            status = parseStatus(res["result"] as? String),
            reason = res["reason"] as? String,
            member = m?.let {
                CheckInMember(
                    uid = it["uid"] as? String ?: "",
                    name = it["name"] as? String ?: "",
                    memberNo = (it["memberNo"] as? Number)?.toLong(),
                    planName = it["planName"] as? String,
                    activeUntil = (it["activeUntil"] as? Number)?.toLong(),
                )
            },
            previousAt = (res["previousAt"] as? Number)?.toLong(),
            at = (res["at"] as? Number)?.toLong() ?: scannedAt,
        )
    }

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

        fun startOfDay(daysAgo: Long): Long =
            LocalDate.now().minusDays(daysAgo).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}
