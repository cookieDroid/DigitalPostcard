package com.digitalpostcard.render

import com.digitalpostcard.config.DeviceConfig
import com.digitalpostcard.log.AppLogger
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

data class DailyQuote(
    val text: String,
    val author: String,
    val isFromOnline: Boolean
)

/**
 * Fetches Quote of the Day online with retry up to [DeviceConfig.QUOTE_MAX_CONSECUTIVE_FAILS]
 * consecutive failures before falling back to a deterministic built-in offline quote list.
 */
object DailyQuoteProvider {

    private val offlineQuotes = listOf(
        "The best time for new beginnings is now." to "Unknown",
        "Little things make big days." to "Isabel Marant",
        "Small steps every day add up to big results." to "Satya Nani",
        "Keep your face always toward the sunshine." to "Walt Whitman",
        "Simplicity is the ultimate sophistication." to "Leonardo da Vinci",
        "Do what you can, with what you have, where you are." to "Theodore Roosevelt",
        "Joy is not in things; it is in us." to "Richard Wagner",
        "Every day may not be good, but there is good in every day." to "Alice Morse Earle",
        "Act as if what you do makes a difference. It does." to "William James",
        "Happiness depends upon ourselves." to "Aristotle",
        "Be kind whenever possible. It is always possible." to "Dalai Lama",
        "Turn your wounds into wisdom." to "Oprah Winfrey",
        "What we think, we become." to "Buddha",
        "Stay curious, stay humble, keep building." to "Digital Postcard",
        "Home is wherever we are together." to "Unknown",
        "Collect moments, not things." to "Aarti Khurana"
    )

    fun offlineQuoteFor(date: LocalDate): DailyQuote {
        val index = Math.floorMod(date.dayOfYear - 1, offlineQuotes.size)
        val (text, author) = offlineQuotes[index]
        return DailyQuote(text = text, author = author, isFromOnline = false)
    }

    /**
     * Pure testable retry/fallback coordinator.
     */
    fun resolveWithFallback(
        date: LocalDate,
        maxConsecutiveFails: Int = DeviceConfig.QUOTE_MAX_CONSECUTIVE_FAILS,
        fetcher: () -> DailyQuote?
    ): DailyQuote {
        var fails = 0
        while (fails < maxConsecutiveFails) {
            val result = runCatching { fetcher() }.getOrNull()
            if (result != null && result.text.isNotBlank()) {
                AppLogger.i("QUOTE", "Online quote fetched on attempt ${fails + 1}")
                return result.copy(isFromOnline = true)
            }
            fails++
            AppLogger.w("QUOTE", "Online quote fetch failed ($fails/$maxConsecutiveFails)")
        }
        AppLogger.w("QUOTE", "Falling back to offline quote after $maxConsecutiveFails consecutive failures")
        return offlineQuoteFor(date)
    }

    fun fetchForDate(date: LocalDate): DailyQuote {
        return resolveWithFallback(date) {
            fetchFromZenQuotes()
        }
    }

    private fun fetchFromZenQuotes(): DailyQuote? {
        val conn = (URL(DeviceConfig.QUOTE_API_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6_000
            readTimeout = 6_000
        }
        return try {
            if (conn.responseCode !in 200..299) {
                AppLogger.v("QUOTE", "HTTP ${conn.responseCode} from quote API")
                return null
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            if (arr.length() == 0) return null
            val obj = arr.getJSONObject(0)
            val text = obj.optString("q", "").trim()
            val author = obj.optString("a", "Unknown").trim().ifBlank { "Unknown" }
            if (text.isBlank()) null else DailyQuote(text, author, isFromOnline = true)
        } finally {
            conn.disconnect()
        }
    }
}
