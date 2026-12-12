package com.flashlink.app.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RelayEndpointTest {
    @Test
    fun acceptsWebSocketUrls() {
        assertEquals("wss://relay.example.com", RelayEndpoint.normalize("wss://relay.example.com"))
        assertEquals("ws://relay.example.com", RelayEndpoint.normalize("ws://relay.example.com/"))
    }

    @Test
    fun rejectsNonWebSocketUrls() {
        assertNull(RelayEndpoint.normalize("https://relay.example.com"))
        assertNull(RelayEndpoint.normalize("relay.example.com"))
        assertNull(RelayEndpoint.normalize(""))
    }

    @Test
    fun convertsCommonUserInput() {
        assertEquals("wss://relay.example.com", RelayEndpoint.fromUserInput("relay.example.com"))
        assertEquals(
            "wss://relay.example.com",
            RelayEndpoint.fromUserInput("https://relay.example.com"),
        )
        assertEquals(
            "ws://relay.example.com",
            RelayEndpoint.fromUserInput("http://relay.example.com"),
        )
        assertNull(RelayEndpoint.fromUserInput("not a url"))
    }

    @Test
    fun relayInboxIsDeterministicAndDeviceSpecific() {
        val secret = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"
        val first = CryptoBox.deriveRelayInbox("device-a", secret)
        val second = CryptoBox.deriveRelayInbox("device-a", secret)
        val other = CryptoBox.deriveRelayInbox("device-b", secret)

        assertEquals(first, second)
        assertEquals(32, java.util.Base64.getUrlDecoder().decode(first).size)
        assert(first != other)
    }
}
