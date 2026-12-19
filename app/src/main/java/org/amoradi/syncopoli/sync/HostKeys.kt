package org.amoradi.syncopoli.sync

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import org.amoradi.syncopoli.data.Settings

/**
 * Trusting a server's SSH host key, using two options of the patched dropbear client:
 * `-C` prints the server's fingerprint and exits; `-Z <fingerprint>` connects and saves the key
 * to known_hosts after the confirmation prompt, which is answered on stdin.
 */
class HostKeys(context: Context) {
    private val tools = Tools(context)

    sealed interface Result {
        data class Fingerprint(val value: String) : Result
        data class Error(val message: String) : Result
    }

    suspend fun fetchFingerprint(s: Settings): Result = runSsh(listOf("-p", s.port.toString(), "-C", s.serverAddress)) { out ->
        FINGERPRINT.find(out)?.groupValues?.get(1)?.let { Result.Fingerprint(it) }
    }

    suspend fun accept(s: Settings, fingerprint: String): Result =
        runSsh(listOf("-p", s.port.toString(), "-Z", fingerprint, s.serverAddress), stdin = "y") { out ->
            if ("Accepted fingerprint" in out || "accepted" in out) Result.Fingerprint(fingerprint) else null
        }

    fun forgetAll() {
        tools.knownHosts.delete()
        tools.ensureSshDir()
    }

    fun knownHostCount(): Int =
        if (tools.knownHosts.exists()) tools.knownHosts.readLines().count { it.isNotBlank() } else 0

    private suspend fun runSsh(args: List<String>, stdin: String? = null, parse: (String) -> Result?): Result =
        withContext(Dispatchers.IO) {
            tools.ensureSshDir()
            try {
                val pb = ProcessBuilder(listOf(tools.ssh.path) + args).directory(tools.home).redirectErrorStream(true)
                pb.environment()["HOME"] = tools.home.path
                val proc = pb.start()
                proc.outputStream.use { o -> stdin?.let { o.write(it.toByteArray()) } }
                val output = StringBuffer()
                val reader = Thread { proc.inputStream.bufferedReader().forEachLine { output.append(it).append('\n') } }
                reader.start()
                if (!proc.waitFor(20, TimeUnit.SECONDS)) {
                    proc.destroy()
                    return@withContext Result.Error("The server didn't answer in time")
                }
                reader.join(2000)
                val out = output.toString()
                parse(out) ?: Result.Error(
                    out.lines().map { it.trim() }.lastOrNull { it.isNotEmpty() }?.removePrefix("Exited:")?.trim()
                        ?: "ssh exited with code ${proc.exitValue()}"
                )
            } catch (e: Exception) {
                Result.Error(e.message ?: e.toString())
            }
        }

    companion object {
        private val FINGERPRINT = Regex("""Fingerprint: \S+ ([0-9a-fA-F:]+)""")
    }
}
