package com.flashlink.app.data

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards how large the pairing QR code gets.
 *
 * Every extra character in the pairing code adds a module to the QR symbol. A
 * denser symbol has fewer pixels per module once the other phone's camera sees
 * it, which is what makes a direct scan fail on some phones. The relay inbox is
 * deliberately left out of the code because the receiving phone derives it.
 */
class PairingQrSizeTest {
    private val relayUrl = "wss://sample-tunnel.trycloudflare.com"

    private fun modules(content: String): Int {
        val hints = mapOf(
            EncodeHintType.MARGIN to 0,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        return QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 1, 1, hints).width
    }

    /** 43 base64 characters, which is exactly 32 bytes without padding. */
    private val validInbox = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"

    private fun invite(relay: String?, includeInbox: Boolean): PairingInvite {
        val secret = "gZCL1o0pQ7spFB5upJsZOl7jkZj5DFANmfPNYxqRnct"
        return PairingInvite(
            version = 1,
            deviceId = "a0df9c7b-2c43-425f-8189-23c27ad8083a",
            deviceName = "Godlike",
            host = "192.168.29.155",
            port = 8765,
            secret = secret,
            relayUrl = relay,
            relayInbox = if (includeInbox) validInbox else null,
        )
    }

    @Test
    fun pairingCodeWithoutRelayStaysSmall() {
        val code = PairingCodec.encode(invite(relay = null, includeInbox = false))
        assertTrue("payload was ${code.length} chars", code.length <= 300)
        assertTrue("QR was ${modules(code)} modules", modules(code) <= 65)
    }

    @Test
    fun pairingCodeWithRelayStaysSmall() {
        val code = PairingCodec.encode(invite(relay = relayUrl, includeInbox = false))
        assertTrue("payload was ${code.length} chars", code.length <= 360)
        assertTrue("QR was ${modules(code)} modules", modules(code) <= 65)
    }

    @Test
    fun droppingTheRelayInboxMakesTheCodeSmaller() {
        val withInbox = PairingCodec.encode(invite(relay = relayUrl, includeInbox = true))
        val withoutInbox = PairingCodec.encode(invite(relay = relayUrl, includeInbox = false))
        assertTrue(
            "the derived inbox should not be part of the code",
            withoutInbox.length < withInbox.length,
        )
    }

    @Test
    fun legacyCodeWithRelayInboxStillDecodes() {
        val code = PairingCodec.encode(invite(relay = relayUrl, includeInbox = true))
        val decoded = PairingCodec.decode(code)
        assertEquals(relayUrl, decoded.relayUrl)
        assertEquals(validInbox, decoded.relayInbox)
    }
}
