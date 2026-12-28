package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

// Le azioni sulle chat della lista: swipe e menu tenendo premuto.
enum class ChatAction {
    MarkRead,
    MarkUnread,
    Pin,
    Unpin,
    Archive,
    Unarchive,
    ClearHistory,
    // Chat private: elimina solo per sé. Gruppi e canali: esci e togli dalla lista.
    Delete,
    // Solo chat private: elimina anche per l'altra persona.
    DeleteForAll,
}

// readUpTo: con MarkRead, l'ultimo messaggio da segnare letto; se manca, l'ultimo della chat.
internal fun runChatAction(client: Client, store: ChatStore, chatId: Long, action: ChatAction, readUpTo: Long? = null) {
    val chat = store.chat(chatId) ?: return
    val list: TdApi.ChatList = if (store.isArchived(chatId)) TdApi.ChatListArchive() else TdApi.ChatListMain()
    when (action) {
        ChatAction.MarkRead -> {
            val last = chat.lastMessage?.id
            (readUpTo ?: last)?.let { client.send(TdApi.ViewMessages(chatId, longArrayOf(it), null, true)) {} }
            // Arrivato qualcosa di nuovo nel frattempo: una menzione appena ricevuta deve restare da leggere.
            if (readUpTo == null || readUpTo == last) client.send(TdApi.ReadAllChatMentions(chatId)) {}
            if (chat.isMarkedAsUnread) client.send(TdApi.ToggleChatIsMarkedAsUnread(chatId, false)) {}
        }
        ChatAction.MarkUnread -> client.send(TdApi.ToggleChatIsMarkedAsUnread(chatId, true)) {}
        ChatAction.Pin -> client.send(TdApi.ToggleChatIsPinned(list, chatId, true)) {}
        ChatAction.Unpin -> client.send(TdApi.ToggleChatIsPinned(list, chatId, false)) {}
        ChatAction.Archive -> client.send(TdApi.AddChatToList(chatId, TdApi.ChatListArchive())) {}
        ChatAction.Unarchive -> client.send(TdApi.AddChatToList(chatId, TdApi.ChatListMain())) {}
        ChatAction.ClearHistory -> client.send(TdApi.DeleteChatHistory(chatId, false, false)) {}
        ChatAction.Delete -> if (store.isSecret(chatId)) {
            val secret = store.secretChat(chatId)
            val remove = { client.send(TdApi.DeleteChatHistory(chatId, true, false)) {} }
            if (secret == null || secret.state is TdApi.SecretChatStateClosed) remove() else client.send(TdApi.CloseSecretChat(secret.id)) { remove() }
        } else when (store.kindOf(chat)) {
            ChatKind.Group, ChatKind.Channel -> client.send(TdApi.LeaveChat(chatId)) {
                client.send(TdApi.DeleteChatHistory(chatId, true, false)) {}
            }
            else -> client.send(TdApi.DeleteChatHistory(chatId, true, false)) {}
        }
        ChatAction.DeleteForAll -> client.send(TdApi.DeleteChatHistory(chatId, true, true)) {}
    }
}
