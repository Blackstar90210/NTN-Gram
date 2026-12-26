package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

// Dove l'app tiene l'ultima lista degli argomenti di ogni gruppo: TDLib la chiede sempre al server,
// quindi senza rete e dopo un riavvio non ci sarebbe nulla da mostrare.
interface TopicStorage {
    fun load(chatId: Long): ByteArray?

    fun save(chatId: Long, data: ByteArray)
}

// Un argomento riletto dal telefono. Il testo dell'ultimo messaggio non si salva: si tiene solo il suo
// numero, e il messaggio si richiede a TDLib, che lo ha nel suo database.
internal class SavedTopic(val topic: TdApi.ForumTopic, val lastMessageId: Long)

internal object SavedTopics {
    private const val VERSION = 1
    private const val MUTED_FOREVER = 366 * 24 * 3600

    fun encode(topics: List<TdApi.ForumTopic>, now: Long): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(VERSION)
            out.writeInt(topics.size)
            topics.forEach { out.writeTopic(it, now) }
        }
        return bytes.toByteArray()
    }

    // Vuoto se i dati sono rovinati o di un'altra versione: la lista arriverà da Telegram.
    fun decode(chatId: Long, data: ByteArray, now: Long): List<SavedTopic> = runCatching {
        DataInputStream(ByteArrayInputStream(data)).use { input ->
            if (input.readInt() != VERSION) return emptyList()
            List(input.readInt()) { input.readTopic(chatId, now) }
        }
    }.getOrDefault(emptyList())

    private fun DataOutputStream.writeTopic(topic: TdApi.ForumTopic, now: Long) {
        val info = topic.info
        writeInt(info.forumTopicId)
        writeUTF(info.name)
        writeInt(info.icon?.color ?: 0)
        writeLong(info.icon?.customEmojiId ?: 0L)
        writeInt(info.creationDate)
        writeBoolean(info.isGeneral)
        writeBoolean(info.isOutgoing)
        writeBoolean(info.isClosed)
        writeBoolean(info.isHidden)
        writeBoolean(info.isNameImplicit)
        writeLong(topic.order)
        writeBoolean(topic.isPinned)
        // Il numero di TDLib può essere vecchio: la regola è la stessa della lista.
        writeInt(if (readUpToLast(topic.lastMessage, topic.lastReadInboxMessageId)) 0 else topic.unreadCount)
        writeInt(topic.unreadMentionCount)
        writeLong(topic.lastReadInboxMessageId)
        writeLong(topic.lastReadOutboxMessageId)
        writeBoolean(topic.notificationSettings.useDefaultMuteFor)
        // TDLib dà i secondi che mancano: si salva quando finisce.
        val muteFor = topic.notificationSettings.muteFor
        writeLong(if (muteFor <= 0) 0L else if (muteFor >= MUTED_FOREVER) Long.MAX_VALUE else now + muteFor)
        writeLong(topic.lastMessage?.id ?: 0L)
    }

    private fun DataInputStream.readTopic(chatId: Long, now: Long): SavedTopic {
        val info = TdApi.ForumTopicInfo().apply {
            this.chatId = chatId
            forumTopicId = readInt()
            name = readUTF()
            icon = TdApi.ForumTopicIcon(readInt(), readLong())
            creationDate = readInt()
            isGeneral = readBoolean()
            isOutgoing = readBoolean()
            isClosed = readBoolean()
            isHidden = readBoolean()
            isNameImplicit = readBoolean()
        }
        val topic = TdApi.ForumTopic().apply {
            this.info = info
            order = readLong()
            isPinned = readBoolean()
            unreadCount = readInt()
            unreadMentionCount = readInt()
            lastReadInboxMessageId = readLong()
            lastReadOutboxMessageId = readLong()
            notificationSettings = TdApi.ChatNotificationSettings().apply {
                useDefaultMuteFor = readBoolean()
                val until = readLong()
                muteFor = if (until == Long.MAX_VALUE) Int.MAX_VALUE else (until - now).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            }
        }
        return SavedTopic(topic, readLong())
    }
}
