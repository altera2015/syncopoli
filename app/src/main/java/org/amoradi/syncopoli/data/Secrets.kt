package org.amoradi.syncopoli.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KEYSTORE = "AndroidKeyStore"

/** Encrypts the passwords kept in settings. */
interface SecretCipher {
    fun encrypt(plain: String): String

    /** The plain text, or null if [stored] can't be decrypted (for example, the key is gone). */
    fun decrypt(stored: String): String?

    companion object {
        /** Prefix of an encrypted value; anything else in the store is a plain-text legacy value. */
        const val PREFIX = "enc1:"
        fun isEncrypted(stored: String) = stored.startsWith(PREFIX)
    }
}

/**
 * AES-256-GCM with a key that lives in the Android Keystore: it never leaves the secure hardware
 * (where the phone has it) and isn't readable from the app's files, so a copy of the settings
 * file alone doesn't reveal the passwords. Stored as "enc1:" + base64(iv + ciphertext).
 */
class KeystoreCipher(alias: String = "syncopoli-secrets") : SecretCipher by AesGcmCipher({ keystoreKey(alias) })

private fun keystoreKey(alias: String): SecretKey {
    val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    (ks.getKey(alias, null) as? SecretKey)?.let { return it }
    val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
    gen.init(
        KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
    )
    return gen.generateKey()
}

/** AES-256-GCM with a key from [key]; tested on the JVM with a software key. */
class AesGcmCipher(private val key: () -> SecretKey) : SecretCipher {
    override fun encrypt(plain: String): String {
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.ENCRYPT_MODE, key())
        val out = c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return SecretCipher.PREFIX + Base64.getEncoder().encodeToString(out)
    }

    override fun decrypt(stored: String): String? = try {
        val bytes = Base64.getDecoder().decode(stored.removePrefix(SecretCipher.PREFIX))
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
        String(c.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
    } catch (e: Exception) {
        null
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
