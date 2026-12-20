package org.amoradi.syncopoli.sync

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import org.amoradi.syncopoli.data.Settings

/**
 * Trusting a server's SSH host key. The bundled Dropbear client is patched so that `-C` prints
 * the key the server presents, with its SHA-256 fingerprint, and exits without trusting it. Once
 * the user confirms the fingerprint, the app writes that exact key to Dropbear's known_hosts.
 */
class HostKeys(context: Context) {
    private val tools = Tools(context)

    sealed interface Result {
        /** [key] is the server's public key in base64, as known_hosts stores it. */
        data class Fingerprint(val value: String, val key: String? = null) : Result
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
        // Fetch the key again: save it only if it is the one whose fingerprint the user was shown.
        val r = fetchFingerprint(s)
        if (r is Result.Error) return r
        val key = (r as Result.Fingerprint).key
        if (r.value != fingerprint || key == null || fingerprintOf(key) != fingerprint) {
            return Result.Error("The server presented a different key from the one you were shown, so nothing was saved. Someone may be intercepting the connection.")
        }
        val line = knownHostsLine(s.serverAddress, key)
            ?: return Result.Error("The server's key couldn't be read, so nothing was saved.")
        return withContext(Dispatchers.IO) {
            forget(s.serverAddress)
            tools.ensureSshDir()
            tools.knownHosts.appendText("$line\n")
            r
        }
    }

    private fun validAddress(s: Settings) = try {
        RsyncRunner.requireSafeServer(s.copy(username = s.username.ifEmpty { "x" }))
        true
    } catch (_: IllegalArgumentException) {
        false
    }

    /** SHA-256 fingerprints of the keys known_hosts holds for [host], formatted like OpenSSH's. */
    private fun storedFingerprints(host: String): List<String> = fingerprintsFor(knownLines(), host)

    private fun forget(host: String) {
        if (!tools.knownHosts.exists()) return
        tools.knownHosts.writeText(knownLines().filter { it.substringBefore(' ') != host }.joinToString("") { "$it\n" })
    }

    private fun knownLines(): List<String> =
        if (tools.knownHosts.exists()) tools.knownHosts.readLines().map { it.trim() }.filter { it.isNotEmpty() } else emptyList()

    suspend fun fetchFingerprint(s: Settings): Result {
        if (!validAddress(s)) return Result.Error("The server address isn't valid")
        return runSsh(listOf("-p", s.port.toString(), "-C", s.serverAddress), parse = ::parseKeyReport)
    }

    fun forgetAll() {
        tools.knownHosts.delete()
        tools.ensureSshDir()
    }

    fun knownHostCount(): Int =
        if (tools.knownHosts.exists()) tools.knownHosts.readLines().count { it.isNotBlank() } else 0

    private suspend fun runSsh(args: List<String>, parse: (String) -> Result?): Result =
        withContext(Dispatchers.IO) {
            tools.ensureSshDir()
            try {
                val pb = ProcessBuilder(listOf(tools.ssh.path) + args).directory(tools.home).redirectErrorStream(true)
                pb.environment()["HOME"] = tools.home.path
                val proc = pb.start()
                proc.outputStream.close()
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
        private val FINGERPRINT = Regex("""^Fingerprint: (SHA256:[A-Za-z0-9+/]+)\s*$""", RegexOption.MULTILINE)
        private val HOST_KEY = Regex("""^Hostkey: ([A-Za-z0-9+/]+=*)\s*$""", RegexOption.MULTILINE)

        /** Reads what `ssh -C` printed: the fingerprint and the key, or null if it printed neither. */
        fun parseKeyReport(output: String): Result? {
            val fp = FINGERPRINT.find(output)?.groupValues?.get(1) ?: return null
            return Result.Fingerprint(fp, HOST_KEY.find(output)?.groupValues?.get(1))
        }

        /** The known_hosts line for [base64Key]: "host keytype base64", Dropbear's format. */
        fun knownHostsLine(host: String, base64Key: String): String? {
            val type = keyTypeOf(base64Key) ?: return null
            return "$host $type $base64Key"
        }

        /** The algorithm name an SSH public key blob starts with, such as "ssh-ed25519". */
        fun keyTypeOf(base64Key: String): String? = try {
            val blob = java.util.Base64.getDecoder().decode(base64Key)
            val len = java.nio.ByteBuffer.wrap(blob, 0, 4).int
            if (len !in 1..64 || blob.size < 4 + len) null
            else String(blob, 4, len, Charsets.US_ASCII).takeIf { t -> t.all { it.isLetterOrDigit() || it in "-@." } }
        } catch (_: Exception) {
            null
        }

        /** SHA-256 fingerprints of the keys in known_hosts [lines] ("host type base64") for [host]. */
        fun fingerprintsFor(lines: List<String>, host: String): List<String> = lines
            .filter { it.substringBefore(' ') == host }
            .mapNotNull { line -> line.split(' ').getOrNull(2)?.let(::fingerprintOf) }

        /** Compares the [presented] fingerprint with what known_hosts [lines] trust for [host]. */
        fun statusFor(lines: List<String>, host: String, presented: String): Status {
            val stored = fingerprintsFor(lines, host)
            return when {
                stored.isEmpty() -> Status.New(presented)
                presented in stored -> Status.Trusted(presented)
                else -> Status.Changed(presented, stored)
            }
        }

        /** "SHA256:…": the fingerprint of a base64 key blob, as Dropbear and ssh-keygen print it. */
        fun fingerprintOf(base64Key: String): String? = try {
            val blob = java.util.Base64.getDecoder().decode(base64Key)
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(blob)
            "SHA256:" + java.util.Base64.getEncoder().withoutPadding().encodeToString(hash)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
