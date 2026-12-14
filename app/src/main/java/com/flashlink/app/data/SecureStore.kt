package com.flashlink.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The key that protects everything this app keeps on the phone.
 *
 * The key lives in the Android Keystore, so it never enters the app's own
 * storage and cannot be read out of a copy of the data directory. On a phone
 * with a secure element the key never leaves the chip at all.
 *
 * Every secret the app stores - the device key, the keys of the friends, the
 * relay token and the chat history - is encrypted with it, so a copy of the
 * app's files is worth nothing without the phone.
 *
 * The key belongs to this installation. It is not backed up, which is why the
 * app turns off the backup of its data: a restored file could not be opened
 * with the key of another phone anyway.
 */
class SecureStore {
    private val key: SecretKey by lazy { loadOrCreateKey() }

    /** Encrypts bytes with AES-256-GCM. */
    fun encrypt(plainBytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(Algorithm)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val cipherText = cipher.doFinal(plainBytes)
        return cipher.iv + cipherText
    }

    /** Decrypts bytes that were encrypted by [encrypt]. */
    fun decrypt(payload: ByteArray): ByteArray? = runCatching {
        require(payload.size > IvSize) { "The encrypted value is too short" }
        val cipher = Cipher.getInstance(Algorithm)
        cipher.init(
            Cipher.DECRYPT_MODE,
            key,
            GCMParameterSpec(TagBits, payload, 0, IvSize),
        )
        cipher.doFinal(payload, IvSize, payload.size - IvSize)
    }.getOrNull()

    /**
     * Encrypts a value that is kept as text.
     *
     * The marker tells an encrypted value apart from one that was written
     * before the app started encrypting, so old installations can be read and
     * then rewritten.
     */
    fun encryptText(value: String): String {
        val encrypted = encrypt(value.toByteArray(Charsets.UTF_8))
        return Marker + Base64.getUrlEncoder().withoutPadding().encodeToString(encrypted)
    }

    /**
     * Reads a value that may be encrypted.
     *
     * @return the plain value, or null when the value is not encrypted
     */
    fun decryptText(value: String): String? {
        if (!value.startsWith(Marker)) return null
        val payload = runCatching {
            Base64.getUrlDecoder().decode(value.removePrefix(Marker))
        }.getOrNull() ?: return null
        return decrypt(payload)?.toString(Charsets.UTF_8)
    }

    /**
     * Reads a value that may be encrypted, and falls back to the plain text
     * of an installation that was written before the app encrypted anything.
     */
    fun readText(value: String): String = decryptText(value) ?: value

    /** True when the value was written in the encrypted form. */
    fun isEncrypted(value: String): Boolean = value.startsWith(Marker)

    private fun loadOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(AndroidKeyStore).apply { load(null) }
        (keyStore.getKey(KeyAlias, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, AndroidKeyStore)
        generator.init(
            KeyGenParameterSpec.Builder(
                KeyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KeySizeBits)
                .setRandomizedEncryptionRequired(true)
                // The app receives messages while it is in the background, so
                // the key must not need an unlock.
                .setUserAuthenticationRequired(false)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val Algorithm = "AES/GCM/NoPadding"
        const val AndroidKeyStore = "AndroidKeyStore"
        const val KeyAlias = "flashlink.storage.v1"
        const val KeySizeBits = 256
        const val IvSize = 12
        const val TagBits = 128
        const val Marker = "enc1:"
    }
}
