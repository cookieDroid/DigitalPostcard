package com.digitalpostcard.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.digitalpostcard.config.DeviceConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class AppSettings(
    val deviceId: String = DeviceConfig.DEVICE_ID,
    val awsRegion: String = DeviceConfig.AWS_REGION,
    val s3Bucket: String = DeviceConfig.S3_BUCKET,
    val cognitoPoolId: String = DeviceConfig.COGNITO_POOL_ID,
    val bleServiceUuid: String = DeviceConfig.BLE_SERVICE_UUID
) {
    val incomingPrefix: String get() = "incoming/${deviceId.trim()}"
    val statusKey: String get() = "status/${deviceId.trim()}-latest.json"
    val fcmTokenKey: String get() = "config/${deviceId.trim()}-sender-fcm.json"
    val dailyDateKey: String get() = "daily/${deviceId.trim()}/date.rgb565"
    val dailyMonthKey: String get() = "daily/${deviceId.trim()}/month.rgb565"

    fun isConfigured(): Boolean =
        deviceId.isNotBlank() &&
            awsRegion.isNotBlank() &&
            s3Bucket.isNotBlank() &&
            !s3Bucket.startsWith("YOUR_") &&
            cognitoPoolId.isNotBlank() &&
            !cognitoPoolId.contains("xxxxxxxx")
}

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "postcard_settings_prefs"
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val AWS_REGION = stringPreferencesKey("aws_region")
        val S3_BUCKET = stringPreferencesKey("s3_bucket")
        val COGNITO_POOL_ID = stringPreferencesKey("cognito_pool_id")
        val BLE_SERVICE_UUID = stringPreferencesKey("ble_service_uuid")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            deviceId = prefs[Keys.DEVICE_ID] ?: DeviceConfig.DEVICE_ID,
            awsRegion = prefs[Keys.AWS_REGION] ?: DeviceConfig.AWS_REGION,
            s3Bucket = prefs[Keys.S3_BUCKET] ?: DeviceConfig.S3_BUCKET,
            cognitoPoolId = prefs[Keys.COGNITO_POOL_ID] ?: DeviceConfig.COGNITO_POOL_ID,
            bleServiceUuid = prefs[Keys.BLE_SERVICE_UUID] ?: DeviceConfig.BLE_SERVICE_UUID
        )
    }

    suspend fun current(): AppSettings = settingsFlow.first()

    suspend fun save(settings: AppSettings) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DEVICE_ID] = settings.deviceId.trim().ifBlank { DeviceConfig.DEVICE_ID }
            prefs[Keys.AWS_REGION] = settings.awsRegion.trim().ifBlank { DeviceConfig.AWS_REGION }
            prefs[Keys.S3_BUCKET] = settings.s3Bucket.trim()
            prefs[Keys.COGNITO_POOL_ID] = settings.cognitoPoolId.trim()
            prefs[Keys.BLE_SERVICE_UUID] = settings.bleServiceUuid.trim()
                .ifBlank { DeviceConfig.BLE_SERVICE_UUID }
        }
    }
}
