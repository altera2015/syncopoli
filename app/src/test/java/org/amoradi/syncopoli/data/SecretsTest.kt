package org.amoradi.syncopoli.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator

/** The AES-GCM code the Keystore cipher uses, with a software key. */
class SecretsTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val cipher = AesGcmCipher { key }

    @Test
    fun roundTrips() {
        for (p in listOf("a", "pässwörd ✓", "x".repeat(1000))) {
            assertEquals(p, cipher.decrypt(cipher.encrypt(p)))
        }
    }

    @Test
    fun outputIsPrefixedAndHidesThePlainText() {
        val enc = cipher.encrypt("hunter2")
        assertTrue(SecretCipher.isEncrypted(enc))
        assertTrue("hunter2" !in enc)
    }

    @Test
    fun freshIvEachTime() {
        assertNotEquals(cipher.encrypt("same"), cipher.encrypt("same"))
    }

    @Test
    fun tamperedOrForeignDataFailsInsteadOfDecryptingWrongly() {
        val enc = cipher.encrypt("hunter2")
        val flipped = enc.dropLast(2) + (if (enc[enc.length - 2] == 'A') "B" else "A") + enc.last()
        assertNull(cipher.decrypt(flipped))
        assertNull(cipher.decrypt("enc1:not base64!"))
        val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertNull(AesGcmCipher { otherKey }.decrypt(enc))
    }
}
