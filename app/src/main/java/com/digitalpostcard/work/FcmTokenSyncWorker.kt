package com.digitalpostcard.work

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
import com.digitalpostcard.PostcardApplication
import com.digitalpostcard.config.DeviceConfig
import java.util.concurrent.TimeUnit

class FcmTokenSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        if (!DeviceConfig.isConfigured()) return Result.failure()
        val token = inputData.getString(KEY_FCM_TOKEN) ?: return Result.failure()
        if (token.isBlank()) return Result.failure()

        val container = (applicationContext as PostcardApplication).container
        return try {
            container.cloudRepository.uploadFcmToken(token)
            Result.success()
        } catch (_: Exception) {
            if (runAttemptCount >= 5) Result.failure() else Result.retry()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "fcm_token_sync"
        const val KEY_FCM_TOKEN = "fcm_token"

        fun enqueue(context: Context, token: String) {
            if (token.isBlank() || !DeviceConfig.isConfigured()) return
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<FcmTokenSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .setInputData(workDataOf(KEY_FCM_TOKEN to token))
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
