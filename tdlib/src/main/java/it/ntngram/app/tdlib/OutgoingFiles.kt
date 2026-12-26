package it.ntngram.app.tdlib

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.drinkless.tdlib.TdApi

// Un messaggio con un file che sta ancora partendo.
data class OutgoingFile(val chatId: Long, val messageId: Long, val fileId: Int, val sent: Long, val size: Long)

// I messaggi con un file in partenza, dal momento dell'invio a quando Telegram li accetta o li rifiuta.
internal class OutgoingFiles {
    private val list = LinkedHashMap<Pair<Long, Long>, OutgoingFile>()
    private val _state = MutableStateFlow<List<OutgoingFile>>(emptyList())
    val state: StateFlow<List<OutgoingFile>> = _state.asStateFlow()

    @Synchronized
    fun handle(update: TdApi.Object) {
        when (update) {
            is TdApi.UpdateNewMessage -> {
                val message = update.message
                if (!message.isOutgoing || message.sendingState !is TdApi.MessageSendingStatePending) return
                val content = message.content
                val media = content.media() ?: content.videoNote() ?: content.secretMedia(message.selfDestructType, 0)?.media ?: return
                list[message.chatId to message.id] = OutgoingFile(message.chatId, message.id, media.fileId, 0, media.size)
            }
            is TdApi.UpdateMessageSendSucceeded -> list.remove(update.message.chatId to update.oldMessageId) ?: return
            is TdApi.UpdateMessageSendFailed -> list.remove(update.message.chatId to update.oldMessageId) ?: return
            is TdApi.UpdateDeleteMessages -> {
                if (list.isEmpty()) return
                update.messageIds.forEach { list.remove(update.chatId to it) }
            }
            is TdApi.UpdateFile -> {
                val file = update.file
                val found = list.entries.filter { it.value.fileId == file.id }
                if (found.isEmpty()) return
                val size = if (file.size > 0) file.size else file.expectedSize
                found.forEach { it.setValue(it.value.copy(sent = file.remote.uploadedSize, size = size)) }
            }
            else -> return
        }
        _state.value = list.values.toList()
    }

    @Synchronized
    fun clear() {
        list.clear()
        _state.value = emptyList()
    }
}
