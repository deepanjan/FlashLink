package com.flashlink.app.data

import com.flashlink.app.network.NetworkConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayUrlPolicyTest {
    @Test
    fun aFreshInstallUsesTheRelayThatShipsWithTheApp() {
        assertEquals(NetworkConstants.DefaultRelayUrl, RelayUrlPolicy.resolve(null))
    }

    @Test
    fun theShippedRelayIsAValidWebSocketAddress() {
        assertTrue(NetworkConstants.DefaultRelayUrl.startsWith("wss://"))
    }

    @Test
    fun aClearedSettingKeepsTheAppOnTheLocalNetwork() {
        assertEquals("", RelayUrlPolicy.resolve(""))
        assertEquals("", RelayUrlPolicy.resolve("   "))
    }

    @Test
    fun aChosenRelayIsKept() {
        val custom = "wss://relay.example.com"
        assertEquals(custom, RelayUrlPolicy.resolve(custom))
    }

    @Test
    fun aDeadQuickTunnelIsReplacedWithTheShippedRelay() {
        val dead = "wss://sample-tunnel.trycloudflare.com"
        assertEquals(NetworkConstants.DefaultRelayUrl, RelayUrlPolicy.resolve(dead))
    }

    @Test
    fun quickTunnelsAreRecognized() {
        assertTrue(RelayUrlPolicy.isTemporaryTunnel("wss://sample-tunnel.trycloudflare.com"))
        assertTrue(RelayUrlPolicy.isTemporaryTunnel("wss://ABC.TRYCLOUDFLARE.COM"))
        assertFalse(RelayUrlPolicy.isTemporaryTunnel("wss://relay-address-kept-private"))
        assertFalse(RelayUrlPolicy.isTemporaryTunnel("wss://relay.example.com"))
    }
}
