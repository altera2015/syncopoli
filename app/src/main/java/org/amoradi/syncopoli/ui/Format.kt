package org.amoradi.syncopoli.ui

import android.content.Context
import android.text.format.DateUtils
import org.amoradi.syncopoli.R
import java.util.Locale

/**
 * Unit labels as format strings, in the app's language. [current] reads them from the app's
 * resources once [init] has run; unit tests, which have none, get English.
 */
data class Units(
    val bytes: String = "%1\$s B",
    val kb: String = "%1\$s KB",
    val mb: String = "%1\$s MB",
    val gb: String = "%1\$s GB",
    val tb: String = "%1\$s TB",
    val perSecond: String = "%1\$s/s",
    val seconds: String = "%1\$d s",
    val minutes: String = "%1\$d min",
    val hours: String = "%1\$d h",
    val hoursMinutes: String = "%1\$d h %2\$d min",
    val justNow: String = "just now",
) {
    companion object {
        @android.annotation.SuppressLint("StaticFieldLeak") // the application context, which lives as long as the app
        private var app: Context? = null
        private var cached: Pair<Locale, Units>? = null

        fun init(context: Context) { app = context.applicationContext }

        val current: Units
            get() {
                val c = app ?: return Units()
                val locale = c.resources.configuration.locales[0]
                cached?.takeIf { it.first == locale }?.let { return it.second }
                return Units(
                    c.getString(R.string.size_bytes), c.getString(R.string.size_kb), c.getString(R.string.size_mb),
                    c.getString(R.string.size_gb), c.getString(R.string.size_tb), c.getString(R.string.rate_per_second),
                    c.getString(R.string.duration_seconds), c.getString(R.string.duration_minutes),
                    c.getString(R.string.duration_hours), c.getString(R.string.duration_hours_minutes),
                    c.getString(R.string.time_just_now),
                ).also { cached = locale to it }
            }
    }
}

private fun String.fmt(vararg args: Any) = String.format(Locale.getDefault(), this, *args)

fun formatBytes(bytes: Long, u: Units = Units.current): String {
    if (bytes < 1024) return u.bytes.fmt(bytes.toString())
    val units = listOf(u.kb, u.mb, u.gb, u.tb)
    var v = bytes / 1024.0
    var i = 0
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    val number = if (v >= 100) "%.0f".fmt(v) else "%.1f".fmt(v)
    return units[i].fmt(number)
}

fun formatRate(bytesPerSecond: Double, u: Units = Units.current) = u.perSecond.fmt(formatBytes(bytesPerSecond.toLong(), u))

/** "45 s", "3 min", "1 h 20 min". */
fun formatDuration(seconds: Long, u: Units = Units.current): String = when {
    seconds < 60 -> u.seconds.fmt(seconds)
    seconds < 3600 -> u.minutes.fmt((seconds + 30) / 60)
    else -> {
        val h = seconds / 3600
        val m = (seconds % 3600 + 30) / 60
        if (m == 0L) u.hours.fmt(h) else u.hoursMinutes.fmt(h, m)
    }
}

fun relativeTime(millis: Long, now: Long = System.currentTimeMillis(), u: Units = Units.current): String =
    if (kotlin.math.abs(now - millis) < 60_000) u.justNow
    else DateUtils.getRelativeTimeSpanString(millis, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)
        .toString().replaceFirstChar { it.lowercase() } // used mid-sentence: "next sync in 7 hr."

fun formatCount(n: Int) = String.format(Locale.getDefault(), "%,d", n)
