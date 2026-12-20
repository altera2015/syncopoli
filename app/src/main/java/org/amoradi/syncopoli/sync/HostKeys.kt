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

    /** How the key the server presents now compares with what this phone trusts. */
    sealed interface Status {
        data class Trusted(val fingerprint: String) : Status
        /** Never connected to this server before. */
        data class New(val fingerprint: String) : Status
        /** This phone trusts a different key for this address. */
        data class Changed(val fingerprint: String, val previous: List<String>) : Status
        data class Unreachable(val message: String) : Status
    }

    /** Whether known_hosts has any key for the server, without connecting. */
    fun isKnown(s: Settings): Boolean = storedFingerprints(s.serverAddress).isNotEmpty()

    suspend fun check(s: Settings): Status = when (val r = fetchFingerprint(s)) {
        is Result.Error -> Status.Unreachable(r.message)
        is Result.Fingerprint -> {
            val lines = withContext(Dispatchers.IO) { knownLines() }
            statusFor(lines, s.serverAddress, r.value)
        }
    }

    /** Trusts [fingerprint] for the server, first dropping any older key stored for its address. */
    suspend fun trust(s: Settings, fingerprint: String): Result {
        if (!validAddress(s)) return Result.Error("The server address isn't valid")
        withContext(Dispatchers.IO) { forget(s.serverAddress) }
        val r = accept(s, fingerprint)
        if (r is Result.Error) return r
        // dropbear saves whatever key the server presents during this second connection, which
        // need not be the one the user was shown. Keep it only if it is.
        return withContext(Dispatchers.IO) {
            if (storedFingerprints(s.serverAddress).let { it.isNotEmpty() && it.all { fp -> fp.equals(fingerprint, ignoreCase = true) } }) r
            else {
                forget(s.serverAddress)
                Result.Error("The server presented a different key from the one you were shown, so nothing was saved. Someone may be intercepting the connection.")
            }
        }
    }

    private fun validAddress(s: Settings) = try {
        RsyncRunner.requireSafeServer(s.copy(username = s.username.ifEmpty { "x" }))
        true
    } catch (_: IllegalArgumentException) {
        false
    }

    /** SHA-1 fingerprints of the keys known_hosts holds for [host], formatted like dropbear's. */
    private fun storedFingerprints(host: String): List<String> = fingerprintsFor(knownLines(), host)

    private fun forget(host: String) {
        if (!tools.knownHosts.exists()) return
        tools.knownHosts.writeText(knownLines().filter { it.substringBefore(' ') != host }.joinToString("") { "$it\n" })
    }

    private fun knownLines(): List<String> =
        if (tools.knownHosts.exists()) tools.knownHosts.readLines().map { it.trim() }.filter { it.isNotEmpty() } else emptyList()

    suspend fun fetchFingerprint(s: Settings): Result {
        if (!validAddress(s)) return Result.Error("The server address isn't valid")
        return runSsh(listOf("-p", s.port.toString(), "-C", s.serverAddress)) { out ->
            FINGERPRINT.find(out)?.groupValues?.get(1)?.let { Result.Fingerprint(it) }
        }
    }

    private suspend fun accept(s: Settings, fingerprint: String): Result =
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

        /** SHA-1 fingerprints of the keys in known_hosts [lines] ("host type base64") for [host]. */
        fun fingerprintsFor(lines: List<String>, host: String): List<String> = lines
            .filter { it.substringBefore(' ') == host }
            .mapNotNull { line -> line.split(' ').getOrNull(2)?.let(::fingerprintOf) }

        /** Compares the [presented] fingerprint with what known_hosts [lines] trust for [host]. */
        fun statusFor(lines: List<String>, host: String, presented: String): Status {
            val stored = fingerprintsFor(lines, host)
            return when {
                stored.isEmpty() -> Status.New(presented)
                stored.any { it.equals(presented, ignoreCase = true) } -> Status.Trusted(presented)
                else -> Status.Changed(presented, stored)
            }
        }

        /** "ab:cd:…": SHA-1 of the base64 key blob from a known_hosts line, as dropbear prints it. */
        fun fingerprintOf(base64Key: String): String? = try {
            val blob = java.util.Base64.getDecoder().decode(base64Key)
            java.security.MessageDigest.getInstance("SHA-1").digest(blob).joinToString(":") { "%02x".format(it) }
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
