package org.amoradi.syncopoli.ui

import android.text.format.DateUtils
import java.util.Locale

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var v = bytes / 1024.0
    var i = 0
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    return if (v >= 100) String.format(Locale.getDefault(), "%.0f %s", v, units[i])
    else String.format(Locale.getDefault(), "%.1f %s", v, units[i])
}

fun formatRate(bytesPerSecond: Double) = "${formatBytes(bytesPerSecond.toLong())}/s"

/** "45 s", "3 min", "1 h 20 min". */
fun formatDuration(seconds: Long): String = when {
    seconds < 60 -> "$seconds s"
    seconds < 3600 -> "${(seconds + 30) / 60} min"
    else -> {
        val h = seconds / 3600
        val m = (seconds % 3600 + 30) / 60
        if (m == 0L) "$h h" else "$h h $m min"
    }
}

fun relativeTime(millis: Long, now: Long = System.currentTimeMillis()): String =
    if (kotlin.math.abs(now - millis) < 60_000) "just now"
    else DateUtils.getRelativeTimeSpanString(millis, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)
        .toString().replaceFirstChar { it.lowercase() } // used mid-sentence: "next sync in 7 hr."

fun formatCount(n: Int) = String.format(Locale.getDefault(), "%,d", n)
