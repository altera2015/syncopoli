package org.amoradi.syncopoli.sync

import org.amoradi.syncopoli.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CommandSafetyTest {
    private fun server(address: String, user: String = "ron") = Settings(serverAddress = address, username = user)

    @Test
    fun acceptsOrdinaryServers() {
        for (a in listOf("nas", "nas.local", "my-server.example.com", "192.168.1.10", "fe80::1%wlan0", "[2001:db8::1]", "host_1")) {
            RsyncRunner.requireSafeServer(server(a))
        }
        for (u in listOf("ron", "ron.w", "backup-user", "user@domain", "DOMAIN\\user")) {
            RsyncRunner.requireSafeServer(server("nas", u))
        }
    }

    @Test
    fun rejectsAddressesReadAsOptionsOrHops() {
        val bad = listOf(
            "", "-oProxyCommand=sh", "-J", "host -y", "host\nevil ssh-ed25519 AAAA", "a,b", "evil@host",
            "host/22", "host^22", "host;reboot", "\$(reboot)", "host\t", " host",
        )
        for (a in bad) {
            assertThrows(a, IllegalArgumentException::class.java) { RsyncRunner.requireSafeServer(server(a)) }
        }
    }

    @Test
    fun rejectsUsernamesReadAsOptions() {
        for (u in listOf("", "-e", "--rsh=sh", "a b", "a\nb", "a:b", "a/b", "a,b@c")) {
            assertThrows(u, IllegalArgumentException::class.java) { RsyncRunner.requireSafeServer(server("nas", u)) }
        }
    }

    @Test
    fun shellQuoteKeepsMetacharactersLiteral() {
        assertEquals("'/sdcard/My Photos'", RsyncRunner.shellQuote("/sdcard/My Photos"))
        assertEquals("'a;reboot \$(id) `id`'", RsyncRunner.shellQuote("a;reboot \$(id) `id`"))
        assertEquals("'it'\\''s'", RsyncRunner.shellQuote("it's"))
        assertEquals("''", RsyncRunner.shellQuote(""))
    }

    @Test
    fun sshCommandQuotesTheKeyPath() {
        val s = Settings(port = 2222, privateKeyPath = "/sdcard/My Keys/id -J evil 'x'")
        assertEquals(
            "'/lib/libssh.so' -p 2222 -i '/sdcard/My Keys/id -J evil ''x'''",
            RsyncRunner.sshCommand("/lib/libssh.so", s),
        )
        assertEquals("'/lib/libssh.so' -p 22", RsyncRunner.sshCommand("/lib/libssh.so", Settings()))
    }
}
