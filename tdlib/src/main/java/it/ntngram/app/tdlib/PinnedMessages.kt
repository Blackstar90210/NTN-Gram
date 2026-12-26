package it.ntngram.app.tdlib

import java.util.TreeMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

data class PinnedMessage(
    val id: Long,
    val senderName: String,
    val senderPhoto: AvatarPhoto?,
    val kind: ContentKind,
    val text: String,
    val date: Int,
    val topicId: Int = 0,
)

// Un messaggio fissato o tolto da poco: a Telegram arriva solo quando l'avviso "Annulla" sparisce.
data class PinChange(val message: PinnedMessage, val pin: Boolean, val notify: Boolean = false, val onlyForSelf: Boolean = false)

data class PinnedState(
    // Dal più recente, già con la modifica in attesa.
    val items: List<PinnedMessage> = emptyList(),
    val loaded: Boolean = false,
    // Si può togliere un messaggio dai fissati, o fissarne un altro.
    val canPin: Boolean = false,
    val waiting: PinChange? = null,
    val error: String? = null,
)

internal fun List<PinnedMessage>.with(change: PinChange?): List<PinnedMessage> = when {
    change == null -> this
    change.pin -> (filter { it.id != change.message.id } + change.message).sortedByDescending { it.id }
    else -> filter { it.id != change.message.id }
}

// I messaggi fissati di una chat, o di un suo argomento. Finito di usarla va chiusa: la modifica in attesa parte.
class PinnedMessages internal constructor(
    private val chatId: Long,
    private val topicId: Int?,
    private val client: () -> Client,
    private val store: ChatStore,
) {
    private val items = TreeMap<Long, PinnedMessage>()
    // Tolti mentre l'elenco stava ancora arrivando: non devono ricomparire.
    private val dropped = HashSet<Long>()
    private var waiting: PinChange? = null
    private var loaded = false
    private var error: String? = null
    private var closed = false
    // Cambia a ogni ricarica: le risposte di quella precedente si scartano.
    private var generation = 0

    // I permessi nuovi ChatStore li ha solo un attimo dopo: anche per questo si aspetta.
    private val publisher = Coalescer(50) { synchronized(this) { publish() } }

    private val _state = MutableStateFlow(PinnedState())
    val state: StateFlow<PinnedState> = _state.asStateFlow()

    init {
        load(0, 0)
    }

    private fun load(from: Long, current: Int) {
        val topic = topicId?.let { TdApi.MessageTopicForum(it) }
        client().send(TdApi.SearchChatMessages(chatId, topic, "", null, from, 0, PAGE, TdApi.SearchMessagesFilterPinned())) { result ->
            synchronized(this) {
                if (current != generation) return@synchronized
                if (result is TdApi.FoundChatMessages) {
                    result.messages.forEach { if (it.id !in dropped) items[it.id] = it.toPinned() }
                    if (result.nextFromMessageId != 0L && result.messages.isNotEmpty() && items.size < MOST) load(result.nextFromMessageId, current)
                } else if (result is TdApi.Error) {
                    Diag.log("Messaggi fissati di $chatId: errore ${result.code} ${result.message}")
                }
                loaded = true
                publish()
            }
        }
    }

    private fun reload() {
        generation++
        items.clear()
        dropped.clear()
        load(0, generation)
    }

    @Synchronized
    fun pin(messageId: Long, notify: Boolean, onlyForSelf: Boolean) {
        commit()
        error = null
        client().send(TdApi.GetMessage(chatId, messageId)) { result ->
            synchronized(this) {
                if (result is TdApi.Message) waiting = PinChange(result.toPinned(), true, notify, onlyForSelf)
                else if (result is TdApi.Error) error = result.message
                // Nel frattempo si è usciti dalla chat: l'avviso non si vedrebbe.
                if (closed) commit()
                publish()
            }
        }
    }

    @Synchronized
    fun unpin(messageId: Long) {
        commit()
        error = null
        val message = items[messageId] ?: return
        waiting = PinChange(message, pin = false)
        publish()
    }

    @Synchronized
    fun undo() {
        waiting = null
        publish()
    }

    // Passato il tempo per ripensarci la modifica va a Telegram.
    @Synchronized
    fun commit() {
        val change = waiting ?: return
        waiting = null
        val id = change.message.id
        if (change.pin) {
            items[id] = change.message
            dropped.remove(id)
            client().send(TdApi.PinChatMessage(chatId, id, !change.notify, change.onlyForSelf), ::check)
        } else {
            items.remove(id)
            dropped.add(id)
            client().send(TdApi.UnpinChatMessage(chatId, id), ::check)
        }
        publish()
    }

    @Synchronized
    fun unpinAll() {
        waiting = null
        error = null
        // Le pagine dell'elenco ancora in arrivo non contano più.
        generation++
        dropped.addAll(items.keys)
        items.clear()
        loaded = true
        client().send(if (topicId != null) TdApi.UnpinAllForumTopicMessages(chatId, topicId) else TdApi.UnpinAllChatMessages(chatId), ::check)
        publish()
    }

    @Synchronized
    fun close() {
        closed = true
        commit()
    }

    // Se Telegram rifiuta, l'elenco torna quello vero.
    private fun check(result: TdApi.Object) {
        if (result !is TdApi.Error) return
        synchronized(this) {
            error = result.message
            reload()
            publish()
        }
    }

    @Synchronized
    internal fun handle(update: TdApi.Object) {
        when (update) {
            is TdApi.UpdateMessageIsPinned -> {
                if (update.chatId != chatId) return
                if (update.isPinned) {
                    dropped.remove(update.messageId)
                    client().send(TdApi.GetMessage(chatId, update.messageId)) { result ->
                        synchronized(this) {
                            if (result is TdApi.Message && result.isPinned && belongs(result)) {
                                items[result.id] = result.toPinned()
                                publisher.request()
                            }
                        }
                    }
                    return
                }
                items.remove(update.messageId)
                dropped.add(update.messageId)
            }
            is TdApi.UpdateDeleteMessages -> {
                if (update.chatId != chatId || !update.isPermanent) return
                update.messageIds.forEach { items.remove(it) }
                dropped.addAll(update.messageIds.asList())
                if (waiting?.message?.id?.let { it in update.messageIds } == true) waiting = null
            }
            is TdApi.UpdateMessageContent -> {
                if (update.chatId != chatId) return
                val old = items[update.messageId] ?: return
                val (kind, text) = update.newContent.describe()
                items[old.id] = old.copy(kind = kind, text = text)
            }
            is TdApi.UpdateChatPermissions -> if (update.chatId != chatId) return
            is TdApi.UpdateSupergroup, is TdApi.UpdateBasicGroup -> Unit
            else -> return
        }
        publisher.request()
    }

    private fun belongs(message: TdApi.Message) =
        topicId == null || (message.topicId as? TdApi.MessageTopicForum)?.forumTopicId == topicId

    private fun publish() {
        _state.value = PinnedState(items.descendingMap().values.toList().with(waiting), loaded, store.canPin(chatId), waiting, error)
    }

    private fun TdApi.Message.toPinned(): PinnedMessage {
        val (kind, text) = content.describe()
        val name = when (val sender = senderId) {
            is TdApi.MessageSenderUser -> if (isOutgoing) TdLabels.you else store.userName(sender.userId)
            is TdApi.MessageSenderChat -> store.chat(sender.chatId)?.title
            else -> null
        }
        return PinnedMessage(
            id, name.orEmpty(), store.senderPhoto(senderId), kind, text.replace('\n', ' '), date,
            (topicId as? TdApi.MessageTopicForum)?.forumTopicId ?: 0,
        )
    }

    private companion object {
        const val PAGE = 100
        const val MOST = 500
    }
}

internal fun canPin(channel: Boolean, status: TdApi.ChatMemberStatus?, everyone: TdApi.ChatPermissions?): Boolean = when (status) {
    is TdApi.ChatMemberStatusCreator -> true
    is TdApi.ChatMemberStatusAdministrator ->
        if (channel) status.rights.canEditMessages else status.rights.canPinMessages || everyone?.canPinMessages == true
    is TdApi.ChatMemberStatusMember -> !channel && everyone?.canPinMessages == true
    is TdApi.ChatMemberStatusRestricted -> !channel && status.isMember && status.permissions.canPinMessages && everyone?.canPinMessages == true
    else -> false
}
