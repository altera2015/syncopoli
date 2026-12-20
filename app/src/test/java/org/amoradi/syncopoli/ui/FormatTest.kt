package org.amoradi.syncopoli.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class FormatTest {
    init { Locale.setDefault(Locale.US) }

    @Test
    fun bytes() {
        assertEquals("512 B", formatBytes(512))
        assertEquals("1.0 KB", formatBytes(1024))
        assertEquals("1.5 MB", formatBytes(1_572_864))
        assertEquals("120 MB", formatBytes(120L * 1024 * 1024))
        assertEquals("2.0 TB", formatBytes(2L shl 40))
        assertEquals("2048 TB", formatBytes(2L shl 50))
    }

    @Test
    fun durations() {
        assertEquals("45 s", formatDuration(45))
        assertEquals("3 min", formatDuration(170))
        assertEquals("1 h", formatDuration(3600))
        assertEquals("1 h 20 min", formatDuration(3600 + 20 * 60))
    }

    @Test
    fun countsAndRates() {
        assertEquals("1,234", formatCount(1234))
        assertEquals("1.0 MB/s", formatRate(1024.0 * 1024))
    }

    @Test
    fun recentTimesSayJustNow() {
        assertEquals("just now", relativeTime(10_000, now = 40_000))
        assertEquals("just now", relativeTime(40_000, now = 10_000))
    }
}
