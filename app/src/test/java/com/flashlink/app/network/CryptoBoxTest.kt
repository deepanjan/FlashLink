package com.flashlink.app.network

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Base64

class CryptoBoxTest {
    @Test
    fun encryptAndDecryptRoundTrip() {
        val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { it.toByte() })
        val plainText = "A private flash message".toByteArray()

        val encrypted = CryptoBox.encrypt(plainText, secret)
        val decrypted = CryptoBox.decrypt(encrypted, secret)

        assertArrayEquals(plainText, decrypted)
        assertFalse(plainText.contentEquals(encrypted))
    }

    @Test
    fun pairSecretDerivationIsSymmetric() {
        val firstSecret = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { it.toByte() })
        val secondSecret = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { (it + 1).toByte() })

        val first = CryptoBox.derivePairSecret("device-a", firstSecret, "device-b", secondSecret)
        val second = CryptoBox.derivePairSecret("device-b", secondSecret, "device-a", firstSecret)

        assertArrayEquals(first.toByteArray(), second.toByteArray())
    }

    @Test
    fun tamperedPayloadIsRejected() {
        val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { it.toByte() })
        val encrypted = CryptoBox.encrypt("hello".toByteArray(), secret)
        encrypted[encrypted.lastIndex] = (encrypted.last() + 1).toByte()

        runCatching { CryptoBox.decrypt(encrypted, secret) }
            .onSuccess { error("Tampered payload should fail authentication") }
    }
}
