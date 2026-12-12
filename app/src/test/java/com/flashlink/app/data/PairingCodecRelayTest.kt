package com.flashlink.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PairingCodecRelayTest {
    private val secret = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"
    private val inbox = "CxIZICcuNTxDSlFYX2ZtdHuCiZCXnqWss7rByM_W3eQ"

    @Test
    fun relayFieldsSurviveRoundTrip() {
        val invite = PairingInvite(
            deviceId = "device-123",
            deviceName = "Alex's phone",
            host = "192.168.1.42",
            port = 8765,
            secret = secret,
            relayUrl = "wss://relay.example.com",
            relayInbox = inbox,
        )

        val decoded = PairingCodec.decode(PairingCodec.encode(invite))

        assertEquals(invite, decoded)
        assertEquals("wss://relay.example.com", decoded.relayUrl)
        assertEquals(inbox, decoded.relayInbox)
    }

    @Test
    fun legacyPairingCodesStillDecode() {
        val invite = PairingInvite(
            deviceId = "device-123",
            deviceName = "Alex's phone",
            host = "192.168.1.42",
            port = 8765,
            secret = secret,
        )

        val decoded = PairingCodec.decode(PairingCodec.encode(invite))

        assertEquals(invite, decoded)
        assertEquals(null, decoded.relayUrl)
    }

    @Test
    fun relayUrlMustUseWebSocketScheme() {
        val invite = PairingInvite(
            deviceId = "device-123",
            deviceName = "Alex's phone",
            host = "192.168.1.42",
            port = 8765,
            secret = secret,
            relayUrl = "https://relay.example.com",
            relayInbox = inbox,
        )

        assertThrows(IllegalArgumentException::class.java) {
            PairingCodec.decode(PairingCodec.encode(invite))
        }
    }

    @Test
    fun relayInboxMustBeThirtyTwoBytes() {
        val invite = PairingInvite(
            deviceId = "device-123",
            deviceName = "Alex's phone",
            host = "192.168.1.42",
            port = 8765,
            secret = secret,
            relayUrl = "wss://relay.example.com",
            relayInbox = "too-short",
        )

        assertThrows(IllegalArgumentException::class.java) {
            PairingCodec.decode(PairingCodec.encode(invite))
        }
    }

    @Test
    fun relayUrlAndInboxAreOptionalForLegacyCodes() {
        val invite = PairingInvite(
            deviceId = "device-123",
            deviceName = "Alex's phone",
            host = "192.168.1.42",
            port = 8765,
            secret = secret,
        )

        val decoded = PairingCodec.decode(PairingCodec.encode(invite))

        assertEquals(null, decoded.relayUrl)
        assertEquals(null, decoded.relayInbox)
    }
}
