package org.amoradi.syncopoli.sync

import org.amoradi.syncopoli.R
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.amoradi.syncopoli.data.Direction
import org.amoradi.syncopoli.data.LogFiles
import org.amoradi.syncopoli.data.Outcome
import org.amoradi.syncopoli.data.Profile
import org.amoradi.syncopoli.data.Repo
import org.amoradi.syncopoli.data.Protocol
import org.amoradi.syncopoli.data.RunRecord
import org.amoradi.syncopoli.data.Settings
import org.amoradi.syncopoli.data.Trigger
import java.io.File
import java.io.InputStreamReader
import java.text.DateFormat
import java.util.Date

/** Runs one profile through the bundled rsync, publishing progress to [LiveStatus] and saving the result. */
class RsyncRunner(private val context: Context) {
    private val tools = Tools(context)

    fun buildCommand(profile: Profile, s: Settings): List<String> =
        buildCommand(tools.rsync.path, tools.ssh.path, profile, s)

    suspend fun run(profile: Profile, s: Settings, trigger: Trigger, index: Int, count: Int): RunRecord =
        withContext(Dispatchers.IO) {
            val started = System.currentTimeMillis()
            LiveStatus.set(LiveSync(profile.name, index, count, startedAt = started))
            val logFile = LogFiles.file(context.filesDir, profile.name)
            val tail = ArrayDeque<String>()
            var exitCode = -1
            var cancelled = false
            var parser: RsyncOutputParser? = null

            logFile.bufferedWriter().use { log ->
                log.write("${DateFormat.getDateTimeInstance().format(Date(started))}  ${profile.name}\n\n")
                fun note(line: String) {
                    log.write(line); log.write("\n")
                    tail.addLast(line)
                    if (tail.size > 60) tail.removeFirst()
                }

                if (!tools.rsync.exists()) {
                    note("ERROR: the bundled rsync is missing from ${tools.rsync.parent}")
                    exitCode = 127
                    return@use
                }
                tools.ensureSshDir()
                val cmd = try {
                    buildCommand(profile, s)
                } catch (e: IllegalArgumentException) {
                    note("ERROR: ${e.message}")
                    exitCode = 1
                    return@use
                }
                log.write("$ ${cmd.joinToString(" ") { if (' ' in it) "\"$it\"" else it }}\n\n")

                val progress = ProgressTracker()
                val p = RsyncOutputParser(
                    onProgress = { progress.onProgress(it) },
                    onLine = { line ->
                        note(line)
                        progress.onLine(line)
                    },
                    onScanStart = { LiveStatus.update { it.copy(phase = Phase.CHECKING) } },
                )
                parser = p

                try {
                    val pb = ProcessBuilder(cmd).directory(tools.home).redirectErrorStream(true)
                    tools.environment(s, pb.environment())
                    val proc = pb.start()
                    proc.outputStream.close()
                    coroutineScope {
                        val killer = launch {
                            try { awaitCancellation() } finally { proc.destroy() }
                        }
                        try {
                            runInterruptible {
                                InputStreamReader(proc.inputStream).use { r ->
                                    val buf = CharArray(4096)
                                    while (true) {
                                        val n = r.read(buf)
                                        if (n < 0) break
                                        p.feed(buf, n)
                                    }
                                }
                                p.flush()
                                exitCode = proc.waitFor()
                            }
                        } finally {
                            killer.cancel()
                        }
                    }
                } catch (e: CancellationException) {
                    cancelled = true
                    note("\nStopped.")
                } catch (e: Exception) {
                    // Killing rsync on cancel closes its output, which can surface here as an I/O error.
                    if (isActive) note("ERROR: ${e.message}")
                }
                if (!isActive && !cancelled) {
                    cancelled = true
                    note("\nStopped.")
                }

                val ex = ErrorExplainer.explain(exitCode, tail.toList(), cancelled)
                log.write("\n${ex.title.resolve(context)} (exit code $exitCode)\n")
                ex.hint?.let { log.write("${it.resolve(context)}\n") }
            }

            val ex = ErrorExplainer.explain(exitCode, tail.toList(), cancelled)
            val stats = parser?.stats
            val title = if (ex.outcome == Outcome.SUCCESS) {
                val n = stats?.filesTransferred ?: 0
                if (n == 0) context.getString(R.string.run_up_to_date)
                else context.resources.getQuantityString(R.plurals.run_synced, n, n)
            } else ex.title.resolve(context)
            val record = RunRecord(
                profile = profile.name, trigger = trigger, startedAt = started,
                endedAt = System.currentTimeMillis(), outcome = ex.outcome, exitCode = exitCode,
                title = title, hint = ex.hint?.resolve(context), hostKeyProblem = ex.hostKeyProblem,
                filesTransferred = stats?.filesTransferred, bytesTransferred = stats?.transferredSize,
                totalFiles = stats?.files,
            )
            LiveStatus.set(null)
            // Saved here rather than by the caller: once cancelled, withContext would drop a return value.
            Repo.profiles.record(record)
            if (cancelled) throw CancellationException("cancelled")
            record
        }

    /** Folds parsed output into [LiveStatus], at most a few times a second. */
    companion object {
        /** The rsync command line for [profile]: options, progress flags, transport, then paths. */
        fun buildCommand(rsyncPath: String, sshPath: String, profile: Profile, s: Settings): List<String> {
            requireSafeServer(s)
            val args = mutableListOf(rsyncPath)
            args += tokenize(s.rsyncOptions)
            args += tokenize(profile.rsyncOptions)
            // Last, so they win over the user's options: one overall progress line instead of
            // per-file progress, the full file list up front so totals are known, unbuffered
            // output so progress arrives live, and totals at the end.
            args += listOf("--info=progress2", "--no-inc-recursive", "--outbuf=N", "--stats")

            val remote: (String) -> String
            when (s.protocol) {
                Protocol.SSH -> {
                    args += "-e"
                    args += sshCommand(sshPath, s)
                    // Keeps the server's shell from splitting paths with spaces ("my album").
                    args += "--protect-args"
                    remote = { "${s.username}@${s.serverAddress}:${homeRelative(it)}" }
                }
                Protocol.Rsync -> {
                    args += "--port=${s.port}"
                    remote = { "${s.username}@${s.serverAddress}::$it" }
                }
            }
            // End of options, so a folder whose name starts with "-" can't be read as an rsync option.
            args += "--"
            if (profile.direction == Direction.OUTGOING) {
                args += profile.sources
                args += remote(profile.destination)
            } else {
                args += profile.sources.map(remote)
                args += profile.destination
            }
            // su hands the command to a shell: quote every argument so paths and options with spaces
            // or shell characters ("; $( ` ...) stay data instead of running as root.
            return if (s.asRoot) listOf("su", "--preserve-environment", "--command", args.joinToString(" ", transform = ::shellQuote)) else args
        }

        /** With --protect-args the server's shell no longer expands "~", so give rsync a home-relative path. */
        fun homeRelative(path: String): String = when {
            path == "~" -> "."
            path.startsWith("~/") -> path.removePrefix("~/").ifEmpty { "." }
            else -> path
        }

        private val SERVER_ADDRESS = Regex("""[A-Za-z0-9_\[][A-Za-z0-9._:%\[\]-]*""")

        /**
         * Rejects a server address or username that ssh or rsync would read as something else:
         * a leading "-" is taken as an option, and dropbear gives "," "^" "/" and "@" in the host
         * a meaning (extra hops, port). Whitespace would also break up known_hosts lines.
         * @throws IllegalArgumentException with a message for the user.
         */
        fun requireSafeServer(s: Settings) {
            require(SERVER_ADDRESS.matches(s.serverAddress)) {
                "The server address \"${s.serverAddress}\" isn't valid: use a host name or IP address, without spaces or a port."
            }
            val u = s.username
            require(u.isNotEmpty() && !u.startsWith("-") && u.none { it.isWhitespace() || it.isISOControl() || it == ':' || it == '/' || it == ',' }) {
                "The username \"$u\" isn't valid: it can't be empty, start with \"-\", or contain spaces, \":\" \"/\" or \",\"."
            }
        }

        /** The remote shell command for rsync's -e, which rsync splits on spaces outside quotes. */
        fun sshCommand(sshPath: String, s: Settings): String {
            var ssh = "${rshQuote(sshPath)} -p ${s.port}"
            if (s.privateKeyPath.isNotEmpty()) ssh += " -i ${rshQuote(s.privateKeyPath)}"
            return ssh
        }

        /** Quotes one word of an rsync -e command; inside quotes rsync reads a doubled quote as one. */
        fun rshQuote(word: String): String = "'" + word.replace("'", "''") + "'"

        /** Quotes one argument for a POSIX shell. */
        fun shellQuote(arg: String): String = "'" + arg.replace("'", "'\\''") + "'"

        /**
         * Splits an options string like a shell would, honouring quotes and backslashes.
         * @throws IllegalArgumentException on an unclosed quote.
         */
        fun tokenize(s: String): List<String> {
            val out = mutableListOf<String>()
            val cur = StringBuilder()
            var quote: Char? = null
            var inToken = false
            var i = 0
            while (i < s.length) {
                val c = s[i]
                when {
                    quote != null && c == quote -> quote = null
                    quote == null && (c == '"' || c == '\'') -> { quote = c; inToken = true }
                    c == '\\' && quote != '\'' && i + 1 < s.length -> { cur.append(s[++i]); inToken = true }
                    quote == null && c.isWhitespace() -> {
                        if (inToken) { out += cur.toString(); cur.clear(); inToken = false }
                    }
                    else -> { cur.append(c); inToken = true }
                }
                i++
            }
            require(quote == null) { "Unclosed $quote quote in rsync options: $s" }
            if (inToken) out += cur.toString()
            return out
        }
    }
}

fun File.tailText(maxBytes: Int = 256 * 1024): String {
    if (!exists()) return ""
    val len = length()
    if (len <= maxBytes) return readText()
    return inputStream().use {
        it.skip(len - maxBytes)
        "…\n" + it.readBytes().toString(Charsets.UTF_8).substringAfter('\n')
    }
}

/** Turns rsync output into [LiveStatus] updates, publishing progress at most every 250 ms. */
internal class ProgressTracker(private val clock: () -> Long = System::currentTimeMillis) {
    private var lastPublish = 0L
    private var smoothedRate: Double? = null
    private var currentFile: String? = null

    fun onLine(line: String) {
        if (looksLikeFileName(line)) {
            currentFile = line
            LiveStatus.update { it.copy(currentFile = line, phase = Phase.TRANSFERRING) }
        }
    }

    private var transferred = 0

    fun onProgress(p: ProgressLine) {
        p.transferred?.let { transferred = maxOf(transferred, it) }
        val now = clock()
        val rate = p.bytesPerSecond
        smoothedRate = smoothedRate?.let { it * 0.7 + rate * 0.3 } ?: rate
        if (now - lastPublish < 250 && p.percent < 100) return
        lastPublish = now
        // rsync reports whole percents, so below 5% the estimated total is too rough to show.
        val total = if (p.percent >= 5) p.bytes * 100 / p.percent else null
        val remaining = total?.let { (it - p.bytes).coerceAtLeast(0) }
        val r = smoothedRate ?: 0.0
        val eta = if (remaining != null && r > 1024) (remaining / r).toLong() else null
        LiveStatus.update {
            it.copy(
                phase = Phase.TRANSFERRING,
                percent = p.percent,
                bytesDone = p.bytes,
                bytesTotal = total,
                bytesPerSecond = r,
                etaSeconds = eta,
                filesTransferred = transferred,
                filesTotal = if (p.listComplete) p.totalFiles ?: it.filesTotal else it.filesTotal,
                filesChecked = if (p.toCheck != null && p.totalFiles != null) p.totalFiles - p.toCheck else it.filesChecked,
            )
        }
    }

    private fun looksLikeFileName(line: String): Boolean {
        if (line.endsWith("/")) return false
        if (line.startsWith(" ")) return false
        return NOT_FILES.none { line.startsWith(it) }
    }

    companion object {
        val NOT_FILES = listOf(
            "building file list", "receiving file list", "sending incremental", "receiving incremental",
            "sent ", "total size", "Number of", "Total ", "Literal data", "Matched data", "File list",
            "rsync", "@ERROR", "deleting ", "created directory", "skipping", "Host ", "Fingerprint",
            "ssh:", "dbclient", "Exited", "WARNING", "ERROR", "Stopped.",
        )
    }
}
