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
import com.digitalpostcard.PostcardApplication
import com.digitalpostcard.config.DeviceConfig
import com.digitalpostcard.data.MetadataEncoder
import com.digitalpostcard.log.AppLogger
import com.digitalpostcard.render.DailyCardRenderer
import com.digitalpostcard.render.DailyQuoteProvider
import com.digitalpostcard.render.Rgb565Encoder
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Generates and uploads the daily 240x320 Date Card and Calendar Month Card to S3.
 * Each bitmap is immediately recycled after RGB565 encoding (no image retention in memory).
 */
class MidnightCardWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val today = LocalDate.now()
        AppLogger.i("DAILY", "MidnightCardWorker started for $today")

        val container = (applicationContext as PostcardApplication).container
        val settings = container.settingsStore.current()
        if (!settings.isConfigured()) {
            AppLogger.w("DAILY", "Skipped upload: AWS is not configured in Settings tab")
            scheduleNextMidnight(applicationContext)
            return Result.failure()
        }
        return try {
            val quote = DailyQuoteProvider.fetchForDate(today)
            val dateIso = today.toString()

            // 1. Render & encode Date Card, then immediately recycle bitmap
            val dateBytes = run {
                val bmp = DailyCardRenderer.renderDateCard(today, quote, DeviceConfig.DEFAULT_COLOR_INT)
                val encoded = Rgb565Encoder.encodeBitmapToRgb565Be(bmp)
                bmp.recycle()
                encoded
            }
            AppLogger.v("DAILY", "Date card encoded (${dateBytes.size} bytes), bitmap recycled")

            container.cloudRepository.uploadDailyCard(
                key = DeviceConfig.DAILY_DATE_KEY,
                rgb565Bytes = dateBytes,
                metadata = mapOf(
                    "slot" to "date",
                    "date" to dateIso,
                    "quote" to MetadataEncoder.encodeMetadataValue(quote.text.take(120)),
                    "author" to MetadataEncoder.encodeMetadataValue(quote.author.take(40)),
                    "quote_source" to if (quote.isFromOnline) "online" else "offline",
                    "width" to DeviceConfig.CARD_W.toString(),
                    "height" to DeviceConfig.CARD_H.toString(),
                    "format" to "rgb565be"
                )
            )
            AppLogger.i("AWS", "Uploaded ${DeviceConfig.DAILY_DATE_KEY}")

            // 2. Render & encode Month Card, then immediately recycle bitmap
            val monthBytes = run {
                val bmp = DailyCardRenderer.renderMonthCard(today, DeviceConfig.DEFAULT_COLOR_INT)
                val encoded = Rgb565Encoder.encodeBitmapToRgb565Be(bmp)
                bmp.recycle()
                encoded
            }
            AppLogger.v("DAILY", "Month card encoded (${monthBytes.size} bytes), bitmap recycled")

            container.cloudRepository.uploadDailyCard(
                key = DeviceConfig.DAILY_MONTH_KEY,
                rgb565Bytes = monthBytes,
                metadata = mapOf(
                    "slot" to "month",
                    "date" to dateIso,
                    "width" to DeviceConfig.CARD_W.toString(),
                    "height" to DeviceConfig.CARD_H.toString(),
                    "format" to "rgb565be"
                )
            )
            AppLogger.i("AWS", "Uploaded ${DeviceConfig.DAILY_MONTH_KEY}")

            scheduleNextMidnight(applicationContext)
            AppLogger.i("DAILY", "Daily cards synced successfully for $dateIso")
            Result.success()
        } catch (e: Exception) {
            AppLogger.e("DAILY", "Daily card sync failed: ${e.localizedMessage ?: "unknown"}")
            if (runAttemptCount >= 4) {
                scheduleNextMidnight(applicationContext)
                Result.failure()
            } else {
                Result.retry()
            }
        }
    }

    companion object {
        const val UNIQUE_SCHEDULE_NAME = "midnight_daily_cards"
        const val UNIQUE_MANUAL_NAME = "manual_daily_cards"

        fun delayUntilNextMidnightMinutes(): Long {
            val now = LocalDateTime.now()
            val next = LocalDateTime.of(now.toLocalDate().plusDays(1), LocalTime.of(0, 1))
            return Duration.between(now, next).toMinutes().coerceAtLeast(1L)
        }

        fun scheduleNextMidnight(context: Context) {
            val delayMin = delayUntilNextMidnightMinutes()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<MidnightCardWorker>()
                .setInitialDelay(delayMin, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_SCHEDULE_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
            AppLogger.i("DAILY", "Scheduled next midnight sync in ${delayMin}m")
        }

        fun cancelSchedule(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_SCHEDULE_NAME)
            AppLogger.i("DAILY", "Cancelled midnight auto-sync schedule")
        }

        fun runNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<MidnightCardWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_MANUAL_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
            AppLogger.i("DAILY", "Enqueued manual daily card sync")
        }
    }
}
