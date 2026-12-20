package org.amoradi.syncopoli.sync

import org.amoradi.syncopoli.data.Direction
import org.amoradi.syncopoli.data.Profile
import org.amoradi.syncopoli.data.Protocol
import org.amoradi.syncopoli.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandBuilderTest {
    private val ssh = Settings(protocol = Protocol.SSH, serverAddress = "nas", port = 22, username = "ron")
    private val daemon = Settings(protocol = Protocol.Rsync, serverAddress = "nas", port = 873, username = "ron")
    private val camera = Profile("Camera", listOf("/sdcard/DCIM/Camera"), "/srv/photos")

    private fun build(p: Profile, s: Settings) = RsyncRunner.buildCommand("/lib/rsync", "/lib/ssh", p, s)

    @Test
    fun sshUploadOrder() {
        val cmd = build(camera, ssh)
        assertEquals("/lib/rsync", cmd.first())
        assertEquals(listOf("--", "/sdcard/DCIM/Camera", "ron@nas:/srv/photos"), cmd.takeLast(3))
        assertEquals("'/lib/ssh' -p 22", cmd[cmd.indexOf("-e") + 1])
        assertTrue("--protect-args" in cmd)
    }

    @Test
    fun userOptionsComeFirstAndProgressFlagsWin() {
        val cmd = build(camera.copy(rsyncOptions = "--info=progress1 --exclude='a b'"), ssh.copy(rsyncOptions = "-av"))
        val i = { o: String -> cmd.indexOf(o) }
        assertTrue(i("-av") in 1 until i("--info=progress1"))
        assertTrue("--exclude=a b" in cmd)
        assertTrue(i("--info=progress1") < i("--info=progress2"))
        for (flag in listOf("--no-inc-recursive", "--outbuf=N", "--stats")) assertTrue(flag in cmd)
    }

    @Test
    fun downloadPutsRemoteSourcesFirst() {
        val p = Profile("Music", listOf("music", "~/podcasts"), "/sdcard/Music", direction = Direction.INCOMING)
        assertEquals(listOf("--", "ron@nas:music", "ron@nas:podcasts", "/sdcard/Music"), build(p, ssh).takeLast(4))
    }

    @Test
    fun daemonUsesModuleSyntaxAndPort() {
        val cmd = build(camera.copy(destination = "photos/phone"), daemon.copy(port = 8873))
        assertTrue("--port=8873" in cmd)
        assertTrue("-e" !in cmd)
        assertEquals("ron@nas::photos/phone", cmd.last())
    }

    @Test
    fun keyPathIsQuotedForRsyncsRemoteShellParsing() {
        val cmd = build(camera, ssh.copy(privateKeyPath = "/data/my key's"))
        assertEquals("'/lib/ssh' -p 22 -i '/data/my key''s'", cmd[cmd.indexOf("-e") + 1])
    }

    @Test
    fun pathsStartingWithDashStayPaths() {
        val cmd = build(camera.copy(sources = listOf("-rf")), ssh)
        assertTrue(cmd.indexOf("--") < cmd.indexOf("-rf"))
    }

    @Test
    fun rootWrapsEverySingleArgumentForTheShell() {
        val cmd = build(camera.copy(sources = listOf("/sdcard/\$(reboot); x")), ssh.copy(asRoot = true))
        assertEquals(listOf("su", "--preserve-environment", "--command"), cmd.take(3))
        assertEquals(4, cmd.size)
        assertTrue("'/sdcard/\$(reboot); x'" in cmd[3])
    }

    @Test
    fun unsafeServerIsRejectedBeforeAnythingRuns() {
        assertThrows(IllegalArgumentException::class.java) { build(camera, ssh.copy(serverAddress = "-oProxyCommand=x")) }
        assertThrows(IllegalArgumentException::class.java) { build(camera, ssh.copy(username = "-x")) }
    }

    @Test
    fun unclosedQuoteInOptionsIsAnError() {
        assertThrows(IllegalArgumentException::class.java) { build(camera.copy(rsyncOptions = "--exclude='oops"), ssh) }
    }

    @Test
    fun homeRelativeStripsTilde() {
        assertEquals("Photos/2024", RsyncRunner.homeRelative("~/Photos/2024"))
        assertEquals(".", RsyncRunner.homeRelative("~"))
        assertEquals(".", RsyncRunner.homeRelative("~/"))
        assertEquals("/srv/photos", RsyncRunner.homeRelative("/srv/photos"))
        assertEquals("my album", RsyncRunner.homeRelative("my album"))
    }
}
