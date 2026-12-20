package org.amoradi.syncopoli.sync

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
        assertEquals("rsync failed (code 99)", title(99))
    }

    @Test
    fun sshAndNetworkMessagesWinOverGenericCodes() {
        assertEquals(ErrorExplainer.HOST_KEY_CHANGED, title(255, "Host key mismatch for nas !"))
        assertEquals(ErrorExplainer.HOST_KEY_UNKNOWN, title(255, "Host 'nas' is not in the trusted hosts file."))
        assertEquals("The server refused the login", title(255, "Exited: No auth methods could be used."))
        assertEquals("The server refused the connection", title(255, "Exited: Error connecting: Connection refused"))
        assertEquals("Couldn't reach the server", title(255, "Exited: Error connecting: No route to host"))
        assertEquals("Couldn't find the server by name", title(255, "Exited: Error resolving 'nass' port '22'. Name or service not known"))
        assertEquals("rsync isn't installed on the server", title(127, "bash: rsync: command not found"))
        assertEquals("The rsync daemon refused the login", title(5, "@ERROR: auth failed on module photos"))
        assertEquals("The rsync daemon doesn't have that module", title(5, "@ERROR: Unknown module 'nope'"))
        assertEquals("The destination is out of space", title(11, "write failed: No space left on device (28)"))
    }

    @Test
    fun completedRunsIgnoreScaryLookingFileNames() {
        // A run that finished must not be reported as a login failure because a file name matched.
        assertEquals("Up to date", title(0, "docs/Permission denied (publickey).txt"))
        assertEquals("Finished with some files skipped", title(23, "docs/Connection refused.md"))
    }

    @Test
    fun partialTransferMentionsPermissions() {
        val e = ErrorExplainer.explain(23, listOf("rsync: send_files failed to open \"x\": Permission denied (13)"), false)
        assertEquals(true, e.hint!!.contains("permission denied"))
    }
}
