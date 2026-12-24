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
import com.benndzamin.gymapp.core.data.repo.CheckInRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/**
 * Sken napravljen bez interneta. Provjerava se i upisuje čim se mreža vrati.
 * Kod se provjerava za vrijeme SKENIRANJA (scannedAt), a isti requestId ne upisuje dva ulaska.
 */
class PendingCheckInWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun checkIns(): CheckInRepository
    }

    override suspend fun doWork(): Result {
        val payload = inputData.getString(KEY_PAYLOAD)
        val uid = inputData.getString(KEY_UID)
        val requestId = inputData.getString(KEY_REQUEST_ID) ?: return Result.failure()
        val gymId = inputData.getString(KEY_GYM_ID) ?: return Result.failure()
        val scannedAt = inputData.getLong(KEY_SCANNED_AT, System.currentTimeMillis())
        val checkIns = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java).checkIns()
        return runCatching { checkIns.checkIn(payload, uid, requestId, scannedAt, gymId) }
            .fold(onSuccess = { Result.success() }, onFailure = { if (runAttemptCount < 20) Result.retry() else Result.failure() })
    }

    companion object {
        private const val KEY_PAYLOAD = "payload"
        private const val KEY_UID = "uid"
        private const val KEY_GYM_ID = "gymId"
        private const val KEY_REQUEST_ID = "requestId"
        private const val KEY_SCANNED_AT = "scannedAt"

        fun enqueue(context: Context, gymId: String, payload: String?, uid: String?, requestId: String, scannedAt: Long) {
            val request = OneTimeWorkRequestBuilder<PendingCheckInWorker>()
                .setInputData(
                    workDataOf(
                        KEY_GYM_ID to gymId,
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
