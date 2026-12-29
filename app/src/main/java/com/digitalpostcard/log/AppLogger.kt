package com.digitalpostcard.log

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel(val short: String) {
    VERBOSE("V"),
    INFO("I"),
    WARN("W"),
    ERROR("E")
}

data class LogEntry(
    val timestampMillis: Long,
    val level: LogLevel,
    val tag: String,
    val message: String
) {
    fun formatLine(): String {
        val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(timestampMillis))
        return "$time [${level.short}/$tag] $message"
    }
}

/**
 * Thread-safe in-memory ring buffer for verbose in-app diagnostics.
 */
object AppLogger {
    const val MAX_ENTRIES = 500
    val AVAILABLE_TAGS = listOf("ALL", "AWS", "DAILY", "QUOTE", "BLE", "FCM", "APP")

    private val lock = Any()
    private val buffer = ArrayDeque<LogEntry>(MAX_ENTRIES)
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    fun v(tag: String, message: String) = log(LogLevel.VERBOSE, tag, message)
    fun i(tag: String, message: String) = log(LogLevel.INFO, tag, message)
    fun w(tag: String, message: String) = log(LogLevel.WARN, tag, message)
    fun e(tag: String, message: String) = log(LogLevel.ERROR, tag, message)

    fun log(level: LogLevel, tag: String, message: String) {
        val entry = LogEntry(
            timestampMillis = System.currentTimeMillis(),
            level = level,
            tag = tag.uppercase(Locale.ROOT),
            message = message
        )
        synchronized(lock) {
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(entry)
            _entries.value = buffer.toList()
        }
    }

    fun filterByTag(all: List<LogEntry>, selectedTag: String): List<LogEntry> {
        if (selectedTag.equals("ALL", ignoreCase = true)) return all
        return all.filter { it.tag.equals(selectedTag, ignoreCase = true) }
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _entries.value = emptyList()
        }
    }
}
