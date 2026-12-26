package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

// Il vocale che viene dopo un altro nella stessa chat.
class NextVoice(val messageId: Long, val fileId: Int, val sender: String?, val outgoing: Boolean)

// Un vocale che Telegram cancella dopo l'ascolto.
internal fun TdApi.Message.listenOnce(): Boolean = content is TdApi.MessageVoiceNote && selfDestructType != null

// Il primo vocale più recente di messageId, nella chat o nell'argomento (0 se non c'è).
// Quelli che si cancellano dopo l'ascolto si saltano: si aprono solo se lo si chiede.
internal suspend fun Client.voiceAfter(store: ChatStore, files: FileStore, chatId: Long, topicId: Int, messageId: Long): NextVoice? {
    val topic = if (topicId != 0) TdApi.MessageTopicForum(topicId) else null
    val found = query(TdApi.SearchChatMessages(chatId, topic, "", null, messageId, -NEARBY, NEARBY + 1, TdApi.SearchMessagesFilterVoiceNote()))
    val message = found.messages
        .filter { it.id > messageId && it.content is TdApi.MessageVoiceNote && it.selfDestructType == null }
        .minByOrNull { it.id } ?: return null
    val voice = (message.content as TdApi.MessageVoiceNote).voiceNote.voice
    files.put(voice)
    val inGroup = store.summary(chatId)?.kind == ChatKind.Group
    return NextVoice(message.id, voice.id, if (inGroup && !message.isOutgoing) store.senderName(message.senderId) else null, message.isOutgoing)
}

private const val NEARBY = 10
