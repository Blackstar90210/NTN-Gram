package it.ntngram.app.tdlib

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import kotlin.concurrent.thread

// Un argomento (topic) di un gruppo diviso in argomenti, come una riga della lista chat.
data class TopicSummary(
    val id: Int,
    val name: String,
    val isGeneral: Boolean,
    val pinned: Boolean,
    val closed: Boolean,
    val lastMessage: LastMessage?,
    val unreadCount: Int,
    val mentionCount: Int,
    val muted: Boolean,
)

data class TopicListState(
    val title: String = "",
    val topics: List<TopicSummary> = emptyList(),
    val loaded: Boolean = false,
    val error: String? = null,
    // Quanti sono in tutto secondo Telegram, e se ce ne sono altri da caricare scorrendo.
    val total: Int = 0,
    val hasMore: Boolean = false,
)

// La lista degli argomenti del gruppo aperto. TDLib non manda il numero dei non letti
// negli aggiornamenti degli argomenti: a ogni novità del gruppo si richiede la lista.
class TopicList internal constructor(
    val chatId: Long,
    private val client: () -> Client,
    private val store: ChatStore,
    // Gli argomenti dell'ultima apertura: la lista compare subito intera, poi si aggiorna.
    cached: List<TdApi.ForumTopic>?,
    // Senza quelli in memoria, la lista salvata sul telefono: serve quando manca la rete.
    private val saved: () -> List<SavedTopic>,
    private val onLoaded: (List<TdApi.ForumTopic>) -> Unit,
    private val onClosed: (TopicList) -> Unit,
) {
    private var topics: List<TdApi.ForumTopic> = cached.orEmpty()
    private var loaded = cached != null
    // Falso finché si mostra la lista salvata sul telefono: i suoi numeri possono essere di giorni fa.
    private var fresh = cached != null
    private var error: String? = null
    private var refreshing = false
    // Telegram dà al massimo 100 argomenti per volta: da dove continua il blocco dopo, null quando sono finiti.
    private var next: TdApi.ForumTopics? = null
    // Vero dopo aver caricato oltre il primo blocco: allora il primo blocco non cambia più il punto da cui continuare.
    private var deep = false
    private var loadingMore = false
    private var total = 0
    // Arrivata una novità durante una richiesta: se ne fa un'altra appena finisce.
    private var dirty = false
    private var closed = false

    private val _state = MutableStateFlow(TopicListState())
    val state: StateFlow<TopicListState> = _state.asStateFlow()

    init {
        client().send(TdApi.OpenChat(chatId)) {}
        publish()
        refresh()
        if (cached == null) thread(name = "ntngram-argomenti") { restore() }
    }

    // Mostra la lista salvata, se Telegram non ha già risposto. Gli ultimi messaggi si chiedono a TDLib,
    // che li ha sul telefono; la lista compare quando ci sono tutti, così le righe non cambiano sotto gli occhi.
    private fun restore() {
        val restored = saved()
        if (restored.isEmpty()) return
        val withMessage = restored.filter { it.lastMessageId != 0L }
        var missing = withMessage.size
        fun show() {
            if (closed || fresh) return
            topics = restored.map { it.topic }
            loaded = true
            Diag.log("Argomenti di $chatId: mostro i ${topics.size} salvati")
            publish()
        }
        if (missing == 0) return synchronized(this) { show() }
        withMessage.forEach { item ->
            client().send(TdApi.GetMessageLocally(chatId, item.lastMessageId)) { result ->
                synchronized(this) {
                    if (result is TdApi.Message) item.topic.lastMessage = result
                    if (--missing == 0) show()
                }
            }
        }
    }

    // L'argomento come lo conosce TDLib, per aprirne la conversazione.
    @Synchronized
    internal fun topic(id: Int): TdApi.ForumTopic? = topics.firstOrNull { it.info.forumTopicId == id }

    @Synchronized
    fun refresh() {
        if (closed) return
        if (refreshing) {
            dirty = true
            return
        }
        refreshing = true
        client().send(TdApi.GetForumTopics(chatId, "", 0, false, false, 0, 0, 0, TOPICS_PAGE)) { result ->
            synchronized(this) {
                refreshing = false
                when (result) {
                    is TdApi.ForumTopics -> {
                        val first = result.topics.toList()
                        topics = if (result.continues(first.size)) mergeFirst(first) else first
                        total = result.totalCount
                        if (!deep) next = result.takeIf { it.continues(first.size) }
                        first.filter { it.unreadCount > 0 || it.unreadMentionCount > 0 }.forEach {
                            Diag.log(
                                "Argomento ${it.info.forumTopicId} in $chatId: non letti ${it.unreadCount}, menzioni ${it.unreadMentionCount}, " +
                                    "ultimo letto ${it.lastReadInboxMessageId}, ultimo messaggio ${it.lastMessage?.id ?: 0}",
                            )
                        }
                        loaded = true
                        fresh = true
                        error = null
                        onLoaded(topics)
                    }
                    is TdApi.Error -> {
                        loaded = true
                        error = result.message
                    }
                }
                publish()
                if (dirty) {
                    dirty = false
                    refresh()
                }
            }
        }
    }

    // Il primo blocco appena arrivato, più gli argomenti già caricati che stanno sotto. Quelli che dovrebbero
    // essere nel primo blocco e non ci sono più sono stati eliminati.
    private fun mergeFirst(first: List<TdApi.ForumTopic>): List<TdApi.ForumTopic> {
        val ids = first.mapTo(HashSet()) { it.info.forumTopicId }
        val lowest = first.filterNot { it.isPinned }.minOfOrNull { it.order } ?: return first
        return first + topics.filter { it.info.forumTopicId !in ids && !it.isPinned && it.order < lowest }
    }

    // Scorrendo in fondo alla lista si carica il blocco successivo.
    @Synchronized
    fun loadMore() {
        val from = next ?: return
        if (closed || loadingMore) return
        loadingMore = true
        val request = TdApi.GetForumTopics(
            chatId, "", 0, false, false, from.nextOffsetDate, from.nextOffsetMessageId, from.nextOffsetForumTopicId, TOPICS_PAGE,
        )
        client().send(request) { result ->
            synchronized(this) {
                loadingMore = false
                if (result !is TdApi.ForumTopics) return@synchronized
                deep = true
                val ids = topics.mapTo(HashSet()) { it.info.forumTopicId }
                val added = result.topics.filter { it.info.forumTopicId !in ids }
                topics = topics + added
                next = result.takeIf { it.topics.isNotEmpty() && it.continues(topics.size) }
                Diag.log("Argomenti di $chatId: altri ${added.size}, in tutto ${topics.size}")
                onLoaded(topics)
                publish()
            }
        }
    }

    // Se dopo questo blocco ce ne sono altri; loaded: quanti se ne hanno già.
    private fun TdApi.ForumTopics.continues(loaded: Int) =
        (nextOffsetForumTopicId != 0 || nextOffsetMessageId != 0L || nextOffsetDate != 0) &&
            (topics.size >= TOPICS_PAGE || loaded < totalCount)

    // Un argomento oltre il primo blocco: il numero dei non letti si chiede solo per lui.
    private fun refreshOne(id: Int) {
        client().send(TdApi.GetForumTopic(chatId, id)) { result ->
            if (result !is TdApi.ForumTopic) return@send
            synchronized(this) {
                topics = topics.map { if (it.info.forumTopicId == id) result else it }
                publish()
            }
        }
    }

    @Synchronized
    fun close() {
        if (closed) return
        closed = true
        client().send(TdApi.CloseChat(chatId)) {}
        onClosed(this)
    }

    @Synchronized
    internal fun handle(update: TdApi.Object) {
        // Gli aggiornamenti dei singoli argomenti arrivano anche come risposta alla richiesta
        // della lista: si applicano qui e si richiede la lista solo se cambia cosa è stato letto,
        // altrimenti la lista si richiederebbe da sola all'infinito.
        if (update is TdApi.UpdateForumTopic) {
            if (update.chatId != chatId) return
            val topic = topics.firstOrNull { it.info.forumTopicId == update.forumTopicId } ?: return refresher.request()
            val readChanged = topic.lastReadInboxMessageId != update.lastReadInboxMessageId ||
                topic.unreadMentionCount != update.unreadMentionCount
            topic.isPinned = update.isPinned
            topic.lastReadInboxMessageId = update.lastReadInboxMessageId
            topic.lastReadOutboxMessageId = update.lastReadOutboxMessageId
            topic.unreadMentionCount = update.unreadMentionCount
            topic.notificationSettings = update.notificationSettings
            publish()
            if (readChanged) {
                refresher.request()
                if (deep && topics.indexOf(topic) >= TOPICS_PAGE) refreshOne(update.forumTopicId)
            }
            return
        }
        if (update is TdApi.UpdateForumTopicInfo) {
            if (update.info.chatId != chatId) return
            val topic = topics.firstOrNull { it.info.forumTopicId == update.info.forumTopicId } ?: return refresher.request()
            topic.info = update.info
            publish()
            return
        }
        val relevant = when (update) {
            is TdApi.UpdateNewMessage -> update.message.chatId == chatId
            is TdApi.UpdateChatReadInbox -> update.chatId == chatId
            is TdApi.UpdateDeleteMessages -> update.chatId == chatId && update.isPermanent
            is TdApi.UpdateChatNotificationSettings -> update.chatId == chatId
            else -> false
        }
        if (relevant) refresher.request()
    }

    // Nei gruppi attivi arrivano tanti messaggi di fila: la lista si richiede una volta ogni tanto.
    private val refresher = Coalescer(600) { refresh() }

    private fun publish() {
        val chatMuted = store.isMuted(chatId)
        val state = TopicListState(
            title = store.chat(chatId)?.title.orEmpty(),
            topics = topics
                .filter { !it.info.isHidden || it.info.isGeneral }
                .sortedWith(compareByDescending<TdApi.ForumTopic> { it.isPinned }.thenByDescending { it.order })
                .map { topic ->
                    val settings = topic.notificationSettings
                    TopicSummary(
                        id = topic.info.forumTopicId,
                        name = topic.info.name,
                        isGeneral = topic.info.isGeneral,
                        pinned = topic.isPinned,
                        closed = topic.info.isClosed,
                        lastMessage = topic.lastMessage?.let { store.lastMessageOf(it, ChatKind.Group) },
                        // Se l'ultimo messaggio risulta già letto il numero è vecchio (letto da un altro dispositivo).
                        unreadCount = if (readUpToLast(topic.lastMessage, topic.lastReadInboxMessageId)) 0 else topic.unreadCount,
                        mentionCount = topic.unreadMentionCount,
                        muted = if (settings.useDefaultMuteFor) chatMuted else settings.muteFor > 0,
                    )
                },
            loaded = loaded,
            error = error,
            total = maxOf(total, topics.size).takeIf { next != null } ?: 0,
            hasMore = next != null,
        )
        _state.value = state
        // Con la lista completa, i numeri del gruppo nella lista chat diventano le somme degli argomenti.
        if (loaded && fresh && error == null && next == null) {
            store.setForumCounts(chatId, state.topics.sumOf { it.unreadCount }, state.topics.sumOf { it.mentionCount })
        }
    }
}

private const val TOPICS_PAGE = 100

// Silenzia un argomento: null torna alle impostazioni del gruppo, 0 attiva, altrimenti per quei secondi.
internal suspend fun Client.setTopicMute(chatId: Long, topicId: Int, seconds: Int?) {
    val current = query(TdApi.GetForumTopic(chatId, topicId)).notificationSettings
    current.useDefaultMuteFor = seconds == null
    current.muteFor = seconds ?: 0
    query(TdApi.SetForumTopicNotificationSettings(chatId, topicId, current))
}

// Vero quando l'ultimo messaggio ricevuto è già stato letto: allora non resta nulla da leggere.
internal fun readUpToLast(last: TdApi.Message?, lastReadInboxId: Long): Boolean =
    last != null && lastReadInboxId > 0 && last.id <= lastReadInboxId
