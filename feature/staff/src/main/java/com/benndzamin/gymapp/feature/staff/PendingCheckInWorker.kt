package com.benndzamin.gymapp.feature.staff

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.benndzamin.gymapp.core.data.di.FUNCTIONS_REGION
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

/**
 * Sken napravljen bez interneta. Šalje se serveru čim se mreža vrati.
 * Server provjerava kod za vrijeme SKENIRANJA (scannedAt), a isti requestId ne upisuje dva ulaska.
 */
class PendingCheckInWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val payload = inputData.getString(KEY_PAYLOAD)
        val uid = inputData.getString(KEY_UID)
        val requestId = inputData.getString(KEY_REQUEST_ID) ?: return Result.failure()
        val scannedAt = inputData.getLong(KEY_SCANNED_AT, System.currentTimeMillis())
        val data = buildMap<String, Any> {
            payload?.let { put("payload", it) }
            uid?.let { put("uid", it) }
            put("requestId", requestId)
            put("scannedAt", scannedAt)
        }
        return runCatching {
            FirebaseFunctions.getInstance(FUNCTIONS_REGION).getHttpsCallable("checkIn").call(data).await()
        }.fold(onSuccess = { Result.success() }, onFailure = { if (runAttemptCount < 20) Result.retry() else Result.failure() })
    }

    companion object {
        private const val KEY_PAYLOAD = "payload"
        private const val KEY_UID = "uid"
        private const val KEY_REQUEST_ID = "requestId"
        private const val KEY_SCANNED_AT = "scannedAt"

        fun enqueue(context: Context, payload: String?, uid: String?, requestId: String, scannedAt: Long) {
            val request = OneTimeWorkRequestBuilder<PendingCheckInWorker>()
                .setInputData(
                    workDataOf(
                        KEY_PAYLOAD to payload,
                        KEY_UID to uid,
                        KEY_REQUEST_ID to requestId,
                        KEY_SCANNED_AT to scannedAt,
                    ),
                )
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("checkin-$requestId", ExistingWorkPolicy.KEEP, request)
        }
    }
}
