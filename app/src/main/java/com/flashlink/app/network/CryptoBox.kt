package com.flashlink.app.network

import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object CryptoBox {
    private const val Algorithm = "AES/GCM/NoPadding"
    private const val KeySize = 32
    private const val IvSize = 12
    private const val TagBits = 128

    fun newSecret(): String {
        val bytes = ByteArray(KeySize)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun derivePairSecret(
        firstDeviceId: String,
        firstDeviceSecret: String,
        secondDeviceId: String,
        secondDeviceSecret: String,
    ): String {
        val firstIsLower = firstDeviceId <= secondDeviceId
        val orderedFirstId = if (firstIsLower) firstDeviceId else secondDeviceId
        val orderedSecondId = if (firstIsLower) secondDeviceId else firstDeviceId
        val orderedFirstSecret = if (firstIsLower) firstDeviceSecret else secondDeviceSecret
        val orderedSecondSecret = if (firstIsLower) secondDeviceSecret else firstDeviceSecret
        val keyBytes = Base64.getUrlDecoder().decode(orderedFirstSecret)
        val data = "$orderedSecondSecret|$orderedFirstId|$orderedSecondId"
            .toByteArray(Charsets.UTF_8)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(keyBytes, "HmacSHA256"))
        val digest = mac.doFinal(data)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun deriveRelayInbox(deviceId: String, secret: String): String {
        val keyBytes = Base64.getUrlDecoder().decode(secret)
        require(keyBytes.size == KeySize) { "Invalid FlashLink key" }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(keyBytes, "HmacSHA256"))
        val digest = mac.doFinal(
            "flashlink-relay-v1|$deviceId".toByteArray(Charsets.UTF_8),
        )
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun encrypt(plainText: ByteArray, secret: String): ByteArray {
        val key = keyFor(secret)
        val iv = ByteArray(IvSize).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance(Algorithm)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TagBits, iv))
        val cipherText = cipher.doFinal(plainText)
        return ByteBuffer.allocate(iv.size + cipherText.size)
            .put(iv)
            .put(cipherText)
            .array()
    }

    fun decrypt(payload: ByteArray, secret: String): ByteArray {
        require(payload.size > IvSize) { "Encrypted payload is incomplete" }
        val buffer = ByteBuffer.wrap(payload)
        val iv = ByteArray(IvSize)
        buffer.get(iv)
        val cipherText = ByteArray(buffer.remaining())
        buffer.get(cipherText)

        val cipher = Cipher.getInstance(Algorithm)
        cipher.init(Cipher.DECRYPT_MODE, keyFor(secret), GCMParameterSpec(TagBits, iv))
        return cipher.doFinal(cipherText)
    }

    private fun keyFor(secret: String): SecretKeySpec {
        val keyBytes = Base64.getUrlDecoder().decode(secret)
        require(keyBytes.size == KeySize) { "Invalid FlashLink key" }
        return SecretKeySpec(keyBytes, "AES")
    }
}
