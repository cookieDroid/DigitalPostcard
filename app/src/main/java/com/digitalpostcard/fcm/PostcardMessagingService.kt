package com.digitalpostcard.fcm

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.digitalpostcard.MainActivity
import com.digitalpostcard.PostcardApplication
import com.digitalpostcard.R
import com.digitalpostcard.config.DeviceConfig
import com.digitalpostcard.data.ReceiptStatus
import com.digitalpostcard.work.FcmTokenSyncWorker
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.runBlocking

class PostcardMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        FcmTokenSyncWorker.enqueue(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val postcardId = data["postcard_id"].orEmpty()
        val status = ReceiptStatus.fromWireValue(data["status"]) ?: return
        val ts = data["ts"]?.toLongOrNull() ?: (System.currentTimeMillis() / 1000L)

        val container = (applicationContext as PostcardApplication).container
        runBlocking {
            container.receiptStore.applyStatus(
                postcardId = postcardId,
                status = status,
                timestampEpochSeconds = ts
            )
        }

        // "delivered" is silent data-only. Only "seen" posts a user-visible notification.
        if (status == ReceiptStatus.SEEN) {
            showSeenNotification(postcardId)
        }
    }

    private fun showSeenNotification(postcardId: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, DeviceConfig.RECEIPT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Postcard opened")
            .setContentText("Tap received from ${DeviceConfig.DEVICE_ID}")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(this).notify(
            postcardId.hashCode(),
            notification
        )
    }
}
