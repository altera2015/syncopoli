package org.amoradi.syncopoli.sync

import org.amoradi.syncopoli.data.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RsyncOutputTest {
    private fun parse(text: String): Triple<List<ProgressLine>, List<String>, RsyncOutputParser> {
        val progress = mutableListOf<ProgressLine>()
        val lines = mutableListOf<String>()
        val p = RsyncOutputParser({ progress += it }, { lines += it })
        text.forEach(p::feed)
        p.flush()
        return Triple(progress, lines, p)
    }

    @Test
    fun parsesRsync35Output() {
        // Captured from rsync 3.5 with -v --no-inc-recursive --info=progress2 --stats
        val out = "building file list ... done\nimg1.jpg\n" +
            "\r         32,768B   0%       0B/s    0:00:00  \r     31,457,280B  32%   43.2MB/s    0:00:00 (xfr#1, to-chk=4/6)\n" +
            "sub/\nsub/it's a photo.jpg\n" +
            "\r     95,420,416B 100%   43.7MB/s    0:00:02 (xfr#4, to-chk=0/6)\n\n" +
            "Number of files: 6 (reg: 4, dir: 2)\nNumber of regular files transferred: 4\n" +
            "Total file size: 95,420,416 bytes\nTotal transferred file size: 95,420,416 bytes\n" +
            "sent 95,444,015 bytes  received 91 bytes  38,177,642.40 bytes/sec\n"
        val (progress, lines, p) = parse(out)
        assertEquals(3, progress.size)
        val mid = progress[1]
        assertEquals(31_457_280L, mid.bytes)
        assertEquals(32, mid.percent)
        assertEquals(43.2 * 1024 * 1024, mid.bytesPerSecond, 1.0)
        assertEquals(1, mid.transferred)
        assertEquals(4, mid.toCheck)
        assertEquals(6, mid.totalFiles)
        assertTrue(mid.listComplete)
        assertTrue("img1.jpg" in lines)
        assertTrue("sub/it's a photo.jpg" in lines)
        assertEquals(4, p.stats.filesTransferred)
        assertEquals(6, p.stats.files)
        assertEquals(95_420_416L, p.stats.transferredSize)
    }

    @Test
    fun parsesRsync31Format() {
        // rsync 3.1.x (the bundled one) prints no B after the byte count and kB/s rates.
        val p = RsyncOutputParser.parseProgress("  1,234,567  45%  512.00kB/s    0:00:12 (xfr#3, ir-chk=10/20)")
        assertNotNull(p)
        assertEquals(1_234_567L, p!!.bytes)
        assertEquals(45, p.percent)
        assertEquals(512.0 * 1024, p.bytesPerSecond, 0.1)
        assertEquals(false, p.listComplete)
        assertNull(RsyncOutputParser.parseProgress("sent 1,234 bytes  received 5 bytes"))
    }

    @Test
    fun reportsScanStart() {
        var started = false
        val p = RsyncOutputParser({}, {}, { started = true })
        "building file list ... ".forEach(p::feed)
        assertTrue("scan noticed before the line ends", started)
    }

    @Test
    fun explainsCommonFailures() {
        assertEquals(Outcome.SUCCESS, ErrorExplainer.explain(0, listOf("Connection refused.jpg"), false).outcome)
        assertEquals("The server refused the login",
            ErrorExplainer.explain(255, listOf("ssh: Exited: Disconnect received", "Permission denied (publickey)."), false).title)
        assertEquals("The server's identity isn't trusted yet",
            ErrorExplainer.explain(255, listOf("ssh: Exited: Didn't validate host key"), false).title)
        assertEquals(Outcome.WARNING, ErrorExplainer.explain(24, emptyList(), false).outcome)
        assertEquals(Outcome.CANCELLED, ErrorExplainer.explain(20, emptyList(), true).outcome)
    }

    @Test
    fun tokenizerMatchesOriginalApp() {
        // Cases ported from the original Syncopoli ArgumentTokenizerTest.
        val t = RsyncRunner::tokenize
        assertEquals(listOf("hello"), t("hello"))
        assertEquals(listOf("hello", "world"), t("hello world"))
        assertEquals(listOf("hello world"), t("hello\\ world"))
        assertEquals(listOf("hello'", "world"), t("hello\\' world"))
        assertEquals(listOf("hello\"", "world"), t("hello\\\" world"))
        assertEquals(listOf("hello\\world"), t("hello\\\\world"))
        assertEquals(listOf("hell", "o w", "orld"), t("hell 'o w' orld"))
        assertEquals(listOf("hello w", "orld"), t("hell'o w' orld"))
        assertEquals(listOf("hell", "o w", "orld"), t("hell \"o w\" orld"))
        assertEquals(listOf("hello w", "orld"), t("hell\"o w\" orld"))
        assertThrows(IllegalArgumentException::class.java) { t("hell 'o w orld") }
        assertThrows(IllegalArgumentException::class.java) { t("hell \"o w orld") }
    }

    @Test
    fun tokenizesLikeAShell() {
        assertEquals(listOf("-vrlt", "--exclude=a b", "--x='q'", "c d"),
            RsyncRunner.tokenize("""-vrlt "--exclude=a b" --x="'q'" c\ d"""))
        assertEquals(emptyList<String>(), RsyncRunner.tokenize("   "))
    }
}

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

class HomeRelativeTest {
    @Test
    fun stripsTilde() {
        assertEquals("Photos/2024", RsyncRunner.homeRelative("~/Photos/2024"))
        assertEquals(".", RsyncRunner.homeRelative("~"))
        assertEquals("/srv/photos", RsyncRunner.homeRelative("/srv/photos"))
        assertEquals("my album", RsyncRunner.homeRelative("my album"))
    }
}

class HostKeysTest {
    @Test
    fun fingerprintMatchesDropbear() {
        // Key from a known_hosts line; dropbear printed "sha1!! c9:3c:…:45:fa" for the same server.
        assertEquals(
            "c9:3c:dd:e6:41:29:cb:de:0e:78:c9:55:52:96:84:ee:db:3d:45:fa",
            HostKeys.fingerprintOf("AAAAC3NzaC1lZDI1NTE5AAAAIAo6PxAhxfvZ/zWRMRLFKu8UtyKZy+RjBNW8a8oUnbVj"),
        )
        assertEquals(null, HostKeys.fingerprintOf("not base64!"))
    }
}
