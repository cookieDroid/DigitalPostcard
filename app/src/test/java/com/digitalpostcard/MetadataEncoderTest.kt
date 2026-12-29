package com.digitalpostcard

import com.digitalpostcard.data.MetadataEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.net.URLDecoder

class MetadataEncoderTest {

    @Test
    fun spacesEncodeToPercent20NeverPlus() {
        val encoded = MetadataEncoder.encodeMetadataValue("  Hello World Frame  ")
        assertFalse(encoded.contains("+"))
        assertEquals("Hello%20World%20Frame", encoded)
        assertEquals("Hello World Frame", URLDecoder.decode(encoded, "UTF-8"))
    }

    @Test
    fun punctuationAndUnicodeRoundTripCleanly() {
        val inputs = listOf(
            "Merry Xmas & Happy New Year!",
            "CHENNAI • DEC 25",
            "Thinking of you 💌✈️"
        )
        for (input in inputs) {
            val encoded = MetadataEncoder.encodeMetadataValue(input)
            assertFalse("Should not contain '+': $encoded", encoded.contains("+"))
            val decoded = URLDecoder.decode(encoded, "UTF-8")
            assertEquals(input, decoded)
        }
    }
}
