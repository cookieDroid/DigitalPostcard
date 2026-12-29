package com.digitalpostcard

import com.digitalpostcard.config.DeviceConfig
import com.digitalpostcard.render.Rgb565Encoder
import org.junit.Assert.assertEquals
import org.junit.Test

class Rgb565EncoderTest {

    private val pixelCount = DeviceConfig.CARD_W * DeviceConfig.CARD_H

    @Test
    fun outputLengthIsExactly153600Bytes() {
        val pixels = IntArray(pixelCount) { 0xFFFFFFFF.toInt() }
        val bytes = Rgb565Encoder.packArgbToRgb565Be(pixels)
        assertEquals(153_600, bytes.size)
    }

    @Test
    fun pureWhiteEncodesToFfFf() {
        val pixels = IntArray(pixelCount) { 0xFFFFFFFF.toInt() }
        val bytes = Rgb565Encoder.packArgbToRgb565Be(pixels)
        assertEquals(0xFF.toByte(), bytes[0])
        assertEquals(0xFF.toByte(), bytes[1])
    }

    @Test
    fun pureRedEncodesToF800() {
        val pixels = IntArray(pixelCount) { 0xFFFF0000.toInt() }
        val bytes = Rgb565Encoder.packArgbToRgb565Be(pixels)
        assertEquals(0xF8.toByte(), bytes[0])
        assertEquals(0x00.toByte(), bytes[1])
    }

    @Test
    fun pureGreenEncodesTo07E0() {
        val pixels = IntArray(pixelCount) { 0xFF00FF00.toInt() }
        val bytes = Rgb565Encoder.packArgbToRgb565Be(pixels)
        assertEquals(0x07.toByte(), bytes[0])
        assertEquals(0xE0.toByte(), bytes[1])
    }

    @Test
    fun pureBlueEncodesTo001F() {
        val pixels = IntArray(pixelCount) { 0xFF0000FF.toInt() }
        val bytes = Rgb565Encoder.packArgbToRgb565Be(pixels)
        assertEquals(0x00.toByte(), bytes[0])
        assertEquals(0x1F.toByte(), bytes[1])
    }
}
