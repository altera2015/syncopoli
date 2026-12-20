package org.amoradi.syncopoli.sync

import org.amoradi.syncopoli.Msg
import org.amoradi.syncopoli.R
import org.amoradi.syncopoli.data.Outcome
import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorExplainerTest {
    private fun title(code: Int, vararg output: String) = ErrorExplainer.explain(code, output.toList(), cancelled = false).title

    @Test
    fun outcomesByExitCode() {
        assertEquals(Outcome.SUCCESS, ErrorExplainer.explain(0, emptyList(), false).outcome)
        assertEquals(Outcome.WARNING, ErrorExplainer.explain(23, emptyList(), false).outcome)
        assertEquals(Outcome.WARNING, ErrorExplainer.explain(24, emptyList(), false).outcome)
        assertEquals(Outcome.FAILED, ErrorExplainer.explain(12, emptyList(), false).outcome)
        assertEquals(Outcome.CANCELLED, ErrorExplainer.explain(255, emptyList(), cancelled = true).outcome)
        assertEquals(Msg.of(R.string.err_exit_code, 99), title(99))
    }

    @Test
    fun sshAndNetworkMessagesWinOverGenericCodes() {
        assertEquals(Msg.of(R.string.err_host_key_changed), title(255, "Host key mismatch for nas !"))
        assertEquals(true, ErrorExplainer.explain(255, listOf("Host key mismatch for nas !"), false).hostKeyProblem)
        assertEquals(Msg.of(R.string.err_host_key_unknown), title(255, "Host 'nas' is not in the trusted hosts file."))
        assertEquals(false, ErrorExplainer.explain(255, listOf("Exited: Connection refused"), false).hostKeyProblem)
        assertEquals(Msg.of(R.string.err_login_refused), title(255, "Exited: No auth methods could be used."))
        assertEquals(Msg.of(R.string.err_connection_refused), title(255, "Exited: Error connecting: Connection refused"))
        assertEquals(Msg.of(R.string.err_unreachable), title(255, "Exited: Error connecting: No route to host"))
        assertEquals(Msg.of(R.string.err_unknown_host), title(255, "Exited: Error resolving 'nass' port '22'. Name or service not known"))
        assertEquals(Msg.of(R.string.err_no_remote_rsync), title(127, "bash: rsync: command not found"))
        assertEquals(Msg.of(R.string.err_daemon_auth), title(5, "@ERROR: auth failed on module photos"))
        assertEquals(Msg.of(R.string.err_daemon_module), title(5, "@ERROR: Unknown module 'nope'"))
        assertEquals(Msg.of(R.string.err_no_space), title(11, "write failed: No space left on device (28)"))
    }

    @Test
    fun completedRunsIgnoreScaryLookingFileNames() {
        // A run that finished must not be reported as a login failure because a file name matched.
        assertEquals(Msg.of(R.string.run_up_to_date), title(0, "docs/Permission denied (publickey).txt"))
        assertEquals(Msg.of(R.string.err_partial), title(23, "docs/Connection refused.md"))
    }

    @Test
    fun partialTransferMentionsPermissions() {
        val e = ErrorExplainer.explain(23, listOf("rsync: send_files failed to open \"x\": Permission denied (13)"), false)
        assertEquals(Msg.of(R.string.err_partial_denied_hint), e.hint)
    }
}
