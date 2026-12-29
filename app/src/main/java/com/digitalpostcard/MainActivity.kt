package com.digitalpostcard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.digitalpostcard.ui.ComposerScreen
import com.digitalpostcard.ui.ComposerViewModel
import com.digitalpostcard.ui.theme.DigitalPostcardTheme
import com.digitalpostcard.work.FcmTokenSyncWorker
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging

class MainActivity : ComponentActivity() {

    private val viewModel: ComposerViewModel by viewModels {
        val container = (application as PostcardApplication).container
        ComposerViewModel.Factory(
            appContext = applicationContext,
            receiptStore = container.receiptStore,
            cloudRepository = container.cloudRepository
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        syncFcmTokenIfFirebaseReady()

        val container = (application as PostcardApplication).container
        setContent {
            DigitalPostcardTheme {
                com.digitalpostcard.ui.MainTabsScreen(
                    viewModel = viewModel,
                    bleManager = container.bleTransferManager,
                    settingsStore = container.settingsStore
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshRemoteStatus(silentIfUnconfigured = true)
    }

    private fun syncFcmTokenIfFirebaseReady() {
        if (FirebaseApp.getApps(this).isEmpty()) return
        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                if (!token.isNullOrBlank()) {
                    FcmTokenSyncWorker.enqueue(applicationContext, token)
                }
            }
        }
    }
}
