package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi

// Gli avvisi di servizio ("Canale creato", "Anna è uscita dal gruppo"): qui solo i fatti,
// le parole le mette l'app (TdLabels.notice).
enum class NoticeKind {
    ChatCreated, TitleChanged, PhotoChanged, PhotoRemoved, Joined, Added, Left, Removed, Pinned,
    TimerOn, TimerOff, VideoChatStarted, VideoChatEnded, VideoChatScheduled,
    TopicCreated, TopicEdited, TopicClosed, TopicReopened, JoinedTelegram, Upgraded,
}

data class Notice(
    val kind: NoticeKind,
    // Chi l'ha fatto; vuoto se non si sa.
    val who: String = "",
    val byMe: Boolean = false,
    // Le persone aggiunte o rimosse.
    val targets: String = "",
    val toMe: Boolean = false,
    // Il nome nuovo della chat o dell'argomento.
    val detail: String = "",
    val seconds: Int = 0,
    val channel: Boolean = false,
    val group: Boolean = false,
)

// null se il messaggio non è un avviso di servizio.
internal fun TdApi.Message.notice(
    channel: Boolean,
    group: Boolean,
    myUserId: Long,
    name: (TdApi.MessageSender) -> String?,
): Notice? {
    val sender = senderId
    val senderUser = (sender as? TdApi.MessageSenderUser)?.userId ?: 0L
    val base = Notice(
        NoticeKind.ChatCreated,
        who = name(sender).orEmpty(),
        byMe = senderUser != 0L && senderUser == myUserId,
        channel = channel,
        group = group,
    )
    fun names(ids: LongArray) = ids.map { name(TdApi.MessageSenderUser(it)).orEmpty() }.filter { it.isNotBlank() }.joinToString(", ")

    return when (val c = content) {
        is TdApi.MessageBasicGroupChatCreate, is TdApi.MessageSupergroupChatCreate -> base
        is TdApi.MessageChatChangeTitle -> base.copy(kind = NoticeKind.TitleChanged, detail = c.title)
        is TdApi.MessageChatChangePhoto -> base.copy(kind = NoticeKind.PhotoChanged)
        is TdApi.MessageChatDeletePhoto -> base.copy(kind = NoticeKind.PhotoRemoved)
        // Chi entra da sé risulta "aggiunto" da sé stesso.
        is TdApi.MessageChatAddMembers ->
            if (c.memberUserIds.size == 1 && c.memberUserIds[0] == senderUser) {
                base.copy(kind = NoticeKind.Joined)
            } else {
                base.copy(kind = NoticeKind.Added, targets = names(c.memberUserIds), toMe = myUserId in c.memberUserIds)
            }
        is TdApi.MessageChatJoinByLink, is TdApi.MessageChatJoinByRequest -> base.copy(kind = NoticeKind.Joined)
        is TdApi.MessageChatDeleteMember ->
            if (c.userId == senderUser) {
                base.copy(kind = NoticeKind.Left)
            } else {
                base.copy(kind = NoticeKind.Removed, targets = names(longArrayOf(c.userId)), toMe = c.userId == myUserId)
            }
        is TdApi.MessagePinMessage -> base.copy(kind = NoticeKind.Pinned)
        is TdApi.MessageChatSetMessageAutoDeleteTime ->
            if (c.messageAutoDeleteTime > 0) {
                base.copy(kind = NoticeKind.TimerOn, seconds = c.messageAutoDeleteTime)
            } else {
                base.copy(kind = NoticeKind.TimerOff)
            }
        is TdApi.MessageVideoChatStarted -> base.copy(kind = NoticeKind.VideoChatStarted)
        is TdApi.MessageVideoChatEnded -> base.copy(kind = NoticeKind.VideoChatEnded)
        is TdApi.MessageVideoChatScheduled -> base.copy(kind = NoticeKind.VideoChatScheduled)
        is TdApi.MessageForumTopicCreated -> base.copy(kind = NoticeKind.TopicCreated, detail = c.name)
        is TdApi.MessageForumTopicEdited -> base.copy(kind = NoticeKind.TopicEdited)
        is TdApi.MessageForumTopicIsHiddenToggled -> base.copy(kind = NoticeKind.TopicEdited)
        is TdApi.MessageForumTopicIsClosedToggled ->
            base.copy(kind = if (c.isClosed) NoticeKind.TopicClosed else NoticeKind.TopicReopened)
        is TdApi.MessageContactRegistered -> base.copy(kind = NoticeKind.JoinedTelegram)
        is TdApi.MessageChatUpgradeTo, is TdApi.MessageChatUpgradeFrom -> base.copy(kind = NoticeKind.Upgraded)
        else -> null
    }
}
