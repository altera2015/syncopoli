package org.amoradi.syncopoli.sync

import org.amoradi.syncopoli.R
import org.amoradi.syncopoli.Msg
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.amoradi.syncopoli.data.Protocol
import org.amoradi.syncopoli.data.Settings
import java.util.concurrent.TimeUnit

/**
 * Lists folders on the server with `rsync --list-only`, over the same connection syncs use,
 * so browsing needs nothing extra on the server.
 *
 * Paths are as a profile stores them: for SSH, absolute ("/srv/photos") or relative to the
 * login's home ("Photos"); for the rsync daemon, starting with the module ("photos/2024").
 */
class RemoteBrowser(context: Context) {
    private val tools = Tools(context)

    sealed interface Result {
        /** [modules] is true when listing the daemon's modules rather than a folder. */
        data class Folders(val names: List<String>, val modules: Boolean = false) : Result
        /** [detail] is the server's own words, when they add something. */
        data class Error(val title: Msg, val hint: Msg?, val detail: String? = null, val hostKeyProblem: Boolean = false) : Result
    }

    suspend fun list(s: Settings, path: String): Result = withContext(Dispatchers.IO) {
        tools.ensureSshDir()
        try {
            val cmd = command(s, path)
            val pb = ProcessBuilder(cmd).directory(tools.home).redirectErrorStream(true)
            tools.environment(s, pb.environment())
            val proc = pb.start()
            proc.outputStream.close()
            val out = StringBuffer()
            val reader = Thread { proc.inputStream.bufferedReader().forEachLine { out.append(it).append('\n') } }
            reader.start()
            if (!proc.waitFor(30, TimeUnit.SECONDS)) {
                proc.destroy()
                return@withContext Result.Error(Msg.of(R.string.err_no_answer), Msg.of(R.string.err_no_answer_hint))
            }
            reader.join(2000)
            val lines = out.lines()
            val code = proc.exitValue()
            if (code != 0) {
                val ex = ErrorExplainer.explain(code, lines, cancelled = false)
                // The server's own words when they add something, e.g. "@ERROR: Unknown module".
                val detail = lines.lastOrNull {
                    it.startsWith("@ERROR") || (it.startsWith("rsync:") && "connection unexpectedly closed" !in it)
                }
                return@withContext Result.Error(ex.title, ex.hint, detail, ex.hostKeyProblem)
            }
            val isModuleList = s.protocol == Protocol.Rsync && path.isBlank()
            Result.Folders(if (isModuleList) parseModules(lines) else parseFolders(lines), isModuleList)
        } catch (e: Exception) {
            Result.Error(Msg.of(R.string.err_list_failed), e.message?.let { Msg.Raw(it) })
        }
    }

    fun command(s: Settings, path: String): List<String> {
        RsyncRunner.requireSafeServer(s)
        val args = mutableListOf(tools.rsync.path, "--list-only")
        val clean = path.trim().trimEnd('/')
        when (s.protocol) {
            Protocol.SSH -> {
                args += listOf("-e", RsyncRunner.sshCommand(tools.ssh.path, s), "--protect-args")
                // A trailing slash lists the folder's contents; an empty path is the home folder.
                args += "${s.username}@${s.serverAddress}:${if (clean.isEmpty()) "" else "$clean/"}"
            }
            Protocol.Rsync -> {
                args += "--port=${s.port}"
                args += "${s.username}@${s.serverAddress}::${if (clean.isEmpty()) "" else "$clean/"}"
            }
        }
        return args
    }

    companion object {
        // drwxr-xr-x          4,096 2024/01/31 12:00:00 name with spaces
        private val ENTRY = Regex("""^([dlcbps-][rwxsStT-]{9})\s+[\d,.']+\s+\S+\s+\S+\s(.+)$""")

        fun parseFolders(lines: List<String>): List<String> = lines.mapNotNull { line ->
            val m = ENTRY.find(line) ?: return@mapNotNull null
            val (perms, name) = m.destructured
            name.takeIf { perms.startsWith('d') && it != "." && it != ".." }
        }.sortedBy { it.lowercase() }

        /** The daemon's module list: a name, padding, then an optional comment after a tab. */
        fun parseModules(lines: List<String>): List<String> = lines
            .filter { it.isNotBlank() && !it.startsWith("@") && !it.startsWith("rsync") && !it.startsWith(" ") }
            .map { it.substringBefore('\t').trim() }
            .filter { it.isNotEmpty() && ' ' !in it }
    }
}
