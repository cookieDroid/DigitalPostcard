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
import com.digitalpostcard.data.ReceiptStatus
import java.io.File
import java.util.concurrent.TimeUnit

class PostcardUploadWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as PostcardApplication).container
        val postcardId = inputData.getString(KEY_POSTCARD_ID) ?: return Result.failure()
        val filePath = inputData.getString(KEY_FILE_PATH) ?: return Result.failure()
        val title = inputData.getString(KEY_TITLE).orEmpty()
        val subtitle = inputData.getString(KEY_SUBTITLE).orEmpty()
        val note = inputData.getString(KEY_NOTE).orEmpty()

        if (!container.settingsStore.current().isConfigured()) {
            container.receiptStore.setError(
                postcardId,
                "AWS not configured. Update values in Settings tab."
            )
            return Result.failure()
        }

        val payloadFile = File(filePath)
        if (!payloadFile.exists()) {
            container.receiptStore.setError(postcardId, "Queued postcard file missing.")
            return Result.failure()
        }

        return try {
            val bytes = payloadFile.readBytes()
            container.cloudRepository.uploadPostcard(
                postcardId = postcardId,
                rgb565Bytes = bytes,
                title = title,
                subtitle = subtitle,
                note = note
            )
            payloadFile.delete()
            container.receiptStore.applyStatus(
                postcardId = postcardId,
                status = ReceiptStatus.UPLOADED,
                timestampEpochSeconds = System.currentTimeMillis() / 1000L
            )
            Result.success()
        } catch (e: Exception) {
            val msg = e.localizedMessage?.take(80) ?: "Upload failed"
            container.receiptStore.setError(postcardId, "Retry needed: $msg")
            if (runAttemptCount >= MAX_RETRIES) {
                Result.failure()
            } else {
                Result.retry()
            }
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "postcard_upload"
        const val KEY_FILE_PATH = "file_path"
        const val KEY_POSTCARD_ID = "postcard_id"
        const val KEY_TITLE = "title"
        const val KEY_SUBTITLE = "subtitle"
        const val KEY_NOTE = "note"
        private const val MAX_RETRIES = 5

        fun enqueue(
            context: Context,
            filePath: String,
            postcardId: String,
            title: String,
            subtitle: String,
            note: String
        ) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<PostcardUploadWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .setInputData(
                    workDataOf(
                        KEY_FILE_PATH to filePath,
                        KEY_POSTCARD_ID to postcardId,
                        KEY_TITLE to title,
                        KEY_SUBTITLE to subtitle,
                        KEY_NOTE to note
                    )
                )
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
