package org.amoradi.syncopoli.sync

import org.amoradi.syncopoli.R
import org.amoradi.syncopoli.Msg
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Imports a private key for the bundled dropbear client, which reads only its own key format.
 * Keys made with ssh-keygen (OpenSSH or PEM format) are converted with dropbearconvert; keys
 * already in dropbear's format are kept as they are.
 */
class KeyImport(context: Context) {
    private val tools = Tools(context)

    sealed interface Result {
        data object Ok : Result
        data class Error(val title: Msg, val text: Msg) : Result
    }

    suspend fun import(input: InputStream): Result = withContext(Dispatchers.IO) {
        tools.ensureSshDir()
        val raw = File(tools.sshDir, "import.tmp")
        val out = File(tools.sshDir, "import.converted")
        try {
            // At most one byte over the limit, so a huge file is rejected without reading it all.
            input.use { i -> raw.outputStream().use { o -> copyAtMost(i, o, MAX_KEY_CHARS + 1) } }
            raw.restrictToOwner()
            val text = raw.readText(Charsets.ISO_8859_1)
            precheck(text)?.let { return@withContext it }
            // OpenSSH and PEM keys convert; a dropbear key "converts" to itself, which also checks it.
            val ok = convert("openssh", raw, out) || convert("dropbear", raw, out)
            if (!ok) {
                return@withContext if ("BEGIN OPENSSH PRIVATE KEY" in text) passphraseError()
                else Result.Error(Msg.of(R.string.key_not_a_key), Msg.of(R.string.key_not_a_key_text))
            }
            out.copyTo(tools.importedKey, overwrite = true)
            tools.importedKey.restrictToOwner()
            Result.Ok
        } catch (e: Exception) {
            Result.Error(Msg.of(R.string.key_import_failed), Msg.Raw(e.message ?: e.toString()))
        } finally {
            raw.delete(); out.delete()
        }
    }

    companion object {
        /** Problems visible in the file itself, before trying to convert it; null if none. */
        fun precheck(text: String): Result.Error? = when {
            "PUBLIC KEY" in text || text.trimStart().startsWith("ssh-") || text.trimStart().startsWith("ecdsa-") -> Result.Error(Msg.of(R.string.key_public), Msg.of(R.string.key_public_text))
            "ENCRYPTED" in text -> passphraseError()
            text.length > MAX_KEY_CHARS -> Result.Error(Msg.of(R.string.key_too_big), Msg.of(R.string.key_too_big_text))
            else -> null
        }

        /** Copies up to [limit] bytes. (InputStream.readNBytes needs API 33.) */
        fun copyAtMost(input: java.io.InputStream, output: java.io.OutputStream, limit: Int) {
            val buf = ByteArray(8192)
            var left = limit
            while (left > 0) {
                val n = input.read(buf, 0, minOf(buf.size, left))
                if (n < 0) break
                output.write(buf, 0, n)
                left -= n
            }
        }

        /** Generous: an RSA-16384 key in PEM is about 13 KB. */
        const val MAX_KEY_CHARS = 64 * 1024

        fun passphraseError() = Result.Error(Msg.of(R.string.key_passphrase), Msg.of(R.string.key_passphrase_text))
    }

    private fun convert(from: String, input: File, output: File): Boolean {
        output.delete()
        val proc = ProcessBuilder(tools.keyConvert.path, from, "dropbear", input.path, output.path)
            .redirectErrorStream(true).start()
        proc.outputStream.close()
        // Drain output so the process can't block on a full pipe.
        val drain = Thread { proc.inputStream.readBytes() }.apply { start() }
        val done = proc.waitFor(20, TimeUnit.SECONDS)
        if (!done) proc.destroy()
        drain.join(1000)
        return done && proc.exitValue() == 0 && output.length() > 0
    }

    private fun File.restrictToOwner() {
        setReadable(false, false); setReadable(true, true)
        setWritable(false, false); setWritable(true, true)
    }
}
