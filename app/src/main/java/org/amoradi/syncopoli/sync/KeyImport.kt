package org.amoradi.syncopoli.sync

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
        data class Error(val title: String, val text: String) : Result
    }

    suspend fun import(input: InputStream): Result = withContext(Dispatchers.IO) {
        tools.ensureSshDir()
        val raw = File(tools.sshDir, "import.tmp")
        val out = File(tools.sshDir, "import.converted")
        try {
            input.use { i -> raw.outputStream().use { i.copyTo(it) } }
            raw.restrictToOwner()
            val text = raw.readText(Charsets.ISO_8859_1)
            if ("PUBLIC KEY" in text || text.trimStart().startsWith("ssh-")) {
                return@withContext Result.Error(
                    "That's a public key",
                    "Import the private key: the file without .pub, for example id_ed25519. The .pub file goes in ~/.ssh/authorized_keys on the server."
                )
            }
            if ("ENCRYPTED" in text || "Proc-Type: 4,ENCRYPTED" in text) return@withContext passphraseError()
            // OpenSSH and PEM keys convert; a dropbear key "converts" to itself, which also checks it.
            val ok = convert("openssh", raw, out) || convert("dropbear", raw, out)
            if (!ok) {
                return@withContext if ("BEGIN OPENSSH PRIVATE KEY" in text) passphraseError()
                else Result.Error("Couldn't read the key", "This doesn't look like a private key. Supported: ed25519, ECDSA and RSA keys from ssh-keygen, without a passphrase.")
            }
            out.copyTo(tools.importedKey, overwrite = true)
            tools.importedKey.restrictToOwner()
            Result.Ok
        } catch (e: Exception) {
            Result.Error("Couldn't import the key", e.message ?: e.toString())
        } finally {
            raw.delete(); out.delete()
        }
    }

    private fun passphraseError() = Result.Error(
        "The key has a passphrase",
        "The app can't unlock keys with a passphrase. Make a copy without one, e.g.:\ncp ~/.ssh/id_ed25519 phone_key && ssh-keygen -p -N \"\" -f phone_key\nand import phone_key."
    )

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
