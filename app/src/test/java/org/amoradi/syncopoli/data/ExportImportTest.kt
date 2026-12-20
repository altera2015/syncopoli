package org.amoradi.syncopoli.data

import org.amoradi.syncopoli.testutil.FakeCipher
import org.amoradi.syncopoli.testutil.FakePrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportImportTest {
    private val profiles = listOf(
        Profile("Camera", listOf("/sdcard/DCIM/Camera"), "/srv/photos", "--exclude=.thumbnails"),
        Profile("Music", listOf("/a", "/b"), "music", direction = Direction.INCOMING),
    )

    @Test
    fun exportThenParseRoundTrips() {
        val store = SettingsStore(FakePrefs(), FakeCipher())
        store.update { it.copy(serverAddress = "nas.local", username = "ron", port = 2222, sshPassword = "pw") }
        val text = ExportImport.export(store, profiles)
        assertTrue("password must not be exported", "pw\"" !in text)

        val imp = ExportImport.parse(text)
        assertEquals(profiles, imp.profiles)
        assertEquals("nas.local", imp.globals!![SettingsStore.KEY_SERVER_ADDRESS])

        val other = SettingsStore(FakePrefs(), FakeCipher())
        other.importValues(imp.globals!!)
        assertEquals("nas.local", other.current.serverAddress)
        assertEquals(2222, other.current.port)
    }

    @Test
    fun readsVersion1BareArrayWithSingleSource() {
        val imp = ExportImport.parse("""[{"name":"Old","source":"/sdcard/x","destination":"y"}]""")
        assertNull(imp.globals)
        assertEquals(listOf(Profile("Old", listOf("/sdcard/x"), "y")), imp.profiles)
    }

    @Test
    fun readsOriginalAppV2Export() {
        val text = """
            {"version":2,
             "globals":{"pref_key_server_address":"10.0.0.2","pref_key_wifi_only":true,"pref_key_ssh_password":"plain"},
             "profiles":[{"name":"P","sources":["/s"],"destination":"d","rsync_options":"","direction":"OUTGOING"}]}
        """
        val imp = ExportImport.parse(text)
        assertEquals(true, imp.globals!!["pref_key_wifi_only"])
        assertEquals(1, imp.profiles.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownVersion() {
        ExportImport.parse("""{"version":7,"globals":{},"profiles":[]}""")
    }

    @Test(expected = Exception::class)
    fun rejectsNonJson() {
        ExportImport.parse("this is not an export")
    }
}
