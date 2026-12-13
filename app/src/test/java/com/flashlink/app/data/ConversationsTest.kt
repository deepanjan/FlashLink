package com.flashlink.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationsTest {
    @Test
    fun aGroupHoldsSevenPeopleAtMost() {
        assertEquals(7, Conversations.MaxGroupMembers)
    }

    @Test
    fun aGroupHasItsOwnAddress() {
        val conversationId = Conversations.groupConversationId("abc")
        assertEquals("group:abc", conversationId)
        assertTrue(Conversations.isGroup(conversationId))
        assertEquals("abc", Conversations.rawGroupId(conversationId))
    }

    @Test
    fun aFriendIsNotAGroup() {
        assertFalse(Conversations.isGroup("a-friend-device-id"))
        assertEquals(
            "a-friend-device-id",
            Conversations.rawGroupId("a-friend-device-id"),
        )
    }
}
