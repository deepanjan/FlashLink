package com.flashlink.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCodecTest {
    @Test
    fun encodeAndDecodeRoundTrip() {
        val invite = PairingInvite(
            deviceId = "device-123",
            deviceName = "Alex's phone",
            host = "192.168.1.42",
            port = 8765,
            secret = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8",
        )

        val encoded = PairingCodec.encode(invite)
        val decoded = PairingCodec.decode(encoded)

        assertEquals(invite, decoded)
        assertTrue(encoded.startsWith("FL1."))
    }

    /**
     * The code that people share must not carry the relay address.
     *
     * Every install already knows where to reach the other phone, so putting
     * the address in the code would only hand it to everyone the code reaches.
     */
    @Test
    fun aPairingCodeCarriesNoRelayAddress() {
        val invite = PairingInvite(
            deviceId = "device-123",
            deviceName = "Alex's phone",
            host = "192.168.1.42",
            port = 8765,
            secret = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8",
        )

        val encoded = PairingCodec.encode(invite)
        val payload = String(
            java.util.Base64.getUrlDecoder().decode(encoded.removePrefix("FL1.")),
            Charsets.UTF_8,
        )

        assertFalse(payload.contains("wss://"))
        assertFalse(payload.contains("http://"))
        assertEquals(null, PairingCodec.decode(encoded).relayUrl)
    }
}
