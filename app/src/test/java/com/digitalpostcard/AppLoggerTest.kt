package com.digitalpostcard

import com.digitalpostcard.log.AppLogger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppLoggerTest {

    @Before
    fun setUp() {
        AppLogger.clear()
    }

    @Test
    fun ringBufferEnforcesMaxEntries() {
        for (i in 1..600) {
            AppLogger.v("BLE", "msg-$i")
        }
        val entries = AppLogger.entries.value
        assertEquals(AppLogger.MAX_ENTRIES, entries.size)
        assertEquals("msg-101", entries.first().message)
        assertEquals("msg-600", entries.last().message)
    }

    @Test
    fun filterByTagReturnsMatchingEntriesOnly() {
        AppLogger.i("AWS", "uploaded")
        AppLogger.i("BLE", "connected")
        AppLogger.i("AWS", "fetched")

        val all = AppLogger.entries.value
        val aws = AppLogger.filterByTag(all, "AWS")
        assertEquals(2, aws.size)
        assertTrue(aws.all { it.tag == "AWS" })
        assertEquals(3, AppLogger.filterByTag(all, "ALL").size)
    }
}
