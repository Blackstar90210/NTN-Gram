package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

data class FoundMessage(
    val chatId: Long,
    val messageId: Long,
    val chatTitle: String,
    val outgoing: Boolean,
    // Nome di chi ha scritto, solo nei gruppi.
    val senderName: String?,
    val kind: ContentKind,
    val text: String,
    val date: Int,
    val photo: AvatarPhoto? = null,
    // Nei gruppi con argomenti, l'argomento del messaggio (0 altrimenti): il risultato lo apre direttamente.
    val topicId: Int = 0,
)

// next: da dove continuare per avere altri risultati; null quando sono finiti.
data class SearchResults(val chats: List<ChatSummary>, val messages: List<FoundMessage>, val next: String? = null)

data class MessagePage(val messages: List<FoundMessage>, val next: String?)

// Cerca tra le chat (prima quelle già sul telefono, poi sui server di Telegram)
// e nei messaggi di tutte le chat.
internal suspend fun searchAll(client: Client, store: ChatStore, query: String): SearchResults {
    val local = client.query(TdApi.SearchChats(query, null, 20)).chatIds.toList()
    val remote = runCatching { client.query(TdApi.SearchChatsOnServer(query, null, 20)).chatIds.toList() }
        .getOrDefault(emptyList())
    val chats = (local + remote).distinct().take(20).mapNotNull(store::summary)

    val page = searchMessagesPage(client, store, query, "")
    return SearchResults(chats, page.messages, page.next)
}

// Una pagina di risultati nei messaggi di tutte le chat; offset "" per la prima.
internal suspend fun searchMessagesPage(client: Client, store: ChatStore, query: String, offset: String): MessagePage {
    val found = client.query(
        TdApi.SearchMessages(TdApi.ChatListMain(), query, offset, 30, null, null, 0, 0),
    )
    return MessagePage(found.messages.map { store.toFound(it) }, found.nextOffset.takeIf { it.isNotEmpty() })
}

// Una pagina di risultati dentro una sola chat; from "0" per la prima, poi il valore di next.
internal suspend fun searchInChat(client: Client, store: ChatStore, chatId: Long, query: String, from: Long): MessagePage {
    val found = client.query(TdApi.SearchChatMessages(chatId, null, query, null, from, 0, 30, null))
    return MessagePage(found.messages.map { store.toFound(it) }, found.nextFromMessageId.takeIf { it != 0L }?.toString())
}

private fun ChatStore.toFound(message: TdApi.Message): FoundMessage {
    val chat = summary(message.chatId)
    val (kind, text) = message.content.describe()
    return FoundMessage(
        chatId = message.chatId,
        messageId = message.id,
        chatTitle = chat?.title.orEmpty(),
        outgoing = message.isOutgoing,
        senderName = if (chat?.kind == ChatKind.Group && !message.isOutgoing) senderName(message.senderId) else null,
        kind = kind,
        text = text.replace('\n', ' '),
        date = message.date,
        photo = chat?.photo,
        topicId = (message.topicId as? TdApi.MessageTopicForum)?.forumTopicId ?: 0,
    )
}
