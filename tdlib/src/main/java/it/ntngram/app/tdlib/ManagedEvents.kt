package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

enum class EventFilter { All, Messages, People, Settings }

enum class EventKind {
    MessageEdited, MessageDeleted, MessagePinned, MessageUnpinned, PollStopped,
    Joined, JoinedByLink, JoinedByRequest, Invited, Left, Promoted, RightsChanged, Demoted, Removed, Unblocked, Restricted,
    Title, Description, Photo, Address, Reactions, Permissions, SlowMode, AutoDelete, Protection, OldMessages, Signatures, Comments, Topics, Links, VideoChat, Other,
}

// Una delle azioni delle ultime 48 ore. who l'ha fatta; whom è l'altra persona, o il nome nuovo del gruppo.
data class ManagedEvent(
    val id: Long,
    val date: Int,
    val who: String,
    val photo: AvatarPhoto?,
    val kind: EventKind,
    val whom: String? = null,
    val content: Pair<ContentKind, String>? = null,
)

internal fun EventFilter.toTdApi(): TdApi.ChatEventLogFilters? = when (this) {
    EventFilter.All -> null
    EventFilter.Messages -> TdApi.ChatEventLogFilters().apply {
        messageEdits = true
        messageDeletions = true
        messagePins = true
    }
    EventFilter.People -> TdApi.ChatEventLogFilters().apply {
        memberJoins = true
        memberLeaves = true
        memberInvites = true
        memberPromotions = true
        memberRestrictions = true
        memberTagChanges = true
        subscriptionExtensions = true
    }
    EventFilter.Settings -> TdApi.ChatEventLogFilters().apply {
        infoChanges = true
        settingChanges = true
        inviteLinkChanges = true
        videoChatChanges = true
        forumChanges = true
    }
}

// from è l'ultima azione già letta, 0 per cominciare; un elenco vuoto vuol dire che non ce ne sono altre.
internal suspend fun Client.managedEvents(chatId: Long, filter: EventFilter, from: Long): List<ManagedEvent> {
    // Le stesse persone tornano spesso: ognuna si chiede una volta.
    val names = mutableMapOf<TdApi.MessageSender, Pair<String, AvatarPhoto?>>()
    suspend fun name(sender: TdApi.MessageSender): Pair<String, AvatarPhoto?> = names[sender] ?: try {
        when (sender) {
            is TdApi.MessageSenderUser -> query(TdApi.GetUser(sender.userId)).let { it.fullName() to it.profilePhoto.toAvatar() }
            is TdApi.MessageSenderChat -> query(TdApi.GetChat(sender.chatId)).let { it.title to it.photo.toAvatar() }
            else -> "" to null
        }
    } catch (e: TelegramException) {
        "" to null
    }.also { names[sender] = it }

    return query(TdApi.GetChatEventLog(chatId, "", from, 50, filter.toTdApi(), null)).events.map { event ->
        val (who, photo) = name(event.memberId)
        val action = event.action
        val other = action.whom()?.takeIf { !it.same(event.memberId) }?.let { name(it).first }
        ManagedEvent(event.id, event.date, who, photo, action.kind(), other?.ifBlank { null } ?: (action as? TdApi.ChatEventTitleChanged)?.newTitle, action.message()?.content?.describe())
    }
}

private fun TdApi.MessageSender.same(other: TdApi.MessageSender) = when (this) {
    is TdApi.MessageSenderUser -> other is TdApi.MessageSenderUser && other.userId == userId
    is TdApi.MessageSenderChat -> other is TdApi.MessageSenderChat && other.chatId == chatId
    else -> false
}

private fun TdApi.ChatEventAction.message(): TdApi.Message? = when (this) {
    is TdApi.ChatEventMessageEdited -> newMessage
    is TdApi.ChatEventMessageDeleted -> message
    is TdApi.ChatEventMessagePinned -> message
    is TdApi.ChatEventMessageUnpinned -> message
    is TdApi.ChatEventPollStopped -> message
    else -> null
}

// Chi ha subito l'azione: per un messaggio eliminato, chi l'aveva scritto.
private fun TdApi.ChatEventAction.whom(): TdApi.MessageSender? = when (this) {
    is TdApi.ChatEventMessageDeleted -> message.senderId
    is TdApi.ChatEventMemberInvited -> TdApi.MessageSenderUser(userId)
    is TdApi.ChatEventMemberPromoted -> TdApi.MessageSenderUser(userId)
    is TdApi.ChatEventMemberRestricted -> memberId
    is TdApi.ChatEventMemberJoinedByRequest -> TdApi.MessageSenderUser(approverUserId)
    else -> null
}

private fun TdApi.ChatMemberStatus.isAdmin() = this is TdApi.ChatMemberStatusAdministrator || this is TdApi.ChatMemberStatusCreator

internal fun TdApi.ChatEventAction.kind(): EventKind = when (this) {
    is TdApi.ChatEventMessageEdited -> EventKind.MessageEdited
    is TdApi.ChatEventMessageDeleted -> EventKind.MessageDeleted
    is TdApi.ChatEventMessagePinned -> EventKind.MessagePinned
    is TdApi.ChatEventMessageUnpinned -> EventKind.MessageUnpinned
    is TdApi.ChatEventPollStopped -> EventKind.PollStopped
    is TdApi.ChatEventMemberJoined -> EventKind.Joined
    is TdApi.ChatEventMemberJoinedByInviteLink -> EventKind.JoinedByLink
    is TdApi.ChatEventMemberJoinedByRequest -> EventKind.JoinedByRequest
    is TdApi.ChatEventMemberInvited -> EventKind.Invited
    is TdApi.ChatEventMemberLeft -> EventKind.Left
    is TdApi.ChatEventMemberPromoted -> when {
        !newStatus.isAdmin() -> EventKind.Demoted
        oldStatus.isAdmin() -> EventKind.RightsChanged
        else -> EventKind.Promoted
    }
    is TdApi.ChatEventMemberRestricted -> when {
        newStatus is TdApi.ChatMemberStatusBanned -> EventKind.Removed
        oldStatus is TdApi.ChatMemberStatusBanned -> EventKind.Unblocked
        else -> EventKind.Restricted
    }
    is TdApi.ChatEventTitleChanged -> EventKind.Title
    is TdApi.ChatEventDescriptionChanged -> EventKind.Description
    is TdApi.ChatEventPhotoChanged -> EventKind.Photo
    is TdApi.ChatEventUsernameChanged, is TdApi.ChatEventActiveUsernamesChanged -> EventKind.Address
    is TdApi.ChatEventAvailableReactionsChanged -> EventKind.Reactions
    is TdApi.ChatEventPermissionsChanged -> EventKind.Permissions
    is TdApi.ChatEventSlowModeDelayChanged -> EventKind.SlowMode
    is TdApi.ChatEventMessageAutoDeleteTimeChanged -> EventKind.AutoDelete
    is TdApi.ChatEventHasProtectedContentToggled -> EventKind.Protection
    is TdApi.ChatEventIsAllHistoryAvailableToggled -> EventKind.OldMessages
    is TdApi.ChatEventSignMessagesToggled, is TdApi.ChatEventShowMessageSenderToggled -> EventKind.Signatures
    is TdApi.ChatEventLinkedChatChanged -> EventKind.Comments
    is TdApi.ChatEventIsForumToggled, is TdApi.ChatEventForumTopicCreated, is TdApi.ChatEventForumTopicEdited, is TdApi.ChatEventForumTopicToggleIsClosed,
    is TdApi.ChatEventForumTopicToggleIsHidden, is TdApi.ChatEventForumTopicDeleted, is TdApi.ChatEventForumTopicPinned -> EventKind.Topics
    is TdApi.ChatEventInviteLinkEdited, is TdApi.ChatEventInviteLinkRevoked, is TdApi.ChatEventInviteLinkDeleted -> EventKind.Links
    is TdApi.ChatEventVideoChatCreated, is TdApi.ChatEventVideoChatEnded, is TdApi.ChatEventVideoChatMuteNewParticipantsToggled,
    is TdApi.ChatEventVideoChatParticipantIsMutedToggled, is TdApi.ChatEventVideoChatParticipantVolumeLevelChanged -> EventKind.VideoChat
    else -> EventKind.Other
}
