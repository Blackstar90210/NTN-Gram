package it.ntngram.app.tdlib

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.util.TreeMap

enum class SendState { Sent, Sending, Failed }

// Il timer di una foto o di un video in partenza: resta nella chat, si vede una volta, oppure i secondi dopo l'apertura.
const val SEND_NORMAL = 0
const val SEND_ONCE = -1

internal fun selfDestructOf(timer: Int): TdApi.MessageSelfDestructType? = when (timer) {
    SEND_NORMAL -> null
    SEND_ONCE -> TdApi.MessageSelfDestructTypeImmediately()
    else -> TdApi.MessageSelfDestructTypeTimer(timer)
}

// Stato di chi sta dall'altra parte, solo nelle chat private.
sealed interface Presence {
    // Un bot non ha un ultimo accesso.
    data object Bot : Presence
    data object Online : Presence
    data class LastSeen(val date: Int) : Presence
    data object Recently : Presence
    data object LastWeek : Presence
    data object LastMonth : Presence
    data object Unknown : Presence
}

data class MessageActions(
    val canReply: Boolean,
    val canEdit: Boolean,
    val canDeleteForSelf: Boolean,
    val canDeleteForAll: Boolean,
    // Chat private: quando l'altro l'ha letto. Gruppi piccoli: chi l'ha visto.
    val canGetReadDate: Boolean,
    val canGetViewers: Boolean,
    val canForward: Boolean = false,
    val canPin: Boolean = false,
    // Falso nelle chat con i contenuti protetti e nei messaggi che chi li manda ha protetto.
    val canCopy: Boolean = true,
)

// Cosa sta facendo qualcuno nella chat aperta, mostrato sotto il nome.
enum class TypingAction { Typing, Voice, Video, Photo, File, Sticker, Other }

// name è null nelle chat private, dove è sempre l'altra persona.
data class Typing(val name: String?, val action: TypingAction)

sealed interface ReadInfo {
    data class Read(val date: Int) : ReadInfo
    data object Unread : ReadInfo
    // Troppo vecchio, o l'orario è nascosto dalla privacy di uno dei due.
    data object Hidden : ReadInfo
}

data class Viewer(val name: String, val date: Int)

// Un pezzo di testo che si può toccare. start/end come gli indici delle String di Kotlin.
enum class LinkKind { Url, Mention, Hashtag, Email, Phone }

// target: l'indirizzo per i link, "@nome" o l'id della persona per le menzioni, "#tag" per gli hashtag.
data class TextLink(val start: Int, val end: Int, val kind: LinkKind, val target: String, val userId: Long = 0)

enum class StyleKind { Bold, Italic, Underline, Strike, Spoiler, Code, Pre, Quote, CustomEmoji }

// Un tratto di testo con la sua formattazione: grassetto, corsivo, spoiler e così via.
// emojiId: solo per le emoji personalizzate, il numero del disegno (vedi CustomEmojis.kt).
data class TextStyleSpan(val start: Int, val end: Int, val kind: StyleKind, val emojiId: Long = 0)

// Il riquadro sotto un messaggio con un link: sito, titolo, descrizione e foto.
data class LinkPreviewInfo(
    val url: String,
    val siteName: String,
    val title: String,
    val description: String,
    val photo: Media?,
)

// Una reazione sotto un messaggio. Le reazioni con emoji personalizzate o a pagamento si
// vedono ma non si toccano: canToggle è false.
// customId: il numero del disegno se è una emoji personalizzata, 0 altrimenti.
data class ReactionItem(val emoji: String, val count: Int, val chosen: Boolean, val canToggle: Boolean = true, val customId: Long = 0) {
    val key: String get() = if (customId != 0L) "#$customId" else emoji
}

// Una GIF da scegliere: una delle proprie salvate o un risultato della ricerca.
class GifItem internal constructor(
    val key: String,
    val media: Media,
    internal val animation: TdApi.Animation,
    // Solo per i risultati della ricerca: la GIF si invia tramite il bot di ricerca.
    internal val queryId: Long = 0,
    internal val resultId: String = "",
) {
    // È una delle proprie, non un risultato della ricerca.
    val saved: Boolean get() = queryId == 0L
}

// Una persona del gruppo che si può menzionare scrivendo @.
data class MentionCandidate(val userId: Long, val name: String, val username: String?)

// messageId: il messaggio a cui si risponde, se è in questa chat (si tocca per raggiungerlo); altrimenti 0.
data class ReplyPreview(val senderName: String, val kind: ContentKind, val text: String, val messageId: Long = 0)

enum class AlbumItemKind { Photo, Video, Document }

// Un file pronto da inviare in un album: sta già sul telefono, TDLib lo carica da quel percorso.
class AlbumItem(
    val kind: AlbumItemKind,
    val path: String,
    val width: Int = 0,
    val height: Int = 0,
    val duration: Int = 0,
)

data class MessageItem(
    val id: Long,
    val outgoing: Boolean,
    // Chi ha scritto: serve a raggruppare i fumetti consecutivi della stessa persona.
    val senderKey: Long,
    val senderName: String?,
    val kind: ContentKind,
    val text: String,
    val date: Int,
    val edited: Boolean,
    // La didascalia scritta sotto foto, video, file o vocale: per i file e l'audio text è il nome.
    val caption: String = "",
    val sendState: SendState,
    val reply: ReplyPreview?,
    val media: Media?,
    val links: List<TextLink> = emptyList(),
    val styles: List<TextStyleSpan> = emptyList(),
    val preview: LinkPreviewInfo? = null,
    // Un articolo: text ne contiene le parole, qui ci sono titoli, foto e tabelle.
    val article: Article? = null,
    val reactions: List<ReactionItem> = emptyList(),
    // Menziona l'utente o ha una reazione che non ha ancora visto: il fumetto si evidenzia.
    val attention: Boolean = false,
    // La foto di chi ha scritto, accanto al nome nei gruppi.
    val senderPhoto: AvatarPhoto? = null,
    // Nei gruppi: chi ha scritto è un bot, e lo si dice accanto al nome.
    val senderBot: Boolean = false,
    // Messaggio inoltrato: forwardedFrom è l'autore originale, se è noto.
    val forwarded: Boolean = false,
    val forwardedFrom: String? = null,
    // Foto e video inviati insieme come album hanno lo stesso numero; 0 se il messaggio è da solo.
    val albumId: Long = 0,
    // Non inviato, ma Telegram permette di riprovare.
    val canRetry: Boolean = false,
    // I pulsanti messi da un bot sotto il messaggio, riga per riga.
    val buttons: List<List<BotButton>> = emptyList(),
    // Foto, video o videomessaggio che si autodistrugge: allora media è null.
    val secret: SecretMedia? = null,
    // Il videomessaggio da guardare nel suo cerchio: anche qui media è null.
    val videoNote: Media? = null,
    // Vocale che si cancella dopo l'ascolto: non si trascrive, o il testo resterebbe.
    val listenOnce: Boolean = false,
    // Nelle chat segrete: quanti secondi dopo la lettura sparisce, 0 se resta.
    val timer: Int = 0,
)

data class ConversationState(
    val title: String = "",
    val kind: ChatKind = ChatKind.Private,
    val presence: Presence = Presence.Unknown,
    // Dal più recente al più vecchio.
    val messages: List<MessageItem> = emptyList(),
    val lastReadOutboxId: Long = 0,
    // Il primo messaggio arrivato dopo l'ultima lettura, 0 se all'apertura era tutto letto.
    val firstUnreadId: Long = 0,
    // Il messaggio trovato dalla ricerca, da mostrare ed evidenziare; 0 se non c'è.
    val focusId: Long = 0,
    // Quanti messaggi erano da leggere all'apertura.
    val unreadAtOpen: Int = 0,
    // Quanti messaggi restano da leggere adesso, per il numero sulla freccia giù.
    val unread: Int = 0,
    // false finché si stanno ancora caricando i messaggi fino all'ultimo letto.
    val openReady: Boolean = false,
    // Menzioni non ancora viste, dalla più vecchia.
    val mentionIds: List<Long> = emptyList(),
    val typing: List<Typing> = emptyList(),
    val canSend: Boolean = true,
    // Contenuti protetti: niente screenshot, copia e inoltro.
    val protectedContent: Boolean = false,
    // Solo nelle chat segrete: allora protectedContent è sempre vero.
    val secret: SecretState? = null,
    // Nella chat normale con una persona vera: si può aprirne una segreta, o tornare a quella già aperta.
    val canStartSecret: Boolean = false,
    val secretChatId: Long? = null,
    val reachedStart: Boolean = false,
    val reachedEnd: Boolean = true,
    // Nei canali: quando si è entrati, per "Ti sei unito al canale"; 0 se non serve.
    val joinedDate: Int = 0,
    // Negli argomenti: il nome del gruppo, mostrato sotto il nome dell'argomento.
    val parentTitle: String? = null,
    // Negli argomenti: se l'argomento è silenziato, da solo o insieme al gruppo.
    val topicMuted: Boolean = false,
    // Negli argomenti: chiuso dagli amministratori, non si può scrivere.
    val topicClosed: Boolean = false,
    // Solo nelle chat con un bot.
    val bot: BotChat? = null,
    val keyboard: BotKeyboard? = null,
    val error: String? = null,
)

// La chat aperta. TDLib manda gli aggiornamenti dei messaggi solo per le chat
// aperte con OpenChat, quindi ne esiste una sola alla volta, chiusa con close().
// Con topic, la conversazione è quella di un solo argomento di un gruppo.
class Conversation internal constructor(
    val chatId: Long,
    private val client: () -> Client,
    private val store: ChatStore,
    private val fileStore: FileStore,
    private val topic: TdApi.ForumTopic?,
    // Un messaggio da mostrare all'apertura (dalla ricerca): la chat parte da lì, non dall'ultimo letto.
    focusMessageId: Long,
    // I messaggi comparsi sullo schermo, per togliere le loro notifiche.
    private val onSeen: (Collection<Long>) -> Unit,
    private val onClosed: (Conversation) -> Unit,
) {
    val topicId: Int? = topic?.info?.forumTopicId
    private val messageTopic: TdApi.MessageTopic? = topicId?.let { TdApi.MessageTopicForum(it) }
    // Negli argomenti l'ultimo messaggio e la lettura sono quelli dell'argomento, non del gruppo.
    private var topicLastId = topic?.lastMessage?.id ?: 0L
    private var topicReadInboxId = topic?.lastReadInboxMessageId ?: 0L
    private var topicSettings = topic?.notificationSettings
    private val messages = TreeMap<Long, TdApi.Message>()
    // I messaggi citati che non sono tra i caricati, per chat e numero; null se Telegram non li dà (eliminati, privati).
    private val repliedMessages = HashMap<Pair<Long, Long>, TdApi.Message?>()
    private val requestedReplies = HashSet<Pair<Long, Long>>()
    private var privateUserId = 0L
    private val secret = store.isSecret(chatId)
    private var lastReadOutboxId = 0L
    // Fino a dove era letto all'apertura: serve a riaprire la chat da lì.
    private var openedReadInboxId = 0L
    private var openedUnread = 0
    private var unread = 0
    private val mentions = java.util.TreeSet<Long>()
    // Quando spariscono le foto e i video già aperti che si autodistruggono.
    private val secretEnds = HashMap<Long, Long>()
    private val typing = LinkedHashMap<Long, TdApi.ChatAction>()
    private var lastTypingSent = 0L
    private val viewedIds = HashSet<Long>()
    private val arrivedWhileOpen = HashSet<Long>()
    private var presence: Presence = Presence.Unknown
    private var closed = false
    private var bot: BotChat? = null
    private var starting = false
    private var keyboard: BotKeyboard? = null
    // È già arrivata una tastiera più nuova di quella chiesta all'apertura.
    private var keyboardUpdated = false
    private var loading = false
    private var reachedStart = false
    // false quando la finestra caricata non arriva fino al messaggio più recente.
    private var reachedEnd = true
    private var newerRetries = 0
    private var aroundTried = false
    // Dopo la freccia giù non si torna più a cercare l'ultimo letto.
    private var followLastRead = true
    // Cambia a ogni ricarica: le risposte arrivate per la finestra precedente si scartano.
    private var generation = 0
    private var error: String? = null
    // Il messaggio da evidenziare; si azzera da solo dopo un attimo (clearFocus).
    private var focusId = focusMessageId

    // Lo stato si ricalcola al massimo ogni 50 ms, non a ogni aggiornamento di TDLib.
    private val publisher = Coalescer(50) { synchronized(this) { publishNow() } }

    // Gli annunci di Telegram per questa chat, a parte dai messaggi (vedi Sponsored.kt).
    private val _ads = MutableStateFlow(ChatAds())
    val ads: StateFlow<ChatAds> = _ads.asStateFlow()
    private var adsAt = 0L
    private val viewedAds = HashSet<AdRef>()

    // I fumetti già pronti, per id: si rifanno solo i messaggi cambiati.
    private val items = HashMap<Long, MessageItem>()

    val pinned = PinnedMessages(chatId, topicId, client, store)

    private val _state = MutableStateFlow(ConversationState())
    val state: StateFlow<ConversationState> = _state.asStateFlow()

    init {
        val chat = store.chat(chatId)
        if (topic != null) {
            lastReadOutboxId = topic.lastReadOutboxMessageId
            openedReadInboxId = topic.lastReadInboxMessageId
            openedUnread = topic.unreadCount
            unread = topic.unreadCount
        } else if (chat != null) {
            lastReadOutboxId = chat.lastReadOutboxMessageId
            openedReadInboxId = chat.lastReadInboxMessageId
            openedUnread = chat.unreadCount
            unread = chat.unreadCount
            val type = chat.type
            if (type is TdApi.ChatTypePrivate) {
                privateUserId = type.userId
                if (store.isBot(chatId)) {
                    presence = Presence.Bot
                    bot = BotChat()
                } else {
                    presence = store.userStatus(type.userId).toPresence()
                }
            } else if (type is TdApi.ChatTypeSecret) {
                privateUserId = type.userId
                presence = store.userStatus(type.userId).toPresence()
            }
        }
        Diag.log(
            "Dati all'apertura di $chatId, argomento ${topicId ?: "-"}: non letti $openedUnread, ultimo letto $openedReadInboxId, " +
                "ultimo messaggio ${if (topic != null) topicLastId else chat?.lastMessage?.id ?: 0}",
        )
        client().send(TdApi.OpenChat(chatId)) {}
        if (bot != null) {
            client().send(TdApi.GetUserFullInfo(privateUserId)) { result ->
                synchronized(this) { if (result is TdApi.UserFullInfo) setBotInfo(result.botInfo) }
            }
        }
        val markupId = chat?.replyMarkupMessageId ?: 0L
        if (markupId != 0L) {
            client().send(TdApi.GetMessage(chatId, markupId)) { result ->
                synchronized(this) { if (!keyboardUpdated && result is TdApi.Message) setKeyboard(result) }
            }
        }
        if (topic == null && store.canHaveAds(chatId)) loadAds()
        if ((topic?.unreadMentionCount ?: chat?.unreadMentionCount ?: 0) > 0) loadMentions()
        publish()
        when {
            // Aperta dalla ricerca: si parte dal messaggio trovato, senza tornare all'ultimo letto.
            focusMessageId != 0L -> {
                followLastRead = false
                Diag.log("Apertura di $chatId sul messaggio trovato $focusMessageId")
                loadAround(focusMessageId)
            }
            // Con tanti non letti si parte dall'ultimo letto invece di caricare tutto all'indietro.
            openedUnread > 100 && openedReadInboxId > 0 -> loadAround(openedReadInboxId)
            else -> loadOlder()
        }
    }

    // Le menzioni non lette possono stare più indietro dei messaggi caricati: si chiedono a Telegram,
    // così il pulsante @ porta anche a quelle.
    private fun loadMentions() {
        val filter = TdApi.SearchMessagesFilterUnreadMention()
        client().send(TdApi.SearchChatMessages(chatId, messageTopic, "", null, 0, 0, 100, filter)) { result ->
            synchronized(this) {
                if (closed) return@synchronized
                if (result is TdApi.FoundChatMessages) {
                    Diag.log("Menzioni non lette in $chatId, argomento ${topicId ?: "-"}: ${result.messages.size}")
                    mentions.addAll(result.messages.map { it.id })
                    publish()
                } else if (result is TdApi.Error) {
                    Diag.log("Menzioni non lette in $chatId: errore ${result.code} ${result.message}")
                }
            }
        }
    }

    private fun setBotInfo(info: TdApi.BotInfo?) {
        if (bot == null || info == null) return
        bot = BotChat(info.description, info.commands.map { BotCommand(it.command, it.description) })
        publish()
    }

    private fun setKeyboard(message: TdApi.Message?) {
        keyboard = message?.takeIf(::belongs)?.botKeyboard(group = privateUserId == 0L)
        publish()
    }

    @Synchronized
    internal fun refresh() = publish()

    // "Avvia": solo adesso il bot riceve /start, con il codice del link se c'era.
    @Synchronized
    fun startBot() {
        if (starting || bot == null) return
        starting = true
        jumpToLatest()
        client().send(TdApi.SendBotStartMessage(privateUserId, chatId, store.botStart(chatId).orEmpty())) { result ->
            synchronized(this) {
                starting = false
                if (result is TdApi.Error) reportError(result) else store.setBotStart(chatId, null)
                publish()
            }
        }
    }

    // Il tocco su un pulsante sotto un messaggio; il bot ha qualche secondo per rispondere.
    suspend fun press(messageId: Long, button: BotButton): BotAnswer {
        val answer = client().query(TdApi.GetCallbackQueryAnswer(chatId, messageId, button.payload()))
        return BotAnswer(answer.text, answer.showAlert, answer.url)
    }

    // Una risposta pronta della tastiera del bot.
    fun sendReply(keyboard: BotKeyboard, button: BotButton) {
        send(StyledText(button.text), replyToId = keyboard.messageId.takeIf { keyboard.replies })
        keyboardUsed(keyboard)
    }

    // Le tastiere da usare una volta sola spariscono dopo la risposta (o dopo averla annullata).
    @Synchronized
    fun keyboardUsed(used: BotKeyboard) {
        if (!used.oneTime || keyboard != used) return
        keyboard = null
        client().send(TdApi.DeleteChatReplyMarkup(chatId, used.messageId)) {}
        publish()
    }

    // "Avvia" serve in una chat vuota, o quando si arriva da un link con un codice.
    private fun botState(lastMessage: TdApi.Message?): BotChat? = bot?.copy(
        start = store.botStart(chatId) ?: "".takeIf { messages.isEmpty() && (reachedStart || lastMessage == null) },
    )

    private fun loadAds() {
        client().send(TdApi.GetChatSponsoredMessages(chatId)) { result ->
            synchronized(this) {
                if (closed || result !is TdApi.SponsoredMessages) return@synchronized
                adsAt = System.nanoTime()
                // Con 0 messaggi di distanza se ne mostra uno solo.
                val shown = if (result.messagesBetween > 0) result.messages.toList() else result.messages.take(1)
                Diag.log("Annunci in $chatId: ${shown.size}, uno ogni ${result.messagesBetween} messaggi")
                _ads.value = ChatAds(shown.map { it.toAd(chatId, fileStore) }, result.messagesBetween)
            }
        }
    }

    // Tutto il testo dell'annuncio è sullo schermo. TDLib dimentica gli annunci dopo 5 minuti e da lì in poi
    // scarta le viste: uno mai visto e troppo vecchio si sostituisce con uno nuovo.
    @Synchronized
    fun adViewed(ad: Ad) {
        if (ad.ref in viewedAds) return
        if (System.nanoTime() - adsAt > 290_000_000_000L) {
            loadAds()
            return
        }
        viewedAds.add(ad.ref)
        client().adViewed(ad.ref)
    }

    // L'annuncio segnalato sparisce; con null spariscono tutti (Telegram li ha tolti all'account).
    @Synchronized
    fun removeAd(ad: Ad?) {
        _ads.value = if (ad == null) ChatAds() else _ads.value.copy(items = _ads.value.items.filter { it.ref != ad.ref })
    }

    // Porta a un messaggio della chat, per esempio quello a cui si risponde: se non è tra i caricati
    // si ricarica la finestra attorno a lui. Poi si evidenzia come quello trovato dalla ricerca.
    @Synchronized
    fun focusOn(messageId: Long) {
        if (messageId == 0L) return
        followLastRead = false
        focusId = messageId
        if (messages.containsKey(messageId)) {
            publish()
        } else {
            loadAround(messageId)
            publish()
        }
    }

    // L'evidenziazione del messaggio trovato è finita.
    @Synchronized
    fun clearFocus() {
        if (focusId == 0L) return
        focusId = 0L
        publish()
    }

    // Carica i messaggi più vecchi, a blocchi di 50. La prima risposta di TDLib
    // contiene spesso pochi messaggi presi dal telefono: in quel caso si richiede subito.
    @Synchronized
    fun loadOlder() {
        if (loading || reachedStart) return
        loading = true
        val from = if (messages.isEmpty()) 0L else messages.firstKey()
        val current = generation
        client().send(history(from, 0, 50)) { result ->
            synchronized(this) {
                if (current != generation) return@synchronized
                loading = false
                if (result is TdApi.Messages) {
                    if (result.messages.isEmpty()) reachedStart = true
                    result.messages.forEach { add(it) }
                    publish()
                    when {
                        reachedStart -> {}
                        // L'ultimo letto è troppo indietro: meglio ripartire da lì.
                        !reachedLastRead() && messages.size >= 200 && openedReadInboxId > 0 && !aroundTried ->
                            loadAround(openedReadInboxId)
                        messages.size < 20 || !reachedLastRead() -> loadOlder()
                    }
                }
            }
        }
    }

    // Carica i messaggi attorno a quello indicato: una ventina più recenti e il resto più vecchi.
    @Synchronized
    private fun loadAround(messageId: Long) {
        aroundTried = true
        generation++
        messages.clear()
        reachedStart = false
        reachedEnd = false
        loading = true
        val current = generation
        client().send(history(messageId, -25, 50)) { result ->
            synchronized(this) {
                if (current != generation) return@synchronized
                loading = false
                if (result is TdApi.Messages) {
                    result.messages.forEach { add(it) }
                    checkEnd()
                    publish()
                    Diag.log("Attorno all'ultimo letto in $chatId: arrivati ${result.messages.size}")
                    // TDLib può dare solo i più recenti: si continua all'indietro fino all'ultimo letto.
                    if (!reachedLastRead()) loadOlder()
                }
            }
        }
    }

    // Carica i messaggi più recenti di quelli caricati, quando non si è ancora in fondo.
    @Synchronized
    fun loadNewer() {
        if (loading || reachedEnd || messages.isEmpty()) return
        loading = true
        val current = generation
        client().send(history(messages.lastKey(), -49, 50)) { result ->
            synchronized(this) {
                if (current != generation) return@synchronized
                loading = false
                if (result is TdApi.Messages) {
                    val before = messages.size
                    result.messages.forEach { add(it) }
                    checkEnd()
                    publish()
                    val added = messages.size - before
                    Diag.log("Più recenti in $chatId: arrivati $added, in fondo $reachedEnd")
                    // Come per i più vecchi, TDLib all'inizio dà solo quelli già sul telefono:
                    // si richiede subito, qualche volta, finché ne arrivano abbastanza.
                    if (!reachedEnd && added < 20 && newerRetries < 5) {
                        newerRetries++
                        loadNewer()
                    } else {
                        newerRetries = 0
                        // Nulla di più recente anche dopo i tentativi: la chat finisce qui.
                        if (!reachedEnd && added == 0) {
                            reachedEnd = true
                            publish()
                        }
                    }
                }
            }
        }
    }

    // La cronologia della chat, o del solo argomento aperto.
    private fun history(from: Long, offset: Int, limit: Int): TdApi.Function<TdApi.Messages> =
        if (topicId != null) {
            TdApi.GetForumTopicHistory(chatId, topicId, from, offset, limit)
        } else {
            TdApi.GetChatHistory(chatId, from, offset, limit, false)
        }

    // Il messaggio è di questa conversazione: negli argomenti, solo quelli dell'argomento.
    // Nell'argomento Generale i messaggi possono non avere l'argomento indicato.
    private fun belongs(message: TdApi.Message): Boolean {
        if (message.chatId != chatId) return false
        if (topicId == null) return true
        val forum = message.topicId as? TdApi.MessageTopicForum
        return forum?.forumTopicId == topicId || (forum == null && topic?.info?.isGeneral == true)
    }

    // In fondo quando c'è l'ultimo messaggio della chat. Se TDLib non ne dà di nuovi
    // si resta così: la freccia giù ricarica dal più recente.
    private fun checkEnd() {
        val last = if (topicId != null) topicLastId else store.chat(chatId)?.lastMessage?.id ?: 0
        if (messages.isEmpty() || messages.lastKey() >= last) reachedEnd = true
    }

    // Il pulsante freccia giù quando i messaggi più recenti non sono caricati: si riparte da lì.
    @Synchronized
    fun jumpToLatest() {
        if (reachedEnd) return
        followLastRead = false
        generation++
        messages.clear()
        reachedStart = false
        reachedEnd = true
        loading = false
        publish()
        loadOlder()
    }

    // Si carica all'indietro fino all'ultimo messaggio letto.
    private fun reachedLastRead(): Boolean =
        !followLastRead || reachedStart || openedReadInboxId == 0L && messages.size >= 50 ||
            (messages.isNotEmpty() && messages.firstKey() <= openedReadInboxId)

    // La menzione è stata vista sullo schermo: il pulsante non ci riporta più lì.
    @Synchronized
    fun mentionsSeen(ids: Collection<Long>) {
        if (mentions.removeAll(ids.toSet())) publish()
    }

    // "Sta scrivendo…" per gli altri, inviato al massimo ogni 4 secondi mentre si scrive.
    fun typing() {
        val now = System.currentTimeMillis()
        if (now - lastTypingSent < 4000) return
        lastTypingSent = now
        client().send(TdApi.SendChatAction(chatId, messageTopic, null, TdApi.ChatActionTyping())) {}
    }

    suspend fun readInfo(messageId: Long): ReadInfo =
        when (val result = client().query(TdApi.GetMessageReadDate(chatId, messageId))) {
            is TdApi.MessageReadDateRead -> ReadInfo.Read(result.readDate)
            is TdApi.MessageReadDateUnread -> ReadInfo.Unread
            else -> ReadInfo.Hidden
        }

    // Il vocale o il videomessaggio è già stato aperto da chi l'ha ricevuto (nei gruppi: da almeno uno).
    suspend fun opened(messageId: Long): Boolean =
        when (val content = client().query(TdApi.GetMessage(chatId, messageId)).content) {
            is TdApi.MessageVoiceNote -> content.isListened
            is TdApi.MessageVideoNote -> content.isViewed
            else -> false
        }

    suspend fun viewers(messageId: Long): List<Viewer> =
        client().query(TdApi.GetMessageViewers(chatId, messageId)).viewers
            .map { Viewer(store.userName(it.userId) ?: TdLabels.user, it.viewDate) }
            .sortedByDescending { it.date }

    // mentions: chi non ha un nome utente si menziona con (testo nel messaggio, id dell'utente).
    fun send(message: StyledText, replyToId: Long? = null, mentions: List<Pair<String, Long>> = emptyList()) {
        val text = message.text
        val taken = HashSet<Int>()
        val entities = mentions.mapNotNull { (label, userId) ->
            var start = text.indexOf(label)
            while (start in taken) start = text.indexOf(label, start + 1)
            if (start < 0) {
                null
            } else {
                taken.add(start)
                TdApi.TextEntity(start, label.length, TdApi.TextEntityTypeMentionName(userId))
            }
        }
        // Per l'anteprima di un link Telegram dovrebbe leggere l'indirizzo: in una chat segreta non si chiede.
        val preview = if (secret) TdApi.LinkPreviewOptions().apply { isDisabled = true } else null
        val content = TdApi.InputMessageText(TdApi.FormattedText(text, (entities + message.entities()).inOrder()), preview, true)
        sendContent(content, replyToId)
    }

    // Le GIF salvate dell'utente, le più recenti per prime.
    suspend fun savedGifs(): List<GifItem> =
        client().query(TdApi.GetSavedAnimations()).animations.map { it.toGif("salvata-${it.animation.id}", 0, "") }

    // Toglie delle GIF da quelle salvate, su tutti i dispositivi dell'account. Le richieste partono tutte subito:
    // riaprendo la schermata mentre Telegram risponde, le GIF tolte non ci sono già più.
    suspend fun removeSavedGifs(gifs: List<GifItem>) {
        coroutineScope {
            gifs.map { gif ->
                async(start = CoroutineStart.UNDISPATCHED) {
                    client().query(TdApi.RemoveSavedAnimation(TdApi.InputFileId(gif.animation.animation.id)))
                }
            }.awaitAll()
        }
    }

    // Cerca GIF con il bot di Telegram per le GIF, lo stesso delle app ufficiali.
    suspend fun searchGifs(query: String): List<GifItem> {
        val botName = (client().query(TdApi.GetOption("animation_search_bot_username")) as? TdApi.OptionValueString)?.value
            ?: return emptyList()
        val bot = client().query(TdApi.SearchPublicChat(botName))
        val botUserId = (bot.type as? TdApi.ChatTypePrivate)?.userId ?: return emptyList()
        val found = client().query(TdApi.GetInlineQueryResults(botUserId, chatId, null, query, ""))
        return found.results.mapNotNull { result ->
            (result as? TdApi.InlineQueryResultAnimation)?.let { it.animation.toGif("ricerca-${it.id}", found.inlineQueryId, it.id) }
        }
    }

    private fun TdApi.Animation.toGif(key: String, queryId: Long, resultId: String): GifItem {
        fileStore.put(thumbnail?.file, animation)
        return GifItem(key, toMedia(), this, queryId, resultId)
    }

    // Una GIF salvata si invia con il suo file già su Telegram; una trovata con la ricerca, tramite il bot.
    fun sendGif(gif: GifItem, replyToId: Long? = null) {
        jumpToLatest()
        val replyTo = replyToId?.let { TdApi.InputMessageReplyToMessage(it, null, 0, "") }
        if (gif.queryId != 0L) {
            client().send(TdApi.SendInlineQueryResultMessage(chatId, messageTopic, replyTo, null, gif.queryId, gif.resultId, true), ::reportError)
        } else {
            val a = gif.animation
            val input = TdApi.InputAnimation(TdApi.InputFileId(a.animation.id), null, IntArray(0), a.duration, a.width, a.height)
            sendContent(TdApi.InputMessageAnimation(input, StyledText("").formatted(), false, false), replyToId)
        }
    }

    // Recenti, preferiti e pacchetti di sticker dell'account.
    val stickers = Stickers(client, fileStore)

    fun sendSticker(item: StickerItem, replyToId: Long? = null) {
        val s = item.sticker
        val input = TdApi.InputSticker(TdApi.InputFileId(s.sticker.id), null, s.width, s.height)
        sendContent(TdApi.InputMessageSticker(input, s.emoji), replyToId)
    }

    // Le persone del gruppo il cui nome o nome utente inizia con la ricerca, per le menzioni.
    suspend fun searchMentions(query: String): List<MentionCandidate> {
        val members = client().query(TdApi.SearchChatMembers(chatId, query, 6, null)).members
        return members.mapNotNull { member ->
            val id = (member.memberId as? TdApi.MessageSenderUser)?.userId ?: return@mapNotNull null
            val user = client().query(TdApi.GetUser(id))
            if (user.type is TdApi.UserTypeDeleted) return@mapNotNull null
            val name = listOf(user.firstName, user.lastName).filter { it.isNotBlank() }.joinToString(" ")
            MentionCandidate(id, name, user.usernames?.activeUsernames?.firstOrNull())
        }
    }

    // I file da inviare devono stare sul telefono: TDLib li carica da quel percorso.
    // timer: SEND_NORMAL, SEND_ONCE o i secondi (da 1 a 60) dopo l'apertura; solo nelle chat private.
    fun sendPhoto(path: String, width: Int, height: Int, caption: StyledText, replyToId: Long? = null, timer: Int = SEND_NORMAL) =
        sendContent(photoContent(path, width, height, caption).apply { selfDestructType = selfDestructOf(timer) }, replyToId)

    fun sendVideo(path: String, width: Int, height: Int, duration: Int, caption: StyledText, replyToId: Long? = null, timer: Int = SEND_NORMAL) =
        sendContent(videoContent(path, width, height, duration, caption).apply { selfDestructType = selfDestructOf(timer) }, replyToId)

    fun sendDocument(path: String, caption: StyledText, replyToId: Long? = null) =
        sendContent(documentContent(path, caption), replyToId)

    private fun photoContent(path: String, width: Int, height: Int, caption: StyledText): TdApi.InputMessagePhoto {
        val photo = TdApi.InputPhoto().apply {
            this.photo = TdApi.InputFileLocal(path)
            addedStickerFileIds = IntArray(0)
            this.width = width
            this.height = height
        }
        return TdApi.InputMessagePhoto().apply { this.photo = photo; this.caption = caption.formatted() }
    }

    private fun videoContent(path: String, width: Int, height: Int, duration: Int, caption: StyledText): TdApi.InputMessageVideo {
        val video = TdApi.InputVideo().apply {
            this.video = TdApi.InputFileLocal(path)
            addedStickerFileIds = IntArray(0)
            this.duration = duration
            this.width = width
            this.height = height
            supportsStreaming = true
        }
        return TdApi.InputMessageVideo().apply { this.video = video; this.caption = caption.formatted() }
    }

    private fun documentContent(path: String, caption: StyledText): TdApi.InputMessageContent {
        val document = TdApi.InputDocument().apply { this.document = TdApi.InputFileLocal(path) }
        return TdApi.InputMessageDocument().apply { this.document = document; this.caption = caption.formatted() }
    }

    // Più file in un solo album (da 2 a 10): foto e video insieme, oppure solo documenti.
    // La didascalia va sul primo elemento (sull'ultimo con captionOnLast).
    fun sendAlbum(items: List<AlbumItem>, caption: StyledText, replyToId: Long? = null, captionOnLast: Boolean = false) {
        if (items.size < 2) return
        jumpToLatest()
        val contents = items.mapIndexed { index, item ->
            val text = if (index == (if (captionOnLast) items.lastIndex else 0)) caption else StyledText("")
            when (item.kind) {
                AlbumItemKind.Photo -> photoContent(item.path, item.width, item.height, text)
                AlbumItemKind.Video -> videoContent(item.path, item.width, item.height, item.duration, text)
                AlbumItemKind.Document -> documentContent(item.path, text)
            }
        }
        val replyTo = replyToId?.let { TdApi.InputMessageReplyToMessage(it, null, 0, "") }
        client().send(TdApi.SendMessageAlbum(chatId, messageTopic, replyTo, null, contents.toTypedArray()), ::reportError)
    }

    // Vocale registrato in Ogg Opus. waveform: volume nel tempo, valori da 0 a 31. timer come per sendPhoto.
    fun sendVoiceNote(path: String, duration: Int, waveform: IntArray, replyToId: Long? = null, caption: StyledText = StyledText(""), timer: Int = SEND_NORMAL) {
        val voice = TdApi.InputVoiceNote().apply {
            voiceNote = TdApi.InputFileLocal(path)
            this.duration = duration
            this.waveform = encodeWaveform(waveform)
        }
        sendContent(TdApi.InputMessageVoiceNote(voice, caption.formatted(), selfDestructOf(timer)), replyToId)
    }

    // Videomessaggio: un MP4 quadrato di lato side, al massimo un minuto. thumbnail è un JPEG di lato thumbnailSide.
    fun sendVideoNote(path: String, side: Int, duration: Int, thumbnail: String?, thumbnailSide: Int, replyToId: Long? = null, timer: Int = SEND_NORMAL) {
        val picture = thumbnail?.let { TdApi.InputThumbnail(TdApi.InputFileLocal(it), thumbnailSide, thumbnailSide) }
        val note = TdApi.InputVideoNote(TdApi.InputFileLocal(path), picture, duration, side)
        sendContent(TdApi.InputMessageVideoNote(note, selfDestructOf(timer)), replyToId)
    }

    // Segna come aperto un contenuto ricevuto: un vocale ascoltato, o una foto e un video che si autodistruggono.
    // Per questi parte il tempo; se si vedono una volta sola TDLib li cancella subito, file compreso.
    fun markOpened(messageId: Long) {
        client().send(TdApi.OpenMessageContent(chatId, messageId)) {}
    }

    private fun sendContent(content: TdApi.InputMessageContent, replyToId: Long?) {
        // Il messaggio inviato deve vedersi in fondo alla chat.
        jumpToLatest()
        val replyTo = replyToId?.let { TdApi.InputMessageReplyToMessage(it, null, 0, "") }
        client().send(TdApi.SendMessage(chatId, messageTopic, replyTo, null, null, content), ::reportError)
    }

    private fun add(message: TdApi.Message) {
        messages[message.id] = message
        items.remove(message.id)
        if (message.containsUnreadMention) mentions.add(message.id)
        if (message.selfDestructIn > 0) secretEnds[message.id] = endOf(message.selfDestructIn)
        fileStore.put(*message.content.files())
    }

    private fun endOf(seconds: Double): Long = System.currentTimeMillis() + (seconds * 1000).toLong()

    // Il testo o la didascalia di un messaggio, con i formati che si possono cambiare scrivendo.
    fun editableText(messageId: Long): StyledText? {
        val content = synchronized(this) { messages[messageId]?.content } ?: return null
        return content.editableText()?.let { StyledText(it.text, joinStyles(it.styles().filter { span -> span.kind in WritableStyles })) }
    }

    // I link e gli altri formati messi da chi ha scritto restano sulle parole che non cambiano.
    fun edit(messageId: Long, text: StyledText) {
        val original = synchronized(this) { messages[messageId]?.content } as? TdApi.MessageText
        val content = TdApi.InputMessageText(text.replacing(original?.text), original?.linkPreviewOptions, false)
        client().send(TdApi.EditMessageText(chatId, messageId, null, content), ::reportError)
    }

    // Cambia la didascalia di foto, video, GIF, file, audio e vocali.
    fun editCaption(messageId: Long, caption: StyledText) {
        val content = synchronized(this) { messages[messageId]?.content }
        client().send(TdApi.EditMessageCaption(chatId, messageId, null, caption.replacing(content?.editableText()), content.captionAbove()), ::reportError)
    }

    // Sostituisce la foto o il video di un messaggio inviato; caption null lascia la sua didascalia.
    // Torna quando il file nuovo è arrivato a Telegram.
    suspend fun replaceMedia(messageId: Long, item: AlbumItem, caption: StyledText?) {
        try {
            val old = synchronized(this) { messages[messageId]?.content }
                ?: client().query(TdApi.GetMessage(chatId, messageId)).content
            val text = caption?.replacing(old.editableText()) ?: old.editableText() ?: StyledText("").formatted()
            val content = when (item.kind) {
                AlbumItemKind.Photo -> photoContent(item.path, item.width, item.height, StyledText("")).also {
                    it.caption = text
                    it.showCaptionAboveMedia = old.captionAbove()
                    it.hasSpoiler = (old as? TdApi.MessagePhoto)?.hasSpoiler == true
                }
                AlbumItemKind.Video -> videoContent(item.path, item.width, item.height, item.duration, StyledText("")).also {
                    it.caption = text
                    it.showCaptionAboveMedia = old.captionAbove()
                    it.hasSpoiler = (old as? TdApi.MessageVideo)?.hasSpoiler == true
                }
                AlbumItemKind.Document -> return
            }
            client().query(TdApi.EditMessageMedia(chatId, messageId, null, content))
        } catch (e: TelegramException) {
            synchronized(this) {
                error = e.message
                publish()
            }
        }
    }

    private fun TdApi.MessageContent?.captionAbove() = when (this) {
        is TdApi.MessagePhoto -> showCaptionAboveMedia
        is TdApi.MessageVideo -> showCaptionAboveMedia
        is TdApi.MessageAnimation -> showCaptionAboveMedia
        else -> false
    }

    // Riprova a inviare i messaggi non partiti: Telegram toglie quelli vecchi e li rimanda in fondo alla chat.
    fun resend(messageIds: List<Long>) {
        jumpToLatest()
        client().send(TdApi.ResendMessages(chatId, messageIds.sorted().toLongArray(), null, 0), ::reportError)
    }

    // forAll: elimina anche per gli altri partecipanti, se Telegram lo permette. Più id: un album intero.
    fun delete(messageIds: List<Long>, forAll: Boolean) {
        client().send(TdApi.DeleteMessages(chatId, messageIds.toLongArray(), forAll), ::reportError)
    }

    // Per un album: le azioni sono quelle del messaggio principale, ma si elimina o si inoltra
    // solo se Telegram lo permette per tutte le foto.
    suspend fun actions(messageId: Long, album: List<Long>): MessageActions {
        val main = actions(messageId)
        val all = album.filter { it != messageId }.map { actions(it) } + main
        return main.copy(
            canDeleteForSelf = all.all { it.canDeleteForSelf },
            canDeleteForAll = all.all { it.canDeleteForAll },
            canForward = all.all { it.canForward },
        )
    }

    // Cosa si può fare con un messaggio: lo decide Telegram (tempo per modificare, permessi...).
    suspend fun actions(messageId: Long): MessageActions {
        val p = client().query(TdApi.GetMessageProperties(chatId, messageId))
        return MessageActions(
            canReply = p.canBeReplied,
            canEdit = p.canBeEdited,
            canDeleteForSelf = p.canBeDeletedOnlyForSelf,
            canDeleteForAll = p.canBeDeletedForAllUsers,
            canGetReadDate = p.canGetReadDate,
            canGetViewers = p.canGetViewers,
            canForward = p.canBeForwarded,
            canPin = p.canBePinned,
            canCopy = p.canBeSaved,
        ).let {
            if (secret) it.copy(canEdit = false, canGetReadDate = false, canGetViewers = false, canForward = false, canPin = false, canCopy = false) else it
        }
    }

    // Un articolo lungo arriva in chat solo con l'inizio: qui si chiede tutto.
    suspend fun fullArticle(messageId: Long): Article {
        val rich = client().query(TdApi.GetFullRichMessage(chatId, messageId))
        fileStore.put(*rich.files().toTypedArray())
        return rich.toArticle()
    }

    suspend fun canSave(messageId: Long): Boolean = !secret && client().canSave(chatId, messageId)

    // Le emoji con cui si può reagire a un messaggio, nell'ordine di Telegram.
    suspend fun availableReactions(messageId: Long): List<String> {
        val started = System.currentTimeMillis()
        Diag.log("Reazioni: richiedo le emoji permesse per il messaggio $messageId di $chatId")
        val result = withTimeoutOrNull(4000) { client().query(TdApi.GetMessageAvailableReactions(chatId, messageId, 8)) }
        if (result == null) {
            Diag.log("Reazioni: Telegram non ha risposto in 4 secondi")
            return emptyList()
        }
        val emojis = (result.topReactions.toList() + result.recentReactions + result.popularReactions)
            .filter { !it.needsPremium }
            .mapNotNull { (it.type as? TdApi.ReactionTypeEmoji)?.emoji }
            .distinct()
        Diag.log("Reazioni: ${emojis.size} emoji permesse, ricevute in ${System.currentTimeMillis() - started} ms")
        // Le prime sono le più usate; un elenco di decine di righe blocca il disegno del menu.
        // 👀 c'è sempre, se la chat la permette,
        // e si scambia il posto con 👎: 👀 dove Telegram mette 👎, e 👎 in fondo.
        val eyes = "👀"
        if (eyes !in emojis) return emojis.take(8)
        val row = (emojis.filter { it != eyes }.take(7) + eyes).toMutableList()
        val thumbsDown = row.indexOf("👎")
        if (thumbsDown >= 0) {
            row[row.lastIndex] = row[thumbsDown]
            row[thumbsDown] = eyes
        }
        return row
    }

    // Aggiunge o toglie la propria reazione; il numero si aggiorna da solo con l'update di TDLib.
    fun react(messageId: Long, emoji: String, add: Boolean) {
        val type = TdApi.ReactionTypeEmoji(emoji)
        val request = if (add) {
            TdApi.AddMessageReaction(chatId, messageId, type, false, true)
        } else {
            TdApi.RemoveMessageReaction(chatId, messageId, type)
        }
        client().send(request, ::reportError)
    }

    private fun TdApi.Message.reactionItems(): List<ReactionItem> =
        interactionInfo?.reactions?.reactions.orEmpty().map { r ->
            when (val type = r.type) {
                is TdApi.ReactionTypeEmoji -> ReactionItem(type.emoji, r.totalCount, r.isChosen)
                is TdApi.ReactionTypePaid -> ReactionItem("⭐", r.totalCount, r.isChosen, canToggle = false)
                is TdApi.ReactionTypeCustomEmoji ->
                    ReactionItem("◆", r.totalCount, r.isChosen, canToggle = false, customId = type.customEmojiId)
                else -> ReactionItem("◆", r.totalCount, r.isChosen, canToggle = false)
            }
        }

    private fun reportError(result: TdApi.Object) {
        if (result is TdApi.Error) {
            synchronized(this) {
                error = result.message
                publish()
            }
        }
    }

    @Synchronized
    fun close() {
        if (closed) return
        closed = true
        pinned.close()
        client().send(TdApi.CloseChat(chatId)) {}
        onClosed(this)
    }

    @Synchronized
    internal fun handle(update: TdApi.Object) {
        when (update) {
            is TdApi.UpdateNewMessage -> {
                if (!belongs(update.message)) return
                if (topicId != null) topicLastId = maxOf(topicLastId, update.message.id)
                // Senza i messaggi più recenti caricati, aggiungerlo lascerebbe un buco.
                // Se però l'ho appena inviato io da qui, si torna in fondo per farlo vedere.
                if (update.message.isOutgoing && update.message.sendingState != null) jumpToLatest()
                if (reachedEnd) add(update.message)
                // In una chat appena avviata con un bot non c'era ancora niente da vedere.
                if (viewedIds.isNotEmpty() || bot != null) arrivedWhileOpen.add(update.message.id)
                // Chi ha appena mandato un messaggio non sta più scrivendo.
                typing.remove(update.message.senderId.key())
                error = null
            }
            is TdApi.UpdateMessageSendSucceeded -> {
                if (!belongs(update.message)) return
                if (topicId != null) topicLastId = maxOf(topicLastId, update.message.id)
                if (messages.remove(update.oldMessageId) != null) add(update.message)
            }
            is TdApi.UpdateMessageSendFailed -> {
                if (!belongs(update.message)) return
                messages.remove(update.oldMessageId)
                add(update.message)
                error = update.error.message
            }
            is TdApi.UpdateMessageContent -> {
                if (update.chatId != chatId) return
                messages[update.messageId]?.content = update.newContent
                items.remove(update.messageId)
                fileStore.put(*update.newContent.files())
            }
            is TdApi.UpdateMessageContentOpened -> {
                if (update.chatId != chatId) return
                val timer = messages[update.messageId]?.selfDestructType as? TdApi.MessageSelfDestructTypeTimer ?: return
                secretEnds.getOrPut(update.messageId) { endOf(timer.selfDestructTime.toDouble()) }
                items.remove(update.messageId)
            }
            is TdApi.UpdateMessageInteractionInfo -> {
                if (update.chatId != chatId) return
                messages[update.messageId]?.interactionInfo = update.interactionInfo
                items.remove(update.messageId)
            }
            is TdApi.UpdateMessageUnreadReactions -> {
                if (update.chatId != chatId) return
                messages[update.messageId]?.unreadReactions = update.unreadReactions
                items.remove(update.messageId)
            }
            is TdApi.UpdateMessageMentionRead -> {
                if (update.chatId != chatId) return
                messages[update.messageId]?.containsUnreadMention = false
                items.remove(update.messageId)
                mentions.remove(update.messageId)
            }
            is TdApi.UpdateMessageEdited -> {
                if (update.chatId != chatId) return
                messages[update.messageId]?.apply {
                    editDate = update.editDate
                    replyMarkup = update.replyMarkup
                }
                items.remove(update.messageId)
            }
            is TdApi.UpdateDeleteMessages -> {
                if (update.chatId != chatId || !update.isPermanent) return
                update.messageIds.forEach {
                    messages.remove(it)
                    items.remove(it)
                    mentions.remove(it)
                }
            }
            is TdApi.UpdateChatReadInbox -> {
                if (update.chatId != chatId || topicId != null) return
                unread = update.unreadCount
            }
            is TdApi.UpdateChatReadOutbox -> {
                if (update.chatId != chatId || topicId != null) return
                lastReadOutboxId = update.lastReadOutboxMessageId
            }
            is TdApi.UpdateForumTopic -> {
                if (update.chatId != chatId || update.forumTopicId != topicId) return
                lastReadOutboxId = update.lastReadOutboxMessageId
                topicReadInboxId = update.lastReadInboxMessageId
                topicSettings = update.notificationSettings
            }
            is TdApi.UpdateChatAction -> {
                if (update.chatId != chatId) return
                if (topicId != null && (update.topicId as? TdApi.MessageTopicForum)?.forumTopicId != topicId) return
                val key = update.senderId.key()
                if (update.action is TdApi.ChatActionCancel) typing.remove(key) else typing[key] = update.action
            }
            // È cambiato chi può scrivere: la barra compare o sparisce. Lo stato aggiornato ce l'ha già ChatStore.
            is TdApi.UpdateChatPermissions -> if (update.chatId != chatId) return
            is TdApi.UpdateChatHasProtectedContent -> if (update.chatId != chatId) return
            is TdApi.UpdateSupergroup -> {
                if ((store.chat(chatId)?.type as? TdApi.ChatTypeSupergroup)?.supergroupId != update.supergroup.id) return
            }
            // L'altra persona si è collegata, o ha chiuso la chat. Vale anche per la chat normale, che dice se ce n'è una segreta.
            is TdApi.UpdateSecretChat -> if (update.secretChat.userId != privateUserId) return
            is TdApi.UpdateBasicGroup -> {
                if ((store.chat(chatId)?.type as? TdApi.ChatTypeBasicGroup)?.basicGroupId != update.basicGroup.id) return
            }
            is TdApi.UpdateChatReplyMarkup -> {
                if (update.chatId != chatId) return
                keyboardUpdated = true
                setKeyboard(update.replyMarkupMessage)
            }
            is TdApi.UpdateUserFullInfo -> {
                if (update.userId != privateUserId) return
                setBotInfo(update.userFullInfo.botInfo)
            }
            is TdApi.UpdateUserStatus -> {
                if (update.userId != privateUserId || bot != null) return
                presence = update.status.toPresence()
            }
            else -> return
        }
        publish()
    }

    // Segna come letti solo i messaggi comparsi sullo schermo, come le app ufficiali:
    // uscendo a metà, quelli più in basso restano da leggere.
    @Synchronized
    fun viewed(ids: Collection<Long>) {
        onSeen(ids.filter { it in messages })
        // Le reazioni ai propri messaggi si segnano viste quando il messaggio compare sullo schermo.
        val withReactions = ids.filter { id -> messages[id]?.let { it.isOutgoing && it.unreadReactions.isNotEmpty() } == true }
        if (withReactions.isNotEmpty()) {
            val reactionSource = if (topicId != null) TdApi.MessageSourceForumTopicHistory() else null
            client().send(TdApi.ViewMessages(chatId, withReactions.toLongArray(), reactionSource, true)) {}
        }
        val fresh = ids.filter { id -> id !in viewedIds && messages[id]?.isOutgoing == false }.toMutableList()
        // In fondo alla chat, se Telegram conta ancora dei non letti, si segna letto anche
        // l'ultimo messaggio noto, pure se è proprio o se TDLib non l'ha dato nella cronologia:
        // altrimenti quel "non letto" non sparisce mai.
        val last = maxOf(if (topicId != null) topicLastId else store.chat(chatId)?.lastMessage?.id ?: 0, messages.lastKeyOrZero())
        if (reachedEnd && openedUnread > 0 && messages.isNotEmpty() && messages.lastKey() in ids &&
            last > openedReadInboxId && last !in viewedIds && last !in fresh
        ) {
            Diag.log("Segno letto anche l'ultimo messaggio $last di $chatId (ultimo caricato ${messages.lastKey()})")
            viewedIds.add(last)
            fresh.add(last)
        }
        if (fresh.isEmpty()) return
        viewedIds.addAll(fresh)
        val source = if (topicId != null) TdApi.MessageSourceForumTopicHistory() else null
        client().send(TdApi.ViewMessages(chatId, fresh.toLongArray(), source, true)) {}
    }

    private fun publish() = publisher.request()

    private fun publishNow() {
        val chat = store.chat(chatId)
        val kind = chat?.let(store::kindOf) ?: ChatKind.Private
        _state.value = ConversationState(
            title = when {
                topic != null -> topic.info.name
                kind == ChatKind.Saved -> TdLabels.savedMessages
                else -> chat?.title.orEmpty()
            },
            parentTitle = if (topic != null) chat?.title else null,
            topicMuted = topicSettings?.let { if (it.useDefaultMuteFor) store.isMuted(chatId) else it.muteFor > 0 } ?: false,
            topicClosed = topic?.info?.isClosed == true,
            kind = kind,
            presence = presence,
            messages = messages.descendingMap().values.map { message -> items.getOrPut(message.id) { message.toItem(kind) } },
            lastReadOutboxId = lastReadOutboxId,
            firstUnreadId = firstUnreadId(),
            focusId = focusId,
            unreadAtOpen = openedUnread,
            unread = if (topicId != null) topicUnread() else unread,
            openReady = !loading && (messages.isNotEmpty() && reachedLastRead() || reachedStart),
            mentionIds = mentions.toList(),
            typing = typing.map { (key, action) ->
                Typing(if (kind == ChatKind.Private) null else store.userName(key) ?: store.chat(key)?.title, action.toTyping())
            },
            protectedContent = secret || chat?.hasProtectedContent == true,
            secret = store.secretState(chatId),
            canStartSecret = !secret && kind == ChatKind.Private && store.isPerson(privateUserId),
            secretChatId = if (secret || privateUserId == 0L) null else store.secretChatWith(privateUserId),
            canSend = (chat?.let(store::canPost) ?: true) && topic?.info?.isClosed != true,
            bot = if (topic == null) botState(chat?.lastMessage) else null,
            keyboard = keyboard,
            reachedStart = reachedStart,
            reachedEnd = reachedEnd,
            // Se Telegram ha già mandato l'avviso dell'ingresso, non se ne aggiunge un secondo.
            joinedDate = if (topic == null && messages.values.none { it.content.isJoin() }) store.channelJoinDate(chatId) else 0,
            error = error,
        )
    }

    // Negli argomenti TDLib non aggiorna il numero dei non letti: quelli dell'apertura meno
    // quelli già visti, o i caricati dopo l'ultimo letto se sono di più.
    private fun topicUnread(): Int {
        val seen = viewedIds.count { it > openedReadInboxId }
        val loaded = messages.tailMap(topicReadInboxId, false).values.count { !it.isOutgoing }
        return maxOf(openedUnread - seen, if (reachedEnd) loaded else 0, 0)
    }

    // Il più vecchio dei messaggi ricevuti dopo l'ultima lettura. Il numero dei non letti
    // non basta: nei canali Telegram lo aggiorna solo dopo l'apertura della chat.
    // Non contano quelli arrivati mentre la chat era già sullo schermo.
    private fun firstUnreadId(): Long =
        messages.tailMap(openedReadInboxId, false).values
            .firstOrNull { !it.isOutgoing && it.id !in arrivedWhileOpen }?.id ?: 0

    private fun TdApi.MessageContent.isJoin(): Boolean =
        this is TdApi.MessageChatAddMembers || this is TdApi.MessageChatJoinByLink || this is TdApi.MessageChatJoinByRequest

    private fun TdApi.Message.toItem(chatKind: ChatKind): MessageItem {
        val (kind, text) = store.describeMessage(this)
        return MessageItem(
            id = id,
            outgoing = isOutgoing,
            senderKey = senderId.key(),
            senderName = if (chatKind == ChatKind.Group && !isOutgoing) senderId.name() else null,
            senderPhoto = if (chatKind == ChatKind.Group && !isOutgoing) store.senderPhoto(senderId) else null,
            senderBot = chatKind == ChatKind.Group && !isOutgoing && store.isBotSender(senderId),
            forwarded = forwardInfo != null,
            forwardedFrom = forwardInfo?.origin?.authorName(),
            albumId = mediaAlbumId,
            kind = kind,
            text = text,
            caption = content.editableText()?.text.orEmpty(),
            date = date,
            edited = editDate > 0,
            sendState = when (sendingState) {
                is TdApi.MessageSendingStatePending -> SendState.Sending
                is TdApi.MessageSendingStateFailed -> SendState.Failed
                else -> SendState.Sent
            },
            canRetry = (sendingState as? TdApi.MessageSendingStateFailed)?.canRetry == true,
            reply = replyPreview(),
            reactions = reactionItems(),
            buttons = replyMarkup.inlineButtons(),
            attention = !isOutgoing && containsUnreadMention || isOutgoing && unreadReactions.isNotEmpty(),
            media = content.media(),
            secret = content.secretMedia(selfDestructType, secretEnds[id] ?: 0),
            videoNote = content.videoNote(),
            listenOnce = listenOnce(),
            timer = if (secret) (selfDestructType as? TdApi.MessageSelfDestructTypeTimer)?.selfDestructTime ?: 0 else 0,
            links = content.formattedText()?.links().orEmpty(),
            styles = content.formattedText()?.styles().orEmpty(),
            article = (content as? TdApi.MessageRichMessage)?.message?.toArticle(),
            preview = (content as? TdApi.MessageText)?.linkPreview?.let { p ->
                LinkPreviewInfo(p.url, p.siteName, p.title, p.description.text, p.photo()?.toMedia())
            },
        )
    }

    private fun TdApi.Message.replyPreview(): ReplyPreview? {
        val replyTo = replyTo as? TdApi.MessageReplyToMessage ?: return null
        // Si può rispondere anche a un messaggio di un'altra chat: allora Telegram ne manda autore e allegato.
        val source = replyTo.chatId.takeIf { it != 0L } ?: chatId
        val key = source to replyTo.messageId
        val original = (if (source == chatId) messages[replyTo.messageId] else null) ?: repliedMessages[key]
        if (original == null && replyTo.messageId != 0L) requestReply(key)
        val quote = replyTo.quote?.text?.text
        val waiting = replyTo.messageId != 0L && key !in repliedMessages
        val (kind, originalText) = original?.let(store::describeMessage)
            ?: replyTo.content?.describe()
            ?: (ContentKind.Text to if (waiting) "…" else TdLabels.unavailable)
        val sender = when {
            original == null -> replyTo.origin?.authorName().orEmpty()
            original.isOutgoing -> TdLabels.you
            else -> original.senderId.name() ?: ""
        }
        val text = if (!quote.isNullOrBlank()) quote else originalText
        val target = if (source == chatId && (waiting || original != null)) replyTo.messageId else 0L
        return ReplyPreview(sender, kind, text.replace('\n', ' '), target)
    }

    // Il messaggio citato può essere più vecchio di quelli caricati: lo si chiede a TDLib.
    private fun requestReply(key: Pair<Long, Long>) {
        if (!requestedReplies.add(key)) return
        client().send(TdApi.GetMessage(key.first, key.second)) { result ->
            synchronized(this) {
                repliedMessages[key] = result as? TdApi.Message
                // I fumetti che citano questo messaggio ora possono mostrarne l'anteprima.
                messages.values
                    .filter { (it.replyTo as? TdApi.MessageReplyToMessage)?.messageId == key.second }
                    .forEach { items.remove(it.id) }
                publish()
            }
        }
    }

    private fun TdApi.MessageSender.key(): Long = when (this) {
        is TdApi.MessageSenderUser -> userId
        is TdApi.MessageSenderChat -> chatId
        else -> 0L
    }

    // Chi ha scritto il messaggio prima che venisse inoltrato; null se non si sa o è nascosto.
    private fun TdApi.MessageOrigin.authorName(): String? = when (this) {
        is TdApi.MessageOriginUser -> store.userName(senderUserId)
        is TdApi.MessageOriginHiddenUser -> senderName
        is TdApi.MessageOriginChat -> store.chat(senderChatId)?.title
        is TdApi.MessageOriginChannel -> store.chat(chatId)?.title
        else -> null
    }?.takeIf { it.isNotBlank() }

    private fun TdApi.MessageSender.name(): String? = when (this) {
        is TdApi.MessageSenderUser -> store.userName(userId)
        is TdApi.MessageSenderChat -> store.chat(chatId)?.title
        else -> null
    }
}

// Il testo con le sue parti speciali: per i messaggi è il testo, per i file la didascalia.
// Quello che si può riscrivere di un messaggio: il testo o la didascalia, anche di un audio.
private fun TdApi.MessageContent.editableText(): TdApi.FormattedText? =
    when (this) {
        is TdApi.MessageAudio -> caption
        // Gli articoli si leggono soltanto.
        is TdApi.MessageRichMessage -> null
        else -> formattedText()
    }

internal fun TdApi.MessageContent.formattedText(): TdApi.FormattedText? = when (this) {
    is TdApi.MessageText -> text
    is TdApi.MessagePhoto -> caption
    is TdApi.MessageVideo -> caption
    is TdApi.MessageDocument -> caption
    is TdApi.MessageAnimation -> caption
    is TdApi.MessageVoiceNote -> caption
    is TdApi.MessageRichMessage -> message.plainText()
    else -> null
}

internal fun TdApi.FormattedText.links(): List<TextLink> = entities.mapNotNull { entity ->
    val start = entity.offset
    val end = entity.offset + entity.length
    if (start < 0 || end > text.length || start >= end) return@mapNotNull null
    val part = text.substring(start, end)
    when (val type = entity.type) {
        is TdApi.TextEntityTypeUrl -> TextLink(start, end, LinkKind.Url, part)
        is TdApi.TextEntityTypeTextUrl -> {
            val url = type.url.orEmpty()
            when {
                url.startsWith("mailto:", true) -> TextLink(start, end, LinkKind.Email, url.substring(7))
                url.startsWith("tel:", true) -> TextLink(start, end, LinkKind.Phone, url.substring(4))
                else -> TextLink(start, end, LinkKind.Url, type.url)
            }
        }
        is TdApi.TextEntityTypeMention -> TextLink(start, end, LinkKind.Mention, part)
        is TdApi.TextEntityTypeMentionName -> TextLink(start, end, LinkKind.Mention, part, type.userId)
        is TdApi.TextEntityTypeHashtag -> TextLink(start, end, LinkKind.Hashtag, part)
        is TdApi.TextEntityTypeEmailAddress -> TextLink(start, end, LinkKind.Email, part)
        is TdApi.TextEntityTypePhoneNumber -> TextLink(start, end, LinkKind.Phone, part)
        else -> null
    }
}

internal fun TdApi.FormattedText.styles(): List<TextStyleSpan> = entities.mapNotNull { entity ->
    val start = entity.offset
    val end = entity.offset + entity.length
    if (start < 0 || end > text.length || start >= end) return@mapNotNull null
    val type = entity.type
    if (type is TdApi.TextEntityTypeCustomEmoji) return@mapNotNull TextStyleSpan(start, end, StyleKind.CustomEmoji, type.customEmojiId)
    val kind = when (type) {
        is TdApi.TextEntityTypeBold -> StyleKind.Bold
        is TdApi.TextEntityTypeItalic -> StyleKind.Italic
        is TdApi.TextEntityTypeUnderline -> StyleKind.Underline
        is TdApi.TextEntityTypeStrikethrough -> StyleKind.Strike
        is TdApi.TextEntityTypeSpoiler -> StyleKind.Spoiler
        is TdApi.TextEntityTypeCode -> StyleKind.Code
        is TdApi.TextEntityTypePre, is TdApi.TextEntityTypePreCode -> StyleKind.Pre
        is TdApi.TextEntityTypeBlockQuote, is TdApi.TextEntityTypeExpandableBlockQuote -> StyleKind.Quote
        else -> null
    }
    kind?.let { TextStyleSpan(start, end, it) }
}

private fun TdApi.ChatAction.toTyping(): TypingAction = when (this) {
    is TdApi.ChatActionTyping -> TypingAction.Typing
    is TdApi.ChatActionRecordingVoiceNote, is TdApi.ChatActionUploadingVoiceNote -> TypingAction.Voice
    is TdApi.ChatActionRecordingVideo, is TdApi.ChatActionUploadingVideo,
    is TdApi.ChatActionRecordingVideoNote, is TdApi.ChatActionUploadingVideoNote -> TypingAction.Video
    is TdApi.ChatActionUploadingPhoto -> TypingAction.Photo
    is TdApi.ChatActionUploadingDocument -> TypingAction.File
    is TdApi.ChatActionChoosingSticker -> TypingAction.Sticker
    else -> TypingAction.Other
}

internal fun TdApi.UserStatus?.toPresence(): Presence = when (this) {
    is TdApi.UserStatusOnline -> Presence.Online
    is TdApi.UserStatusOffline -> Presence.LastSeen(wasOnline)
    is TdApi.UserStatusRecently -> Presence.Recently
    is TdApi.UserStatusLastWeek -> Presence.LastWeek
    is TdApi.UserStatusLastMonth -> Presence.LastMonth
    else -> Presence.Unknown
}

private fun java.util.SortedMap<Long, *>.lastKeyOrZero(): Long = if (isEmpty()) 0 else lastKey()

// Come sopra, ma riconosce i bot.
internal fun TdApi.User.presence(): Presence = if (type is TdApi.UserTypeBot) Presence.Bot else status.toPresence()
