package com.digitalpostcard.render

import android.graphics.Bitmap
import com.digitalpostcard.config.DeviceConfig

/**
 * Pure encoder converting a 240x320 ARGB_8888 Bitmap into a 153,600-byte big-endian RGB565
 * payload matching `tft.setSwapBytes(true)` in TFT_eSPI.
 */
object Rgb565Encoder {

    fun packArgbToRgb565Be(pixels: IntArray): ByteArray {
        val expected = DeviceConfig.CARD_W * DeviceConfig.CARD_H
        require(pixels.size == expected) {
            "Expected $expected pixels, got ${pixels.size}"
        }
        val out = ByteArray(pixels.size * 2)
        var outIdx = 0
        for (pixel in pixels) {
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            val rgb565 = ((r and 0xF8) shl 8) or ((g and 0xFC) shl 3) or (b shr 3)
            out[outIdx++] = ((rgb565 shr 8) and 0xFF).toByte() // High byte first
            out[outIdx++] = (rgb565 and 0xFF).toByte()         // Low byte second
        }
        return out
    }

    fun encodeBitmapToRgb565Be(bitmap: Bitmap): ByteArray {
        require(bitmap.width == DeviceConfig.CARD_W && bitmap.height == DeviceConfig.CARD_H) {
            "Expected ${DeviceConfig.CARD_W}x${DeviceConfig.CARD_H} bitmap, got ${bitmap.width}x${bitmap.height}"
        }
        val pixels = IntArray(DeviceConfig.CARD_W * DeviceConfig.CARD_H)
        bitmap.getPixels(pixels, 0, DeviceConfig.CARD_W, 0, 0, DeviceConfig.CARD_W, DeviceConfig.CARD_H)
        return packArgbToRgb565Be(pixels)
    }
}
