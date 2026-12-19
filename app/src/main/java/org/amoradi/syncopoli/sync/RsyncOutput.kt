package org.amoradi.syncopoli.sync

/**
 * One `--info=progress2` update. rsync prints these on a single line, overwritten with
 * carriage returns, for example
 * `     31,457,280  32%   43.2MB/s    0:00:00 (xfr#1, to-chk=4/6)`
 * (rsync 3.2+ adds a `B` after the byte count).
 */
data class ProgressLine(
    /** Bytes accounted for so far, unchanged files included. */
    val bytes: Long,
    val percent: Int,
    val bytesPerSecond: Double,
    /** Files transferred so far, if the line says. */
    val transferred: Int?,
    /** Files still to check, out of [totalFiles]. */
    val toCheck: Int?,
    val totalFiles: Int?,
    /** `ir-chk` means the file list is still growing (incremental recursion). */
    val listComplete: Boolean,
)

/** Totals rsync prints with `--stats` at the end of a run. */
data class RsyncStats(
    var files: Int? = null,
    var filesTransferred: Int? = null,
    var totalSize: Long? = null,
    var transferredSize: Long? = null,
)

/**
 * Splits rsync output into lines on both `\n` and `\r`, and sorts each line into a
 * progress update, a stats line or plain text (file names, messages, errors).
 */
class RsyncOutputParser(
    private val onProgress: (ProgressLine) -> Unit,
    private val onLine: (String) -> Unit,
    /** Called when rsync starts building or receiving its file list. */
    private val onScanStart: () -> Unit = {},
) {
    val stats = RsyncStats()
    private val buf = StringBuilder()
    private var scanSeen = false

    fun feed(chars: CharArray, len: Int) {
        for (i in 0 until len) feed(chars[i])
    }

    fun feed(c: Char) {
        if (c == '\n' || c == '\r') {
            flush()
            return
        }
        buf.append(c)
        // "building file list ... done" arrives as one line only once scanning ends,
        // so recognise the start of it while it is still being written.
        if (!scanSeen && buf.length == SCAN_PREFIX_LEN && SCAN_PREFIXES.any { buf.startsWith(it) }) {
            scanSeen = true
            onScanStart()
        }
    }

    fun flush() {
        if (buf.isEmpty()) return
        val line = buf.toString()
        buf.setLength(0)
        val p = parseProgress(line)
        when {
            p != null -> onProgress(p)
            parseStats(line) -> onLine(line)
            line.isNotBlank() -> {
                if (!scanSeen && SCAN_PREFIXES.any { line.startsWith(it) }) {
                    scanSeen = true
                    onScanStart()
                }
                onLine(line)
            }
        }
    }

    private fun parseStats(line: String): Boolean {
        fun num(s: String) = s.filter { it.isDigit() }.toLongOrNull()
        STAT_FILES.find(line)?.let { stats.files = num(it.groupValues[1])?.toInt(); return true }
        STAT_TRANSFERRED.find(line)?.let { stats.filesTransferred = num(it.groupValues[1])?.toInt(); return true }
        STAT_TOTAL_SIZE.find(line)?.let { stats.totalSize = num(it.groupValues[1]); return true }
        STAT_XFER_SIZE.find(line)?.let { stats.transferredSize = num(it.groupValues[1]); return true }
        return false
    }

    companion object {
        private val SCAN_PREFIXES = listOf(
            "building file list", "receiving file list",
            "sending incremental file list", "receiving incremental file list",
        )
        private val SCAN_PREFIX_LEN = SCAN_PREFIXES.minOf { it.length }

        private val PROGRESS = Regex(
            """^\s*([\d,.']+)B?\s+(\d{1,3})%\s+([\d,.']+)([kKMGT]?)B/s\s+\d+:\d\d:\d\d""" +
                """(?:\s+\(xfr#(\d+),\s*(to|ir)-chk=(\d+)/(\d+)\))?\s*$"""
        )
        private val STAT_FILES = Regex("""^Number of files:\s*([\d,.']+)""")
        private val STAT_TRANSFERRED = Regex("""^Number of regular files transferred:\s*([\d,.']+)""")
        private val STAT_TOTAL_SIZE = Regex("""^Total file size:\s*([\d,.']+)""")
        private val STAT_XFER_SIZE = Regex("""^Total transferred file size:\s*([\d,.']+)""")

        fun parseProgress(line: String): ProgressLine? {
            val m = PROGRESS.find(line) ?: return null
            val g = m.groupValues
            val bytes = g[1].filter { it.isDigit() }.toLongOrNull() ?: return null
            val rate = g[3].replace(",", "").replace("'", "").toDoubleOrNull() ?: 0.0
            val mult = when (g[4].uppercase()) {
                "K" -> 1024.0
                "M" -> 1024.0 * 1024
                "G" -> 1024.0 * 1024 * 1024
                "T" -> 1024.0 * 1024 * 1024 * 1024
                else -> 1.0
            }
            return ProgressLine(
                bytes = bytes,
                percent = g[2].toInt().coerceIn(0, 100),
                bytesPerSecond = rate * mult,
                transferred = g[5].toIntOrNull(),
                toCheck = g[7].toIntOrNull(),
                totalFiles = g[8].toIntOrNull(),
                listComplete = g[6] != "ir",
            )
        }
    }
}
