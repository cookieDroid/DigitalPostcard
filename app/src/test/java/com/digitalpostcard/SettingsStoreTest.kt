package com.digitalpostcard

import com.digitalpostcard.data.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsStoreTest {

    @Test
    fun defaultPlaceholdersAreNotConfigured() {
        assertFalse(AppSettings().isConfigured())
    }

    @Test
    fun validAwsDetailsMarkAsConfiguredAndBuildKeys() {
        val settings = AppSettings(
            deviceId = "frame-02",
            awsRegion = "ap-south-1",
            s3Bucket = "my-postcard-bucket",
            cognitoPoolId = "ap-south-1:12345678-1234-1234-1234-1234567890ab"
        )
        assertTrue(settings.isConfigured())
        assertEquals("incoming/frame-02", settings.incomingPrefix)
        assertEquals("status/frame-02-latest.json", settings.statusKey)
        assertEquals("config/frame-02-sender-fcm.json", settings.fcmTokenKey)
        assertEquals("daily/frame-02/date.rgb565", settings.dailyDateKey)
        assertEquals("daily/frame-02/month.rgb565", settings.dailyMonthKey)
    }
}
