package org.amoradi.syncopoli.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteBrowserTest {
    @Test
    fun parsesFolderListing() {
        // Captured from `rsync --list-only` against an rsync daemon.
        val out = """
            drwxrwxr-x             80 2026/12/19 16:01:20 .
            drwxrwx---            100 2026/12/19 15:58:27 arsync-test
            -rw-rw----     40,000,000 2026/12/19 15:42:00 IMG_0001.jpg
            drwxrwxr-x             40 2026/12/19 16:01:20 my album
            lrwxrwxrwx              7 2026/12/19 16:01:20 link
        """.trimIndent().lines()
        assertEquals(listOf("arsync-test", "my album"), RemoteBrowser.parseFolders(out))
    }

    @Test
    fun parsesModuleList() {
        val out = listOf("test           \t", "photos         \tFamily photos", "")
        assertEquals(listOf("test", "photos"), RemoteBrowser.parseModules(out))
    }
}
