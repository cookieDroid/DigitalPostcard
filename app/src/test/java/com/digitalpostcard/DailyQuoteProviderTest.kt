package com.digitalpostcard

import com.digitalpostcard.render.DailyQuote
import com.digitalpostcard.render.DailyQuoteProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DailyQuoteProviderTest {

    @Test
    fun fallsBackToOfflineAfterThreeConsecutiveFailures() {
        var attempts = 0
        val date = LocalDate.of(2026, 12, 29)
        val result = DailyQuoteProvider.resolveWithFallback(
            date = date,
            maxConsecutiveFails = 3
        ) {
            attempts++
            null
        }
        assertEquals(3, attempts)
        assertFalse(result.isFromOnline)
        assertTrue(result.text.isNotBlank())
    }

    @Test
    fun returnsOnlineQuoteBeforeThreeFailures() {
        var attempts = 0
        val date = LocalDate.of(2026, 12, 29)
        val result = DailyQuoteProvider.resolveWithFallback(
            date = date,
            maxConsecutiveFails = 3
        ) {
            attempts++
            if (attempts == 2) DailyQuote("Hello world", "Tester", isFromOnline = true) else null
        }
        assertEquals(2, attempts)
        assertTrue(result.isFromOnline)
        assertEquals("Hello world", result.text)
    }

    @Test
    fun offlineQuoteIsDeterministicForSameDate() {
        val date = LocalDate.of(2026, 12, 29)
        assertEquals(
            DailyQuoteProvider.offlineQuoteFor(date),
            DailyQuoteProvider.offlineQuoteFor(date)
        )
    }
}
