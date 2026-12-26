package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

enum class ReactionsMode { All, Some, None }

// emoji conta solo con Some. custom sono le emoji personalizzate scelte da un'altra app: qui non si vedono ma si conservano.
data class ChatReactions(val mode: ReactionsMode = ReactionsMode.All, val emoji: List<String> = emptyList(), val custom: Int = 0)

internal fun TdApi.ChatAvailableReactions?.toReactions(): ChatReactions = when (this) {
    is TdApi.ChatAvailableReactionsSome -> {
        val emoji = reactions.mapNotNull { (it as? TdApi.ReactionTypeEmoji)?.emoji }
        ChatReactions(if (reactions.isEmpty()) ReactionsMode.None else ReactionsMode.Some, emoji, reactions.size - emoji.size)
    }
    else -> ChatReactions()
}

internal fun ChatReactions.toTdApi(old: TdApi.ChatAvailableReactions?): TdApi.ChatAvailableReactions {
    // Quante reazioni diverse può avere un messaggio: resta la scelta di prima, da 1 a 11 (11 è il valore di Telegram).
    val most = when (old) {
        is TdApi.ChatAvailableReactionsAll -> old.maxReactionCount
        is TdApi.ChatAvailableReactionsSome -> old.maxReactionCount
        else -> 0
    }.takeIf { it in 1..11 } ?: 11
    val customs = (old as? TdApi.ChatAvailableReactionsSome)?.reactions.orEmpty().filter { it !is TdApi.ReactionTypeEmoji }
    return when (mode) {
        ReactionsMode.All -> TdApi.ChatAvailableReactionsAll(most)
        ReactionsMode.Some -> TdApi.ChatAvailableReactionsSome((emoji.map { TdApi.ReactionTypeEmoji(it) } + customs).toTypedArray(), most)
        ReactionsMode.None -> TdApi.ChatAvailableReactionsSome(emptyArray(), most)
    }
}

internal suspend fun Client.saveReactions(chatId: Long, reactions: ChatReactions) {
    query(TdApi.SetChatAvailableReactions(chatId, reactions.toTdApi(query(TdApi.GetChat(chatId)).availableReactions)))
}

internal suspend fun Client.setProtected(chatId: Long, on: Boolean) {
    query(TdApi.ToggleChatHasProtectedContent(chatId, on))
}

// Queste tre cose un gruppo piccolo non le ha: prima diventa supergruppo, e moved riceve il numero nuovo.
internal suspend fun Client.setSlowMode(chatId: Long, seconds: Int, moved: (Long) -> Unit) {
    query(TdApi.SetChatSlowModeDelay(upgraded(chatId, moved), seconds))
}

internal suspend fun Client.setOldMessages(chatId: Long, visible: Boolean, moved: (Long) -> Unit) {
    query(TdApi.ToggleSupergroupIsAllHistoryAvailable(supergroupId(upgraded(chatId, moved)), visible))
}

internal suspend fun Client.setTopics(chatId: Long, on: Boolean, moved: (Long) -> Unit) {
    val id = supergroupId(upgraded(chatId, moved))
    val group = query(TdApi.GetSupergroup(id))
    query(TdApi.ToggleSupergroupIsForum(id, on, group.hasForumTabs, group.hasForumSidebar))
}

// Vale per chi entra dall'indirizzo pubblico: i link d'invito hanno la loro approvazione e non si toccano.
internal suspend fun Client.setApproves(chatId: Long, on: Boolean) {
    val id = supergroupId(chatId)
    query(TdApi.ToggleSupergroupJoinByRequest(id, on, query(TdApi.GetSupergroupFullInfo(id)).guardBotUserId, false))
}

private suspend fun Client.upgraded(chatId: Long, moved: (Long) -> Unit): Long {
    val now = asSupergroup(chatId)
    if (now != chatId) moved(now)
    return now
}

private suspend fun Client.supergroupId(chatId: Long): Long =
    (query(TdApi.GetChat(chatId)).type as? TdApi.ChatTypeSupergroup)?.supergroupId ?: throw TelegramException(400, "CHAT_INVALID")

// Un gruppo dove si possono scrivere i commenti ai post di un canale. basic: per usarlo deve diventare supergruppo.
data class CommentsGroup(val chatId: Long, val title: String, val photo: AvatarPhoto?, val people: Int, val public: Boolean, val basic: Boolean)

internal suspend fun Client.commentsGroups(current: Long): List<CommentsGroup> {
    val ids = query(TdApi.GetSuitableDiscussionChats()).chatIds.toList()
    return (listOf(current).filter { it != 0L } + ids).distinct().map { id ->
        val chat = query(TdApi.GetChat(id))
        when (val type = chat.type) {
            is TdApi.ChatTypeSupergroup -> {
                val group = query(TdApi.GetSupergroup(type.supergroupId))
                CommentsGroup(id, chat.title, chat.photo.toAvatar(), group.memberCount, !group.usernames?.activeUsernames.isNullOrEmpty(), false)
            }
            is TdApi.ChatTypeBasicGroup ->
                CommentsGroup(id, chat.title, chat.photo.toAvatar(), query(TdApi.GetBasicGroup(type.basicGroupId)).memberCount, false, true)
            else -> CommentsGroup(id, chat.title, chat.photo.toAvatar(), 0, false, false)
        }
    }
}

// groupId 0 toglie i commenti.
internal suspend fun Client.setCommentsGroup(channelId: Long, groupId: Long) {
    if (groupId == 0L) {
        query(TdApi.SetChatDiscussionGroup(channelId, 0))
        return
    }
    val now = asSupergroup(groupId)
    val id = supergroupId(now)
    // Telegram accetta solo gruppi in cui chi entra vede i messaggi di prima.
    if (!query(TdApi.GetSupergroupFullInfo(id)).isAllHistoryAvailable) query(TdApi.ToggleSupergroupIsAllHistoryAvailable(id, true))
    query(TdApi.SetChatDiscussionGroup(channelId, now))
}

// Un link d'invito oltre a quello principale. expires in secondi Unix, 0 = mai; limit 0 = senza limite.
data class InviteLink(
    val link: String,
    val name: String,
    val expires: Int,
    val limit: Int,
    val joined: Int,
    val waiting: Int,
    val approval: Boolean,
    // Un abbonamento a pagamento creato altrove: da qui si può solo annullare.
    val paid: Boolean,
)

internal fun TdApi.ChatInviteLink.toInviteLink() =
    InviteLink(inviteLink, name, expirationDate, memberLimit, memberCount, pendingJoinRequestCount, createsJoinRequest, subscriptionPricing != null)

// Solo i propri, ancora validi: quelli degli altri amministratori non si vedono.
internal suspend fun Client.inviteLinks(chatId: Long): List<InviteLink> =
    query(TdApi.GetChatInviteLinks(chatId, query(TdApi.GetMe()).id, false, 0, "", 100)).inviteLinks
        .filter { !it.isPrimary && !it.isRevoked }
        .map { it.toInviteLink() }

// link vuoto = nuovo. Con l'approvazione Telegram non accetta un limite di persone.
internal suspend fun Client.saveInviteLink(chatId: Long, link: String, name: String, expires: Int, limit: Int, approval: Boolean) {
    val most = if (approval) 0 else limit
    if (link.isEmpty()) query(TdApi.CreateChatInviteLink(chatId, name, expires, most, approval))
    else query(TdApi.EditChatInviteLink(chatId, link, name, expires, most, approval))
}

internal suspend fun Client.revokeInviteLink(chatId: Long, link: String) {
    query(TdApi.RevokeChatInviteLink(chatId, link))
}
