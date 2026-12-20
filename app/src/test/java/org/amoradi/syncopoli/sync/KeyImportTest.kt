package org.amoradi.syncopoli.sync

import org.amoradi.syncopoli.Msg
import org.amoradi.syncopoli.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyImportTest {
    @Test
    fun publicKeysAreRecognised() {
        assertEquals(Msg.of(R.string.key_public), KeyImport.precheck("ssh-ed25519 AAAAC3Nz... ron@pc\n")!!.title)
        assertEquals(Msg.of(R.string.key_public), KeyImport.precheck("ecdsa-sha2-nistp256 AAAA ron@pc")!!.title)
        assertEquals(Msg.of(R.string.key_public), KeyImport.precheck("-----BEGIN PUBLIC KEY-----\n...")!!.title)
    }

    @Test
    fun encryptedPemNeedsThePassphraseRemoved() {
        val pem = "-----BEGIN RSA PRIVATE KEY-----\nProc-Type: 4,ENCRYPTED\nDEK-Info: AES-128-CBC,00\n\nabc\n"
        assertEquals(Msg.of(R.string.key_passphrase), KeyImport.precheck(pem)!!.title)
    }

    @Test
    fun hugeFilesAreRejected() {
        assertEquals(Msg.of(R.string.key_too_big), KeyImport.precheck("x".repeat(KeyImport.MAX_KEY_CHARS + 1))!!.title)
    }

    @Test
    fun privateKeysPassToConversion() {
        assertNull(KeyImport.precheck("-----BEGIN OPENSSH PRIVATE KEY-----\nb3BlbnNzaC1rZXktdjEAAAAA\n-----END OPENSSH PRIVATE KEY-----\n"))
        assertNull(KeyImport.precheck("-----BEGIN RSA PRIVATE KEY-----\nMIIE\n-----END RSA PRIVATE KEY-----\n"))
    }

    @Test
    fun copyStopsAtTheLimit() {
        val out = java.io.ByteArrayOutputStream()
        KeyImport.copyAtMost(java.io.ByteArrayInputStream(ByteArray(100_000)), out, 20_001)
        assertEquals(20_001, out.size())
        val small = java.io.ByteArrayOutputStream()
        KeyImport.copyAtMost(java.io.ByteArrayInputStream(ByteArray(10)), small, 20_001)
        assertEquals(10, small.size())
    }
}
