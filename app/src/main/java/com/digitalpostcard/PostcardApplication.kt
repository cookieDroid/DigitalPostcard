package com.digitalpostcard

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.digitalpostcard.ble.BleTransferManager
import com.digitalpostcard.config.DeviceConfig
import com.digitalpostcard.data.AwsPostcardCloudRepository
import com.digitalpostcard.data.PostcardCloudRepository
import com.digitalpostcard.data.ReceiptStore
import com.digitalpostcard.data.SettingsStore
import com.digitalpostcard.log.AppLogger
import com.digitalpostcard.work.MidnightCardWorker

class AppContainer(context: Context) {
    val settingsStore: SettingsStore = SettingsStore(context.applicationContext)
    val receiptStore: ReceiptStore = ReceiptStore(context.applicationContext)
    val cloudRepository: PostcardCloudRepository = AwsPostcardCloudRepository(settingsStore)
    val bleTransferManager: BleTransferManager = BleTransferManager(context.applicationContext)
}

class PostcardApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createReceiptNotificationChannel()
        AppLogger.i("APP", "Digital Postcard started (device=${DeviceConfig.DEVICE_ID})")
        MidnightCardWorker.scheduleNextMidnight(this)
    }

    private fun createReceiptNotificationChannel() {
        val channel = NotificationChannel(
            DeviceConfig.RECEIPT_CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.notification_channel_description)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(channel)
    }
}
