package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

// Una persona (o un canale) bloccata. isUser: false per i canali e i gruppi.
data class BlockedSender(val id: Long, val isUser: Boolean, val name: String)

private fun senderOf(id: Long, isUser: Boolean): TdApi.MessageSender =
    if (isUser) TdApi.MessageSenderUser(id) else TdApi.MessageSenderChat(id)

// Gli utenti bloccati, al massimo 200.
internal suspend fun Client.blockedSenders(): List<BlockedSender> {
    val senders = query(TdApi.GetBlockedMessageSenders(TdApi.BlockListMain(), 0, 200)).senders
    return senders.map { sender ->
        when (sender) {
            is TdApi.MessageSenderUser -> {
                val user = runCatching { query(TdApi.GetUser(sender.userId)) }.getOrNull()
                val name = listOfNotNull(user?.firstName, user?.lastName).joinToString(" ").trim()
                BlockedSender(sender.userId, true, name.ifEmpty { TdLabels.user })
            }
            is TdApi.MessageSenderChat -> {
                val chat = runCatching { query(TdApi.GetChat(sender.chatId)) }.getOrNull()
                BlockedSender(sender.chatId, false, chat?.title ?: "Chat")
            }
            else -> BlockedSender(0, true, "")
        }
    }.filter { it.id != 0L }
}

internal suspend fun Client.setSenderBlocked(id: Long, isUser: Boolean, blocked: Boolean) {
    query(TdApi.SetMessageSenderBlockList(senderOf(id, isUser), if (blocked) TdApi.BlockListMain() else null))
}

// Blocca o sblocca l'altra persona di una chat privata.
internal suspend fun Client.setChatBlocked(chatId: Long, blocked: Boolean) {
    val type = query(TdApi.GetChat(chatId)).type as? TdApi.ChatTypePrivate ?: return
    setSenderBlocked(type.userId, true, blocked)
}
