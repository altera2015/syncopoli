package org.amoradi.syncopoli.sync

import org.amoradi.syncopoli.data.Outcome

data class Explanation(val outcome: Outcome, val title: String, val hint: String?)

/** Turns an rsync exit code plus the last lines of output into something a person can act on. */
object ErrorExplainer {
    const val HOST_KEY_CHANGED = "The server's identity changed"
    const val HOST_KEY_UNKNOWN = "The server's identity isn't trusted yet"
    val HOST_KEY_TITLES = setOf(HOST_KEY_CHANGED, HOST_KEY_UNKNOWN, "The server's host key changed")

    fun explain(exitCode: Int, output: List<String>, cancelled: Boolean): Explanation {
        if (cancelled) return Explanation(Outcome.CANCELLED, "Cancelled", null)
        val text = output.joinToString("\n")
        fun has(vararg needles: String) = needles.any { text.contains(it, ignoreCase = true) }

        // Messages from ssh/the network say more than rsync's generic exit codes, so check them first.
        // Not for runs that completed, whose output is mostly file names that could match anything.
        if (exitCode !in setOf(0, 23, 24)) when {
            has("host key mismatch") ->
                return fail(
                    HOST_KEY_CHANGED,
                    "The server presented a different key from the one this phone trusts. Open the app to compare the fingerprints and decide whether to trust it."
                )
            has("Didn't validate host key", "not in the trusted hosts file") ->
                return fail(
                    HOST_KEY_UNKNOWN,
                    "This phone needs to trust the server once. Tap \"Check server\" to see its fingerprint and trust it."
                )
            has("Permission denied (publickey", "No auth methods could be used", "Bad password", "Permission denied, please try again") ->
                return fail(
                    "The server refused the login",
                    "Check the username, the SSH password or private key in Settings, and that the key is in ~/.ssh/authorized_keys on the server."
                )
            has("Connection refused") ->
                return fail("The server refused the connection", "Check the port in Settings and that sshd or the rsync daemon is running.")
            has("No route to host", "Network is unreachable", "Connection timed out", "timed out") ->
                return fail("Couldn't reach the server", "Check you're on the right network, or your VPN, and the server address.")
            has("Name or service not known", "No address associated", "couldn't resolve", "Exited: Error resolving") ->
                return fail("Couldn't find the server by name", "Check the server address in Settings, or use its IP address.")
            has("rsync: command not found", "rsync: not found") ->
                return fail("rsync isn't installed on the server", "Install it there, for example with \"sudo apt install rsync\".")
            has("Failed opening private key", "Bad private key", "not a valid private key", "Failed loading") && has("key") ->
                return fail("The private key couldn't be read", "Import the key again in Settings. It must be unencrypted, in OpenSSH or Dropbear format.")
            has("auth failed on module", "@ERROR: auth failed") ->
                return fail("The rsync daemon refused the login", "Check the username and rsync password in Settings.")
            has("@ERROR: Unknown module") ->
                return fail("The rsync daemon doesn't have that module", "Check the destination: for the rsync protocol it starts with a module name from rsyncd.conf.")
            has("No space left on device") ->
                return fail("The destination is out of space", null)
        }

        return when (exitCode) {
            0 -> Explanation(Outcome.SUCCESS, "Up to date", null)
            24 -> Explanation(Outcome.WARNING, "Finished; some files vanished during the sync", "Files were deleted or renamed while syncing. Nothing to fix.")
            23 -> {
                val denied = has("Permission denied")
                Explanation(
                    Outcome.WARNING, "Finished with some files skipped",
                    if (denied) "Some files couldn't be read or written (permission denied). See the log for which."
                    else "Some files couldn't be transferred. See the log for which."
                )
            }
            1 -> fail("rsync rejected the options", "Check the rsync options in Settings and in this profile.")
            2 -> fail("The server's rsync is incompatible", null)
            3 -> fail("A source or destination folder couldn't be used", "Check the paths exist and the app has access to all files.")
            5 -> fail(
                "The server didn't answer as an rsync daemon",
                "Check the address and port, and that the rsync daemon is running. If the server only runs SSH, switch the protocol in Settings."
            )
            10 -> fail("The network connection failed", "Check the server address and port.")
            11 -> fail("A file couldn't be read or written", "Check permissions and free space on both sides.")
            12 -> fail("The connection dropped", "The network or the server's rsync stopped mid-sync. Running again continues where it stopped.")
            20 -> Explanation(Outcome.CANCELLED, "Stopped", null)
            30, 35 -> fail("The server stopped responding", null)
            255 -> fail("SSH couldn't connect", "See the log for the SSH error.")
            127 -> fail("rsync couldn't be started", "Reinstall the app; its bundled rsync is missing.")
            else -> fail("rsync failed (code $exitCode)", "See the log for details.")
        }
    }

    private fun fail(title: String, hint: String?) = Explanation(Outcome.FAILED, title, hint)
}
