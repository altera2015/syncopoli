package org.amoradi.syncopoli.data

import org.amoradi.syncopoli.data.SettingsStore.Companion.KEY_AS_ROOT
import org.amoradi.syncopoli.data.SettingsStore.Companion.KEY_PORT
import org.amoradi.syncopoli.data.SettingsStore.Companion.KEY_PRIVATE_KEY
import org.amoradi.syncopoli.data.SettingsStore.Companion.KEY_RSYNC_PASSWORD
import org.amoradi.syncopoli.data.SettingsStore.Companion.KEY_SERVER_ADDRESS
import org.amoradi.syncopoli.data.SettingsStore.Companion.KEY_SSH_PASSWORD
import org.amoradi.syncopoli.data.SettingsStore.Companion.KEY_WIFI_ONLY
import org.amoradi.syncopoli.testutil.FakeCipher
import org.amoradi.syncopoli.testutil.FakePrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsStoreTest {
    private val prefs = FakePrefs()
    private val cipher = FakeCipher()

    @Test
    fun defaultsWhenEmpty() {
        val s = SettingsStore(prefs, cipher).current
        assertEquals(Settings(), s)
        assertFalse(s.isServerConfigured)
    }

    @Test
    fun passwordsAreStoredEncryptedAndReadBack() {
        SettingsStore(prefs, cipher).update { it.copy(sshPassword = "hunter2", rsyncPassword = "daemon-pw") }
        val rawSsh = prefs.getString(KEY_SSH_PASSWORD, "")!!
        val rawRsync = prefs.getString(KEY_RSYNC_PASSWORD, "")!!
        assertTrue(SecretCipher.isEncrypted(rawSsh))
        assertFalse("plain text leaked into prefs", "hunter2" in rawSsh || "daemon-pw" in rawRsync)

        val reloaded = SettingsStore(prefs, cipher).current
        assertEquals("hunter2", reloaded.sshPassword)
        assertEquals("daemon-pw", reloaded.rsyncPassword)
    }

    @Test
    fun emptyPasswordsStayEmpty() {
        SettingsStore(prefs, cipher).update { it.copy(serverAddress = "nas") }
        assertEquals("", prefs.getString(KEY_SSH_PASSWORD, null))
    }

    @Test
    fun plainTextPasswordsFromOlderVersionsAreMigrated() {
        prefs.values[KEY_SSH_PASSWORD] = "old-plain"
        val store = SettingsStore(prefs, cipher)
        assertEquals("old-plain", store.current.sshPassword)
        assertTrue(SecretCipher.isEncrypted(prefs.getString(KEY_SSH_PASSWORD, "")!!))
    }

    @Test
    fun undecryptablePasswordReadsAsEmpty() {
        SettingsStore(prefs, cipher).update { it.copy(sshPassword = "secret") }
        cipher.failDecrypt = true
        assertEquals("", SettingsStore(prefs, cipher).current.sshPassword)
    }

    @Test
    fun portAndFrequencyAreStoredAsStringsLikeTheOriginalApp() {
        SettingsStore(prefs, cipher).update { it.copy(port = 2222, frequencyHours = 6) }
        assertEquals("2222", prefs.values[KEY_PORT])
        assertEquals(2222, SettingsStore(prefs, cipher).current.port)
    }

    @Test
    fun exportLeavesOutPasswords() {
        val store = SettingsStore(prefs, cipher)
        store.update { it.copy(serverAddress = "nas", sshPassword = "pw", rsyncPassword = "pw2") }
        val exported = store.exportValues()
        assertEquals("nas", exported[KEY_SERVER_ADDRESS])
        assertFalse(KEY_SSH_PASSWORD in exported)
        assertFalse(KEY_RSYNC_PASSWORD in exported)
    }

    @Test
    fun importEncryptsPlainPasswordsFromOriginalExports() {
        val store = SettingsStore(prefs, cipher)
        store.importValues(mapOf(KEY_SSH_PASSWORD to "from-file"))
        assertEquals("from-file", store.current.sshPassword)
        assertTrue(SecretCipher.isEncrypted(prefs.getString(KEY_SSH_PASSWORD, "")!!))
    }

    @Test
    fun importCoercesTypesInsteadOfStoringWhateverTheFileHas() {
        val store = SettingsStore(prefs, cipher)
        store.importValues(mapOf(KEY_WIFI_ONLY to "true", KEY_PORT to 2200, KEY_SERVER_ADDRESS to mapOf("x" to 1)))
        assertTrue(store.current.wifiOnly)
        assertEquals(2200, store.current.port)
        assertEquals("", store.current.serverAddress)
    }

    @Test
    fun importCannotSwitchOnRootButCanSwitchItOff() {
        val store = SettingsStore(prefs, cipher)
        store.importValues(mapOf(KEY_AS_ROOT to true))
        assertFalse(store.current.asRoot)
        store.update { it.copy(asRoot = true) }
        store.importValues(mapOf(KEY_AS_ROOT to false))
        assertFalse(store.current.asRoot)
    }

    @Test
    fun importIgnoresUnknownKeys() {
        val store = SettingsStore(prefs, cipher)
        store.importValues(mapOf("evil_key" to "x"))
        assertFalse("evil_key" in prefs.values)
    }

    @Test
    fun importKeepsTheCurrentKeyWhenTheFileHasOneThisAppCantRead() {
        val readable = setOf("/data/user/0/fork/files/key")
        val store = SettingsStore(prefs, cipher) { it in readable }
        store.update { it.copy(privateKeyPath = "/data/user/0/fork/files/key") }
        store.importValues(mapOf(KEY_PRIVATE_KEY to "/data/user/0/org.amoradi.syncopoli/files/id_rsa"))
        assertEquals("/data/user/0/fork/files/key", store.current.privateKeyPath)
    }

    @Test
    fun importTakesAKeyPathThatIsReadable() {
        val store = SettingsStore(prefs, cipher) { true }
        store.importValues(mapOf(KEY_PRIVATE_KEY to "/data/user/0/fork/files/key"))
        assertEquals("/data/user/0/fork/files/key", store.current.privateKeyPath)
    }
}
