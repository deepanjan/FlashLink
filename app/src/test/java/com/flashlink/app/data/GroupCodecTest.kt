package com.flashlink.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupCodecTest {
    private val members = listOf(
        GroupMember("device-one", "Shade"),
        GroupMember("device-two", "Naruto"),
    )

    @Test
    fun aGroupMessageSurvivesTheRoundTrip() {
        val content = "Look at this!".toByteArray(Charsets.UTF_8)
        val encoded = GroupCodec.encode(
            groupId = "1f9a2b3c-4d5e-6f70-8192-a3b4c5d6e7f8",
            groupName = "Team 7",
            members = members,
            flag = GroupCodec.FlagMessage,
            content = content,
        )

        val decoded = GroupCodec.decode(encoded)

        requireNotNull(decoded)
        assertEquals("1f9a2b3c-4d5e-6f70-8192-a3b4c5d6e7f8", decoded.groupId)
        assertEquals("Team 7", decoded.groupName)
        assertEquals(members, decoded.members)
        assertEquals(GroupCodec.FlagMessage, decoded.flag)
        assertEquals("Look at this!", String(decoded.content, Charsets.UTF_8))
    }

    @Test
    fun anInvitationCarriesTheWholeMemberList() {
        val encoded = GroupCodec.encode(
            groupId = "00000000-0000-0000-0000-000000000001",
            groupName = "Konoha 7",
            members = members,
            flag = GroupCodec.FlagInvite,
            content = ByteArray(0),
        )

        val decoded = GroupCodec.decode(encoded)

        requireNotNull(decoded)
        assertEquals(GroupCodec.FlagInvite, decoded.flag)
        assertEquals(2, decoded.members.size)
        assertEquals("Naruto", decoded.members[1].displayName)
        assertEquals(0, decoded.content.size)
    }

    @Test
    fun aPhotoKeepsEveryByte() {
        val photo = ByteArray(4096) { index -> (index % 251).toByte() }
        val encoded = GroupCodec.encode(
            groupId = "00000000-0000-0000-0000-000000000002",
            groupName = "Pictures",
            members = members,
            flag = GroupCodec.FlagMessage,
            content = photo,
        )

        val decoded = GroupCodec.decode(encoded)

        requireNotNull(decoded)
        assertTrue(photo.contentEquals(decoded.content))
    }

    @Test
    fun anOrdinaryMessageIsNotMistakenForAGroupMessage() {
        val plain = "Hello there, this is just a normal message.".toByteArray(Charsets.UTF_8)
        assertNull(GroupCodec.decode(plain))
    }

    @Test
    fun aTextThatStartsWithTheMagicIsStillReadAsText() {
        // A magic prefix alone is not enough: the group id has to be a real
        // UUID as well, so ordinary text is never turned into a group.
        val text = "FLG1GRP1 is not a group".toByteArray(Charsets.UTF_8)
        assertNull(GroupCodec.decode(text))
    }

    @Test
    fun anEmptyPayloadIsNotAGroupMessage() {
        assertNull(GroupCodec.decode(ByteArray(0)))
    }
}
