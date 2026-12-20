package org.amoradi.syncopoli.sync

import androidx.annotation.StringRes
import org.amoradi.syncopoli.Msg
import org.amoradi.syncopoli.R
import org.amoradi.syncopoli.data.Outcome

data class Explanation(val outcome: Outcome, val title: Msg, val hint: Msg?, val hostKeyProblem: Boolean = false)

/** Turns an rsync exit code plus the last lines of output into something a person can act on. */
object ErrorExplainer {

    fun explain(exitCode: Int, output: List<String>, cancelled: Boolean): Explanation {
        if (cancelled) return Explanation(Outcome.CANCELLED, Msg.of(R.string.run_cancelled), null)
        val text = output.joinToString("\n")
        fun has(vararg needles: String) = needles.any { text.contains(it, ignoreCase = true) }

        // Messages from ssh/the network say more than rsync's generic exit codes, so check them first.
        // Not for runs that completed, whose output is mostly file names that could match anything.
        if (exitCode !in setOf(0, 23, 24)) when {
            has("host key mismatch") ->
                return Explanation(Outcome.FAILED, Msg.of(R.string.err_host_key_changed), Msg.of(R.string.err_host_key_changed_hint), hostKeyProblem = true)
            has("Didn't validate host key", "not in the trusted hosts file") ->
                return Explanation(Outcome.FAILED, Msg.of(R.string.err_host_key_unknown), Msg.of(R.string.err_host_key_unknown_hint), hostKeyProblem = true)
            has("Permission denied (publickey", "No auth methods could be used", "Bad password", "Permission denied, please try again") ->
                return fail(
                    R.string.err_login_refused,
                    R.string.err_login_refused_hint
                )
            has("Connection refused") ->
                return fail(R.string.err_connection_refused, R.string.err_connection_refused_hint)
            has("No route to host", "Network is unreachable", "Connection timed out", "timed out") ->
                return fail(R.string.err_unreachable, R.string.err_unreachable_hint)
            has("Name or service not known", "No address associated", "couldn't resolve", "Exited: Error resolving") ->
                return fail(R.string.err_unknown_host, R.string.err_unknown_host_hint)
            has("rsync: command not found", "rsync: not found") ->
                return fail(R.string.err_no_remote_rsync, R.string.err_no_remote_rsync_hint)
            has("Failed opening private key", "Bad private key", "not a valid private key", "Failed loading") && has("key") ->
                return fail(R.string.err_bad_key, R.string.err_bad_key_hint)
            has("auth failed on module", "@ERROR: auth failed") ->
                return fail(R.string.err_daemon_auth, R.string.err_daemon_auth_hint)
            has("@ERROR: Unknown module") ->
                return fail(R.string.err_daemon_module, R.string.err_daemon_module_hint)
            has("No space left on device") ->
                return fail(R.string.err_no_space, null)
        }

        return when (exitCode) {
            0 -> Explanation(Outcome.SUCCESS, Msg.of(R.string.run_up_to_date), null)
            24 -> Explanation(Outcome.WARNING, Msg.of(R.string.err_vanished), Msg.of(R.string.err_vanished_hint))
            23 -> {
                val denied = has("Permission denied")
                Explanation(
                    Outcome.WARNING, Msg.of(R.string.err_partial),
                    Msg.of(if (denied) R.string.err_partial_denied_hint else R.string.err_partial_hint)
                )
            }
            1 -> fail(R.string.err_options, R.string.err_options_hint)
            2 -> fail(R.string.err_protocol, null)
            3 -> fail(R.string.err_paths, R.string.err_paths_hint)
            5 -> fail(
                R.string.err_not_daemon,
                R.string.err_not_daemon_hint
            )
            10 -> fail(R.string.err_network, R.string.err_network_hint)
            11 -> fail(R.string.err_file_io, R.string.err_file_io_hint)
            12 -> fail(R.string.err_dropped, R.string.err_dropped_hint)
            20 -> Explanation(Outcome.CANCELLED, Msg.of(R.string.run_stopped), null)
            30, 35 -> fail(R.string.err_timeout, null)
            255 -> fail(R.string.err_ssh, R.string.err_ssh_hint)
            127 -> fail(R.string.err_no_rsync, R.string.err_no_rsync_hint)
            else -> Explanation(Outcome.FAILED, Msg.of(R.string.err_exit_code, exitCode), Msg.of(R.string.err_unknown_hint))
        }
    }

    private fun fail(@StringRes title: Int, @StringRes hint: Int?) =
        Explanation(Outcome.FAILED, Msg.of(title), hint?.let { Msg.of(it) })
}
