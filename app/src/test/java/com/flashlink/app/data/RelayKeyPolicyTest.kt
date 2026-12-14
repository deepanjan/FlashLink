package com.flashlink.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Guards the rule that the key of the built-in relay is never handed to
 * another relay.
 *
 * The key belongs to the relay that ships with the app. A relay that the
 * user points the app at is somebody else's server, and that server must
 * never see the key.
 */
class RelayKeyPolicyTest {
    private val builtIn = "wss://relay.example.com"
    private val key = "a-key-that-must-not-leak"

    @Test
    fun theBuiltInRelayGetsTheKey() {
        assertEquals(key, RelayKeyPolicy.keyFor(builtIn, builtIn, key))
    }

    @Test
    fun theSameRelayWithATrailingSlashGetsTheKey() {
        assertEquals(key, RelayKeyPolicy.keyFor("$builtIn/", builtIn, key))
    }

    @Test
    fun anotherRelayNeverGetsTheKey() {
        assertNull(RelayKeyPolicy.keyFor("wss://somewhere.else.example", builtIn, key))
        assertNull(RelayKeyPolicy.keyFor("wss://relay.example.org", builtIn, key))
    }

    @Test
    fun aRelayThatOnlyLooksLikeTheBuiltInOneGetsNoKey() {
        assertNull(RelayKeyPolicy.keyFor("wss://relay.example.com.evil.test", builtIn, key))
    }

    @Test
    fun withoutAKeyThereIsNothingToSend() {
        assertNull(RelayKeyPolicy.keyFor(builtIn, builtIn, ""))
        assertNull(RelayKeyPolicy.keyFor(builtIn, builtIn, "   "))
    }

    @Test
    fun aBuildWithoutTheBuiltInRelayNeverSendsAKey() {
        assertNull(RelayKeyPolicy.keyFor("wss://relay.example.com", "", key))
    }
}
