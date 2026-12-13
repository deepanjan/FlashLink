package com.flashlink.app.data

import kotlinx.serialization.Serializable

/** One person in a group chat. */
@Serializable
data class GroupMember(
    val id: String,
    val displayName: String,
)

/**
 * A group of up to [Conversations.MaxGroupMembers] people.
 *
 * The group has no shared key of its own. Every message is encrypted once per
 * member with the secret that this phone already shares with that member, so a
 * group never weakens the end-to-end encryption of a one-to-one chat.
 */
@Serializable
data class GroupProfile(
    val id: String,
    val name: String,
    val members: List<GroupMember>,
    val createdBy: String,
    val createdAt: Long,
)

/** A group invitation that still has to be delivered to one member. */
data class GroupInviteRequest(
    val group: GroupProfile,
    val targetPeerId: String,
)

/**
 * Identifies a conversation.
 *
 * A one-to-one chat is addressed by the device id of the friend. A group chat
 * is addressed by its own id behind a prefix, so a group can never be confused
 * with a device.
 */
object Conversations {
    const val GroupPrefix = "group:"

    /** The largest number of people a single group may hold. */
    const val MaxGroupMembers = 7

    fun groupConversationId(groupId: String): String = GroupPrefix + groupId

    fun isGroup(conversationId: String): Boolean = conversationId.startsWith(GroupPrefix)

    fun rawGroupId(conversationId: String): String =
        if (isGroup(conversationId)) conversationId.removePrefix(GroupPrefix) else conversationId
}
