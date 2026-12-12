package com.flashlink.app.data

import org.junit.Assert.assertEquals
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
}
