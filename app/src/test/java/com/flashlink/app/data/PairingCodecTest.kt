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

    /**
     * The code leaves out the fields that are empty.
     *
     * Every extra character adds a square to the QR code, and a denser code is
     * harder for the other phone's camera to read. The fields that carry
     * nothing are simply not written.
     */
    @Test
    fun emptyFieldsAreLeftOutOfTheCode() {
        val invite = PairingInvite(
            deviceId = "device-123",
            deviceName = "Alex's phone",
            host = "192.168.1.42",
            port = 8765,
            secret = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8",
        )

        val payload = String(
            java.util.Base64.getUrlDecoder().decode(
                PairingCodec.encode(invite).removePrefix("FL1."),
            ),
            Charsets.UTF_8,
        )

        assertFalse("the version is left out when it is the usual one: $payload", payload.contains("version"))
        assertFalse("the empty relay is left out: $payload", payload.contains("relayUrl"))
        assertFalse("the empty relay is left out: $payload", payload.contains("relayInbox"))
    }

    /**
     * A code from an older version still reads.
     *
     * The earlier builds wrote every field out, even the empty ones. A phone
     * that is still on that version has to be able to read a new code, so the
     * fields that are missing must fall back to their usual value.
     */
    @Test
    fun anOlderCodeWithEveryFieldStillReads() {
        val olderPayload = """
            {"version":1,"deviceId":"device-123","deviceName":"Alex's phone","host":"192.168.1.42","port":8765,"secret":"AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8","relayUrl":null,"relayInbox":null}
        """.trimIndent()
        val code = "FL1." + java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(olderPayload.toByteArray(Charsets.UTF_8))

        val decoded = PairingCodec.decode(code)

        assertEquals(1, decoded.version)
        assertEquals("device-123", decoded.deviceId)
        assertEquals(null, decoded.relayUrl)
        assertEquals(null, decoded.relayInbox)
    }
}
