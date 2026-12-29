package com.digitalpostcard.config

data class ColorSwatch(
    val name: String,
    val colorInt: Int
)

object DeviceConfig {
    const val DEVICE_ID = "frame-01"
    const val AWS_REGION = "ap-south-1"
    const val S3_BUCKET = "YOUR_S3_BUCKET_NAME"
    const val COGNITO_POOL_ID = "ap-south-1:xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"

    // Dedicated S3 prefixes prevent config/status/daily writes from re-triggering Lambda A
    const val INCOMING_PREFIX = "incoming/$DEVICE_ID"
    const val STATUS_KEY = "status/$DEVICE_ID-latest.json"
    const val FCM_TOKEN_KEY = "config/$DEVICE_ID-sender-fcm.json"
    const val DAILY_DATE_KEY = "daily/$DEVICE_ID/date.rgb565"
    const val DAILY_MONTH_KEY = "daily/$DEVICE_ID/month.rgb565"

    // Custom 128-bit ESP32 BLE GATT Service (Control / Data / Status Notify)
    const val BLE_SERVICE_UUID = "4A9C0001-3B7D-4E5F-9A1B-2C3D4E5F6A7B"
    const val BLE_CHAR_CONTROL_UUID = "4A9C0002-3B7D-4E5F-9A1B-2C3D4E5F6A7B"
    const val BLE_CHAR_DATA_UUID = "4A9C0003-3B7D-4E5F-9A1B-2C3D4E5F6A7B"
    const val BLE_CHAR_STATUS_UUID = "4A9C0004-3B7D-4E5F-9A1B-2C3D4E5F6A7B"
    const val BLE_SLOT_DATE: Byte = 0x01
    const val BLE_SLOT_MONTH: Byte = 0x02
    const val BLE_SLOT_IMAGE: Byte = 0x03

    // Quote of the Day (online with fallback after 3 consecutive failures)
    const val QUOTE_API_URL = "https://zenquotes.io/api/today"
    const val QUOTE_MAX_CONSECUTIVE_FAILS = 3

    // Postcard canvas geometry (matches 240x320 portrait 2.4" SPI TFT)
    const val CARD_W = 240
    const val CARD_H = 320
    const val PHOTO_X = 12
    const val PHOTO_Y = 12
    const val PHOTO_W = 216
    const val PHOTO_H = 232
    const val RGB565_BYTE_SIZE = CARD_W * CARD_H * 2 // 153,600 bytes

    // Caption layout & limits
    const val TITLE_CENTER_X = 120f
    const val TITLE_CENTER_Y = 268f
    const val SUBTITLE_CENTER_X = 120f
    const val SUBTITLE_CENTER_Y = 294f
    const val DEFAULT_TITLE = "DELHI"
    const val DEFAULT_SUBTITLE = "INDIA"
    const val MAX_TITLE_CHARS = 18
    const val MAX_SUBTITLE_CHARS = 28
    const val MAX_NOTE_CHARS = 120
    const val MIN_TITLE_SIZE_PX = 15
    const val MAX_TITLE_SIZE_PX = 28
    const val DEFAULT_TITLE_SIZE_PX = 23
    const val SUBTITLE_SIZE_PX = 12f
    const val SUBTITLE_ALPHA = 0.85f

    // Zoom bounds relative to cover-fit baseScale (1.0f = cover-fit)
    const val MIN_ZOOM = 0.4f
    const val MAX_ZOOM = 3.0f

    // Notification channel for "seen" receipts
    const val RECEIPT_CHANNEL_ID = "postcard_receipts"

    val COLOR_SWATCHES = listOf(
        ColorSwatch("Postcard Teal", 0xFF36A199.toInt()),
        ColorSwatch("Holiday Red", 0xFFC0392B.toInt()),
        ColorSwatch("Evergreen", 0xFF1E6B52.toInt()),
        ColorSwatch("Winter Blue", 0xFF1D4E89.toInt()),
        ColorSwatch("Charcoal", 0xFF1F2937.toInt())
    )

    val DEFAULT_COLOR_INT: Int = COLOR_SWATCHES.first().colorInt

    fun isConfigured(): Boolean =
        S3_BUCKET.isNotBlank() &&
            !S3_BUCKET.startsWith("YOUR_") &&
            COGNITO_POOL_ID.isNotBlank() &&
            !COGNITO_POOL_ID.contains("xxxxxxxx")
}
