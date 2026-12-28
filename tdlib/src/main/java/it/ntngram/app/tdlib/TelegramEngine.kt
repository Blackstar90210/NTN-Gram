package it.ntngram.app.tdlib

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import it.ntngram.app.tdlib.searchInChat as findInChat

data class TelegramConfig(
    val apiId: Int,
    val apiHash: String,
    val dataDir: File,
    val languageCode: String,
    val deviceModel: String,
    val systemVersion: String,
    val appVersion: String,
    // Dove sta la chiave che cifra il database; null = database in chiaro (solo per le prove).
    val keys: DatabaseKeys? = null,
    // Dopo l'uscita, quando TDLib si è chiusa: l'app cancella i file rimasti. Risponde vero se deve ripartirne
    // un'altra, pronta per un nuovo accesso; falso se l'account è stato tolto e questo collegamento è finito.
    val onLoggedOut: (() -> Boolean)? = null,
    // I percorsi dei file di un messaggio arrivato a Telegram: le copie fatte per l'invio non servono più.
    val onFilesSent: ((List<String>) -> Unit)? = null,
    // Dove tenere le liste degli argomenti; null = solo in memoria.
    val topics: TopicStorage? = null,
    // Se questo telefono può avere chat segrete. Con il sì, TDLib accetta da sola quelle aperte dagli altri.
    // Si legge a ogni avvio di TDLib: per cambiarlo c'è restart().
    val secretChats: () -> Boolean = { false },
    // Il numero con cui Telegram indica questo account nei push: serve quando gli account sono più di uno.
    val onPushReceiver: ((Long) -> Unit)? = null,
)

// La chiave del database di TDLib, custodita dal telefono (Android Keystore, vedi l'app).
// Passaggi: None (nessuna chiave) → Pending (chiave creata, database ancora in chiaro) → Active (database cifrato).
interface DatabaseKeys {
    enum class State { None, Pending, Active }

    fun state(): State

    // La chiave di 32 byte; se non c'è ancora la crea e la mette in attesa (Pending).
    fun key(): ByteArray

    // TDLib ha cifrato il database con la chiave.
    fun activate()
}

// Cosa è successo alle notifiche push di Firebase: serve a capire dove si fermano.
data class PushStatus(
    val hasToken: Boolean = false,
    val registered: Boolean = false,
    val lastPush: Long = 0,
    val pushCount: Int = 0,
    // Quanto è passato tra l'invio del push da parte di Google e il suo arrivo, in millisecondi.
    val lastDelayMs: Long = 0,
    val error: String? = null,
)

enum class Connection { Unknown, WaitingForNetwork, Connecting, Updating, Ready }

// Dove arriva il codice di accesso.
enum class CodeDelivery { TelegramApp, Sms, Call, Other }

sealed interface Authorization {
    data object Starting : Authorization
    data object WaitPhoneNumber : Authorization
    data class WaitCode(val phoneNumber: String, val delivery: CodeDelivery, val length: Int) : Authorization
    data class WaitPassword(val hint: String) : Authorization
    data object WaitEmail : Authorization
    data object WaitRegistration : Authorization
    data object WaitOtherDevice : Authorization
    data object Ready : Authorization
    data object LoggingOut : Authorization
    data object Closed : Authorization
    data object Other : Authorization
}

data class Account(val firstName: String, val lastName: String, val username: String?, val phoneNumber: String, val photo: AvatarPhoto? = null, val userId: Long = 0L)

data class TelegramStatus(
    val tdlibVersion: String? = null,
    val connection: Connection = Connection.Unknown,
    val authorization: Authorization = Authorization.Starting,
    val account: Account? = null,
    val error: String? = null,
)

// Errore restituito da TDLib, per esempio PHONE_CODE_INVALID.
class TelegramException(val code: Int, override val message: String) : Exception(message)

// L'unico punto che parla con TDLib: il resto dell'app vede solo TelegramStatus,
// mai le classi di TdApi. TDLib chiama onUpdate dal suo thread, quindi lo stato
// passa da uno StateFlow, che l'interfaccia legge senza bloccarsi.
class TelegramEngine(private val config: TelegramConfig) {

    private val _status = MutableStateFlow(TelegramStatus())
    val status: StateFlow<TelegramStatus> = _status.asStateFlow()

    private val chatStore = ChatStore()

    // La lista chat principale, già ordinata come nelle app ufficiali.
    val chats: StateFlow<List<ChatSummary>> = chatStore.list

    // Le chat archiviate, nello stesso ordine.
    val archivedChats: StateFlow<List<ChatSummary>> = chatStore.archive

    // La sezione "Gestiti" (vedi Managed.kt): canali e gruppi seguono gli aggiornamenti, i bot si chiedono a Telegram.
    val managedChats: StateFlow<List<Managed>> = chatStore.managed
    private val _ownedBots = MutableStateFlow<List<Managed>?>(null)
    val ownedBots: StateFlow<List<Managed>?> = _ownedBots.asStateFlow()

    // Aggiorna i bot e il numero di persone. Senza rete resta quello che c'era.
    suspend fun refreshManaged() {
        runCatching { client.ownedBots() }.onSuccess { _ownedBots.value = it }
        chatStore.managedSupergroups().forEach { id ->
            runCatching { client.query(TdApi.GetSupergroupFullInfo(id)) }.onSuccess { chatStore.setPeople(id, it.memberCount) }
        }
    }

    suspend fun createGroup(title: String, userIds: List<Long>, photoPath: String?): Created = client.createGroup(title, userIds, photoPath)

    suspend fun createChannel(title: String, description: String, photoPath: String?, address: String?): Created =
        client.createChannel(title, description, photoPath, address)

    // Un gruppo piccolo si controlla come una chat ancora da creare: diventa pubblico passando a supergruppo.
    suspend fun checkAddress(chatId: Long, address: String): AddressCheck =
        client.checkAddress(if (chatStore.isBasicGroup(chatId)) 0L else chatId, address)

    suspend fun managedInfo(chatId: Long): ManagedInfo = client.managedInfo(chatId)

    suspend fun saveManaged(old: ManagedInfo, title: String, description: String, photoPath: String?) =
        client.saveManaged(old, title, description, photoPath)

    suspend fun asSupergroup(chatId: Long): Long = client.asSupergroup(chatId)

    suspend fun setAddress(chatId: Long, address: String) = client.setAddress(chatId, address)

    suspend fun setSignMessages(chatId: Long, sign: Boolean) = client.setSignMessages(chatId, sign)

    suspend fun newInviteLink(chatId: Long): String = client.newInviteLink(chatId)

    suspend fun joinRequests(chatId: Long): List<JoinRequest> = client.joinRequests(chatId)

    suspend fun answerJoinRequest(chatId: Long, userId: Long, accept: Boolean) = client.answerJoinRequest(chatId, userId, accept)

    suspend fun managedPeople(chatId: Long, search: String): List<Member> = client.managedPeople(chatId, search)

    suspend fun blockedPeople(chatId: Long): List<Member> = client.blockedPeople(chatId)

    suspend fun addPeople(chatId: Long, userIds: List<Long>): Int = client.addPeople(chatId, userIds)

    suspend fun removePerson(chatId: Long, userId: Long) = client.removePerson(chatId, userId)

    suspend fun unblockPerson(chatId: Long, userId: Long) = client.unblockPerson(chatId, userId)

    suspend fun personRights(chatId: Long, userId: Long): PersonRights = client.personRights(chatId, userId)

    suspend fun saveAdmin(chatId: Long, userId: Long, chosen: Set<AdminRight>, shown: Collection<AdminRight>, moved: (Long) -> Unit) =
        client.saveAdmin(chatId, userId, chosen, shown, moved)

    suspend fun removeAdmin(chatId: Long, userId: Long) = client.removeAdmin(chatId, userId)

    suspend fun saveMemberPermissions(chatId: Long, chosen: Set<MemberPermission>) = client.saveMemberPermissions(chatId, chosen)

    suspend fun deleteForEveryone(chatId: Long) = client.deleteForEveryone(chatId)

    suspend fun leaveManaged(chatId: Long) = client.leave(chatId)

    val reactionEmoji: List<String> get() = chatStore.reactionEmoji

    suspend fun saveReactions(chatId: Long, reactions: ChatReactions) = client.saveReactions(chatId, reactions)

    suspend fun setProtected(chatId: Long, on: Boolean) = client.setProtected(chatId, on)

    suspend fun setSlowMode(chatId: Long, seconds: Int, moved: (Long) -> Unit) = client.setSlowMode(chatId, seconds, moved)

    suspend fun setOldMessages(chatId: Long, visible: Boolean, moved: (Long) -> Unit) = client.setOldMessages(chatId, visible, moved)

    suspend fun setTopics(chatId: Long, on: Boolean, moved: (Long) -> Unit) = client.setTopics(chatId, on, moved)

    suspend fun setApproves(chatId: Long, on: Boolean) = client.setApproves(chatId, on)

    suspend fun commentsGroups(current: Long): List<CommentsGroup> = client.commentsGroups(current)

    suspend fun setCommentsGroup(channelId: Long, groupId: Long) = client.setCommentsGroup(channelId, groupId)

    suspend fun inviteLinks(chatId: Long): List<InviteLink> = client.inviteLinks(chatId)

    suspend fun saveInviteLink(chatId: Long, link: String, name: String, expires: Int, limit: Int, approval: Boolean) =
        client.saveInviteLink(chatId, link, name, expires, limit, approval)

    suspend fun revokeInviteLink(chatId: Long, link: String) = client.revokeInviteLink(chatId, link)

    suspend fun managedEvents(chatId: Long, filter: EventFilter, from: Long): List<ManagedEvent> = client.managedEvents(chatId, filter, from)

    suspend fun botInfo(userId: Long): BotInfo = client.botInfo(userId)

    suspend fun saveBot(old: BotInfo, name: String, description: String, photoPath: String?) = client.saveBot(old, name, description, photoPath)

    suspend fun setBotJoinsGroups(userId: Long, on: Boolean) = client.setBotJoinsGroups(userId, on)

    suspend fun setBotReadsAll(userId: Long, on: Boolean) = client.setBotReadsAll(userId, on)

    fun chatAction(chatId: Long, action: ChatAction, readUpTo: Long? = null) = runChatAction(client, chatStore, chatId, action, readUpTo)

    fun lastMessageId(chatId: Long): Long? = chatStore.chat(chatId)?.lastMessage?.id

    // Il nuovo ordine delle chat fissate, dalla prima all'ultima: della lista principale o dell'Archivio.
    fun reorderPinned(chatIds: List<Long>, archive: Boolean = false) {
        Diag.log("Riordino fissate: ${chatIds.size} chat${if (archive) " (archivio)" else ""}")
        val list = if (archive) TdApi.ChatListArchive() else TdApi.ChatListMain()
        client.send(TdApi.SetPinnedChats(list, chatIds.toLongArray())) {
            if (it is TdApi.Error) Diag.log("Riordino fissate non riuscito: ${it.code} ${it.message}")
        }
    }

    // Inoltra un messaggio (o tutto un album, che resta un album) in un'altra chat (nei forum, nell'argomento principale).
    // Torna il motivo dell'errore, oppure null se Telegram l'ha accettato.
    suspend fun forwardMessages(fromChatId: Long, messageIds: List<Long>, toChatId: Long): String? = try {
        val topic = if (chatStore.isForum(toChatId)) TdApi.MessageTopicForum(1) else null
        client.query(TdApi.ForwardMessages(toChatId, topic, fromChatId, messageIds.sorted().toLongArray(), null, false, false))
        null
    } catch (e: TelegramException) {
        Diag.log("Inoltro non riuscito: ${e.code}")
        e.message
    }

    // Le chat con cui si scrive di più, secondo Telegram, dalla più usata.
    suspend fun topChatIds(): List<Long> = try {
        client.query(TdApi.GetTopChats(TdApi.TopChatCategoryUsers(), 10)).chatIds.toList()
    } catch (e: TelegramException) {
        emptyList()
    }

    // Gli annunci di Telegram (vedi Sponsored.kt); quelli delle chat li carica Conversation.
    private val accents = AccentColors()
    val accentColors: StateFlow<Map<Int, AccentColor>> = accents.state

    // Gli annunci da mostrare guardando il video di un messaggio; null se non ce ne sono.
    suspend fun videoAds(chatId: Long, messageId: Long): VideoAds? =
        try {
            client.videoAds(chatId, messageId)
        } catch (e: TelegramException) {
            null
        }

    fun adViewed(ref: AdRef) = client.adViewed(ref)

    // media: toccata la foto o il video; fullscreen: dopo aver aperto il video a tutto schermo.
    fun adClicked(ref: AdRef, media: Boolean = false, fullscreen: Boolean = false) = client.adClicked(ref, media, fullscreen)

    suspend fun reportAd(ref: AdRef, option: ByteArray = ByteArray(0)): AdReport = client.reportAd(ref, option)

    private val fileStore = FileStore()
    private val outgoing = OutgoingFiles()

    // Le emoji personalizzate di messaggi e reazioni.
    val customEmojis = CustomEmojis({ client }, fileStore)

    private val notificationStore = NotificationStore(chatStore) { client }

    // Le notifiche dei messaggi da mostrare, per gruppo di notifiche di TDLib.
    val notifications: StateFlow<Map<Int, ChatNotifications>> = notificationStore.state

    // Quando una notifica viene scartata con uno swipe, TDLib non la ripropone.
    fun dismissNotifications(groupId: Int, maxNotificationId: Int) {
        client.send(TdApi.RemoveNotificationGroup(groupId, maxNotificationId)) {}
    }

    // "Segna come letto" dalla notifica: i messaggi risultano letti e la notifica sparisce.
    fun markNotificationRead(chatId: Long, topicId: Int, messageIds: LongArray, groupId: Int, maxNotificationId: Int, onDone: () -> Unit) {
        val source = if (topicId != 0) TdApi.MessageSourceForumTopicHistory() else null
        client.send(TdApi.ViewMessages(chatId, messageIds, source, true)) {
            client.send(TdApi.RemoveNotificationGroup(groupId, maxNotificationId)) { onDone() }
        }
    }

    // "Rispondi" dalla notifica: si invia il testo, poi i messaggi risultano letti. In un gruppo la
    // risposta cita l'ultimo messaggio (replyToId), in una chat privata no (replyToId 0).
    fun replyFromNotification(
        chatId: Long,
        topicId: Int,
        replyToId: Long,
        text: String,
        messageIds: LongArray,
        groupId: Int,
        maxNotificationId: Int,
        onDone: (Boolean) -> Unit,
    ) {
        val topic = if (topicId != 0) TdApi.MessageTopicForum(topicId) else null
        val replyTo = if (replyToId != 0L) TdApi.InputMessageReplyToMessage(replyToId, null, 0, "") else null
        val content = TdApi.InputMessageText(TdApi.FormattedText(text, emptyArray()), null, true)
        client.send(TdApi.SendMessage(chatId, topic, replyTo, null, null, content)) { result ->
            val sent = result is TdApi.Message
            if (!sent) {
                onDone(false)
                return@send
            }
            markNotificationRead(chatId, topicId, messageIds, groupId, maxNotificationId) { onDone(true) }
        }
    }

    // Le notifiche push di Firebase: il token del telefono si registra su Telegram, e ogni
    // push che arriva si passa a TDLib, che lo decifra e prepara le notifiche come sempre.
    private var pushToken: String? = null
    private var otherUsers = LongArray(0)
    private val pendingPushes = ArrayList<Pair<String, () -> Unit>>()
    // TDLib ha finito l'accesso e può ricevere push.
    private var pushReady = false

    private val _push = MutableStateFlow(PushStatus())
    val push: StateFlow<PushStatus> = _push.asStateFlow()

    // others: gli utenti degli altri account su questo telefono. Senza dirlo, Telegram manderebbe i push solo
    // all'ultimo account registrato.
    @Synchronized
    fun registerPush(token: String, others: LongArray = LongArray(0)) {
        if (token == pushToken && others.contentEquals(otherUsers)) return
        pushToken = token
        otherUsers = others
        _push.update { it.copy(hasToken = true, registered = false, error = null) }
        if (pushReady) sendPushRegistration()
    }

    // Il testo JSON dei dati del push, come li ha mandati il server. onDone parte quando TDLib
    // ha finito di elaborarlo, o ha rinunciato: chi riceve il push resta sveglio fino ad allora.
    @Synchronized
    fun processPush(payload: String, delayMs: Long = 0, onDone: () -> Unit = {}) {
        _push.update { it.copy(lastPush = System.currentTimeMillis(), pushCount = it.pushCount + 1, lastDelayMs = delayMs) }
        if (pushReady) {
            sendPush(payload, onDone)
        } else if (pendingPushes.size < 20) {
            // TDLib non è ancora pronta: il push aspetta l'accesso.
            pendingPushes.add(payload to onDone)
        } else {
            onDone()
        }
    }

    private fun sendPushRegistration() {
        val token = pushToken ?: return
        val request = TdApi.RegisterDevice(TdApi.DeviceTokenFirebaseCloudMessaging(token, true), otherUsers)
        client.send(request) { result ->
            if (result is TdApi.Error) {
                Diag.log("Registrazione push non riuscita: ${result.code} ${result.message}")
                _push.update { it.copy(error = "${result.code} ${result.message}") }
            } else {
                Diag.log("Registrazione push riuscita")
                (result as? TdApi.PushReceiverId)?.let { config.onPushReceiver?.invoke(it.id) }
                _push.update { it.copy(registered = true, error = null) }
            }
        }
    }

    private fun sendPush(payload: String, onDone: () -> Unit) {
        client.send(TdApi.ProcessPushNotification(payload)) { result ->
            if (result is TdApi.Error) {
                Diag.log("Push non elaborato: ${result.code} ${result.message}")
                _push.update { it.copy(error = "${result.code} ${result.message}") }
            } else {
                Diag.log("Push elaborato")
            }
            onDone()
        }
    }

    @Synchronized
    private fun onAuthorizationReady() {
        pushReady = true
        sendPushRegistration()
        pendingPushes.forEach { (payload, onDone) -> sendPush(payload, onDone) }
        pendingPushes.clear()
    }

    // Stato dei file di foto, video e documenti, per id del file.
    val files: StateFlow<Map<Int, LocalFileState>> = fileStore.state

    // Priorità da 1 a 32: più è alta, prima TDLib scarica il file.
    fun download(fileId: Int, priority: Int) {
        client.send(TdApi.DownloadFile(fileId, priority, 0, 0, false)) { result ->
            if (result is TdApi.File) fileStore.put(result)
        }
    }

    // La X del tasto di download: ferma lo scaricamento. Il file parziale non si mostra mai.
    fun cancelDownload(fileId: Int) {
        client.send(TdApi.CancelDownloadFile(fileId, false)) { result ->
            if (result is TdApi.Ok) client.send(TdApi.GetFile(fileId)) { file -> if (file is TdApi.File) fileStore.put(file) }
        }
    }

    // I messaggi con un file che sta ancora partendo.
    val outgoingFiles: StateFlow<List<OutgoingFile>> = outgoing.state

    // Annulla l'invio: il messaggio non ancora partito si toglie.
    fun cancelOutgoing(file: OutgoingFile) {
        client.send(TdApi.DeleteMessages(file.chatId, longArrayOf(file.messageId), true)) {}
    }

    private val topicCache = java.util.concurrent.ConcurrentHashMap<Long, List<TdApi.ForumTopic>>()
    private val savedTopics = java.util.concurrent.ConcurrentHashMap<Long, ByteArray>()

    // Tiene la lista in memoria e sul telefono. Arriva sempre dal thread di TDLib, quindi dopo "Esci"
    // nessuna scrittura in ritardo può rimetterla.
    private fun keepTopics(chatId: Long, topics: List<TdApi.ForumTopic>) {
        topicCache[chatId] = topics
        val storage = config.topics ?: return
        val data = SavedTopics.encode(topics, now())
        if (savedTopics.put(chatId, data)?.contentEquals(data) != true) storage.save(chatId, data)
    }

    private fun readTopics(chatId: Long): List<SavedTopic> =
        config.topics?.load(chatId)?.let { SavedTopics.decode(chatId, it, now()) }.orEmpty()

    private fun now() = System.currentTimeMillis() / 1000

    // Telegram non abbassa i numeri dei gruppi con argomenti quando si leggono gli argomenti,
    // e all'avvio li ridà vecchi: si chiedono gli argomenti e si usano le loro somme.
    private val forumCounter = Coalescer(400) {
        chatStore.forumsToCount().forEach { chatId ->
            client.send(TdApi.GetForumTopics(chatId, "", 0, false, false, 0, 0, 0, 100)) { result ->
                if (result !is TdApi.ForumTopics || result.topics.size >= 100) {
                    chatStore.useTelegramCounts(chatId)
                } else {
                    keepTopics(chatId, result.topics.toList())
                    val shown = result.topics.filter { !it.info.isHidden || it.info.isGeneral }
                    chatStore.setForumCounts(
                        chatId,
                        shown.sumOf { if (readUpToLast(it.lastMessage, it.lastReadInboxMessageId)) 0 else it.unreadCount },
                        shown.sumOf { it.unreadMentionCount },
                    )
                }
            }
        }
    }

    @Volatile
    private var client: Client

    init {
        Client.execute(TdApi.SetLogVerbosityLevel(1))
        client = createClient()
    }

    // Se TDLib può usare la rete. Con l'app in background si spegne: la connessione aperta fa
    // credere a Telegram che l'app sia attiva, e allora non manda più i push.
    @Volatile
    private var networkOn = true

    @Volatile
    private var shownOnline = true

    @Volatile
    private var restarting = false

    fun setNetwork(on: Boolean) {
        networkOn = on
        sendNetworkType()
    }

    private fun sendNetworkType() {
        val type = if (networkOn) TdApi.NetworkTypeOther() else TdApi.NetworkTypeNone()
        client.send(TdApi.SetNetworkType(type)) {}
    }

    // Solo l'account che si sta usando risulta in linea alle altre persone.
    fun setOnline(online: Boolean) {
        shownOnline = online
        sendOnline()
    }

    private fun sendOnline() {
        client.send(TdApi.SetOption("online", TdApi.OptionValueBoolean(shownOnline))) {}
    }

    // Chiude TDLib e la riapre sullo stesso database, per esempio per accendere o spegnere le chat segrete.
    // L'accesso resta: finisce quando l'account è di nuovo pronto.
    suspend fun restart() {
        val before = _status.value.authorization
        if (before != Authorization.Ready) return
        restarting = true
        _status.update { it.copy(authorization = Authorization.Starting) }
        client.send(TdApi.Close()) {}
        status.first { it.authorization == Authorization.Ready }
    }

    // L'account non serve più senza essere mai entrati: TDLib si chiude e onLoggedOut toglie i suoi file.
    fun discard() = client.send(TdApi.Close()) {}

    suspend fun setPhoneNumber(phoneNumber: String) {
        send(TdApi.SetAuthenticationPhoneNumber(phoneNumber, null))
    }

    suspend fun checkCode(code: String) {
        send(TdApi.CheckAuthenticationCode(code))
    }

    suspend fun checkPassword(password: String) {
        send(TdApi.CheckAuthenticationPassword(password))
    }

    suspend fun logOut() {
        send(TdApi.LogOut())
    }

    suspend fun search(query: String): SearchResults = searchAll(client, chatStore, query)

    // Altri risultati dopo i primi, scorrendo; offset è il "next" della pagina precedente.
    suspend fun searchMore(query: String, offset: String): MessagePage = searchMessagesPage(client, chatStore, query, offset)

    // La ricerca dentro una sola chat; from è il "next" della pagina precedente (null per la prima).
    suspend fun searchInChat(chatId: Long, query: String, from: String?): MessagePage =
        findInChat(client, chatStore, chatId, query, from?.toLongOrNull() ?: 0L)

    suspend fun storageUsage(): StorageUsage = client.storageUsage()

    suspend fun clearStorage(kinds: Collection<StorageKind>, keepBytes: Long = 0L, olderThanSeconds: Int = 0) =
        client.clearStorage(kinds, keepBytes, olderThanSeconds)

    suspend fun setAutoDownload(network: DownloadNetwork, level: Int) = client.setAutoDownload(network, level)

    suspend fun setAutoDownloadGrid(network: DownloadNetwork, audio: Boolean, images: Boolean, videoBytes: Long) =
        client.setAutoDownloadGrid(network, audio, images, videoBytes)

    suspend fun contacts(): List<Contact> = client.contacts()

    suspend fun privateChat(userId: Long): Long = client.privateChat(userId)

    // La chat di chi ha scritto un messaggio (MessageItem.senderKey): le persone hanno numeri positivi; canali e
    // gruppi, che possono scrivere a proprio nome, hanno già il numero della loro chat, sempre negativo.
    suspend fun senderChat(senderKey: Long): Long = if (senderKey > 0) client.privateChat(senderKey) else senderKey

    // Dove porta un link di Telegram (vedi LinkResolver.kt).
    suspend fun resolveLink(url: String): LinkTarget = client.resolveLink(url).also { target ->
        if (target is LinkTarget.Chat && target.botStart != null && chatStore.isBot(target.chatId)) {
            chatStore.setBotStart(target.chatId, target.botStart)
            // Il link può essere stato toccato proprio nella chat del bot.
            conversation?.takeIf { it.chatId == target.chatId }?.refresh()
        }
    }

    // Si esce dalla chat senza toccare "Avvia": il codice del link non serve più.
    fun forgetBotStart(chatId: Long) = chatStore.setBotStart(chatId, null)

    suspend fun joinInvite(link: String): Long = client.joinInvite(link)

    suspend fun publicChat(username: String): Long = client.publicChat(username.removePrefix("@"))

    // La chat con sé stessi, dove stanno i Messaggi salvati.
    suspend fun savedChatId(): Long = client.privateChat(client.query(TdApi.GetMe()).id)

    // Un nuovo appunto: un messaggio di testo nella chat con sé stessi.
    suspend fun saveNote(chatId: Long, text: String) {
        val content = TdApi.InputMessageText(TdApi.FormattedText(text, emptyArray()), null, true)
        client.query(TdApi.SendMessage(chatId, null, null, null, null, content))
    }

    // Elimina gli appunti scelti dai Messaggi salvati.
    suspend fun deleteNotes(chatId: Long, ids: List<Long>) {
        if (ids.isNotEmpty()) client.query(TdApi.DeleteMessages(chatId, ids.toLongArray(), false))
    }

    suspend fun blockedSenders(): List<BlockedSender> = client.blockedSenders()

    suspend fun unblock(sender: BlockedSender) = client.setSenderBlocked(sender.id, sender.isUser, false)

    suspend fun setChatBlocked(chatId: Long, blocked: Boolean) = client.setChatBlocked(chatId, blocked)

    // I contenuti della chat sono protetti: niente screenshot, copia e inoltro.
    fun hasProtectedContent(chatId: Long): Boolean = chatStore.chat(chatId)?.hasProtectedContent == true || chatStore.isSecret(chatId)

    fun isSecret(chatId: Long): Boolean = chatStore.isSecret(chatId)

    fun hasOpenSecretChats(): Boolean = chatStore.hasOpenSecretChats()

    // Apre una chat segreta con una persona, o ritrova quella già aperta.
    suspend fun createSecretChat(userId: Long): Long = chatStore.secretChatWith(userId) ?: client.createSecretChat(userId)

    // La persona di una chat privata, 0 se non è una chat privata.
    fun userOf(chatId: Long): Long = (chatStore.chat(chatId)?.type as? TdApi.ChatTypePrivate)?.userId ?: 0L

    // Chiude la chat segreta e ne cancella i messaggi da questo telefono.
    suspend fun closeSecretChat(chatId: Long) = client.closeSecretChat(chatStore, chatId)

    suspend fun chatProfile(chatId: Long): ChatProfile = client.chatProfile(chatStore, chatId)

    suspend fun chatCounts(chatId: Long): ChatCounts = client.chatCounts(chatId)

    suspend fun messageCount(chatId: Long): Int = client.messageCount(chatId)

    // Il vocale successivo della chat o dell'argomento (0 se non c'è), null se era l'ultimo.
    suspend fun nextVoice(chatId: Long, topicId: Int, messageId: Long): NextVoice? =
        client.voiceAfter(chatStore, fileStore, chatId, topicId, messageId)

    // Segna come ascoltato un vocale ricevuto, anche senza la sua chat aperta.
    fun markVoiceOpened(chatId: Long, messageId: Long) {
        client.send(TdApi.OpenMessageContent(chatId, messageId)) {}
    }

    suspend fun canSave(chatId: Long, messageId: Long): Boolean = !chatStore.isSecret(chatId) && client.canSave(chatId, messageId)

    suspend fun sharedMedia(chatId: Long, only: MediaFilter = MediaFilter.All, from: Long = 0L): SharedMediaPage =
        client.sharedMedia(fileStore, chatId, only = only, from = from)

    suspend fun sharedFiles(chatId: Long): SharedMediaPage = client.sharedMedia(fileStore, chatId, files = true)

    suspend fun sharedLinks(chatId: Long): List<SharedLink> = client.sharedLinks(chatId)

    suspend fun setAutoDelete(chatId: Long, seconds: Int) = client.setAutoDelete(chatId, seconds)

    suspend fun chatMute(chatId: Long): ChatMute = client.chatMute(chatId)

    suspend fun setChatMute(chatId: Long, seconds: Int?) = client.setChatMute(chatId, seconds)

    suspend fun categoryEnabled(kind: ChatKind): Boolean = client.categoryEnabled(kind)

    suspend fun setCategoryEnabled(kind: ChatKind, enabled: Boolean) = client.setCategoryEnabled(kind, enabled)

    suspend fun loadProfile(): Profile = client.loadProfile()

    suspend fun saveProfile(old: Profile, new: Profile) {
        try {
            client.saveProfile(old, new)
        } finally {
            // Anche se una parte non va a buon fine, le altre potrebbero essere già salvate.
            loadAccount()
        }
    }

    suspend fun privacy(item: PrivacyItem): Privacy = client.privacy(item)

    suspend fun setPrivacy(item: PrivacyItem, level: PrivacyLevel) = client.setPrivacy(item, level)

    suspend fun activeSessions(): List<ActiveSession> = client.activeSessions()

    suspend fun terminateSession(id: Long) {
        send(TdApi.TerminateSession(id))
    }

    suspend fun terminateOtherSessions() {
        send(TdApi.TerminateAllOtherSessions())
    }

    private fun createClient(): Client = Client.create({ onUpdate(it) }, null, null)

    private suspend fun <T : TdApi.Object> send(function: TdApi.Function<T>): T = client.query(function)

    @Volatile
    private var conversation: Conversation? = null

    // Apre una chat, o un argomento con topicId: TDLib manda gli aggiornamenti dei suoi
    // messaggi finché non la si chiude.
    fun openChat(chatId: Long, topicId: Int? = null, focusMessageId: Long = 0L): Conversation {
        conversation?.close()
        chatStore.keepBotStart(chatId)
        val topic = topicId?.let { id ->
            // Si tiene da parte: tornando dalla scheda la lista degli argomenti è già chiusa, e senza
            // l'argomento si aprirebbe tutto il gruppo.
            synchronized(preparedTopics) {
                topicList?.takeIf { it.chatId == chatId }?.topic(id)?.also { preparedTopics[chatId to id] = it }
                    ?: preparedTopics[chatId to id]
            }
        }
        val seen = { ids: Collection<Long> -> notificationStore.seen(chatId, topic?.info?.forumTopicId ?: 0, ids) }
        return Conversation(chatId, { client }, chatStore, fileStore, topic, focusMessageId, seen) { closed ->
            if (conversation === closed) conversation = null
        }.also { conversation = it }
    }

    @Volatile
    private var pinnedList: PinnedMessages? = null

    // I messaggi fissati senza aprire la chat, per la gestione. Finito, closePinned.
    fun openPinned(chatId: Long): PinnedMessages {
        pinnedList?.close()
        return PinnedMessages(chatId, null, { client }, chatStore).also { pinnedList = it }
    }

    fun closePinned(list: PinnedMessages) {
        list.close()
        if (pinnedList === list) pinnedList = null
    }

    @Volatile
    private var topicList: TopicList? = null

    // Gruppo diviso in argomenti: si apre prima la lista degli argomenti.
    fun isForum(chatId: Long): Boolean = chatStore.isForum(chatId)

    // Argomenti caricati senza aprire la lista, per aprirli da una notifica.
    private val preparedTopics = HashMap<Pair<Long, Int>, TdApi.ForumTopic>()

    // Carica l'argomento perché openChat possa aprirlo direttamente. Falso se non si trova.
    suspend fun prepareTopic(chatId: Long, topicId: Int): Boolean {
        val topic = runCatching { client.query(TdApi.GetForumTopic(chatId, topicId)) }.getOrNull() ?: return false
        synchronized(preparedTopics) { preparedTopics[chatId to topicId] = topic }
        return true
    }

    fun openTopics(chatId: Long): TopicList {
        topicList?.close()
        return TopicList(chatId, { client }, chatStore, topicCache[chatId], { readTopics(chatId) }, { keepTopics(chatId, it) }) { closed ->
            if (topicList === closed) topicList = null
        }.also { topicList = it }
    }

    suspend fun setTopicMute(chatId: Long, topicId: Int, seconds: Int?) = client.setTopicMute(chatId, topicId, seconds)

    // Da quali persone si notificano le reazioni ai propri messaggi: 0 nessuno, 1 contatti, 2 tutti; -1 se non si sa ancora.
    private var reactionSettings: TdApi.ReactionNotificationSettings? = null
    private val _reactionSource = MutableStateFlow(-1)
    val reactionSource: StateFlow<Int> = _reactionSource.asStateFlow()

    fun setReactionSource(value: Int) {
        val settings = reactionSettings ?: TdApi.ReactionNotificationSettings(
            TdApi.ReactionNotificationSourceContacts(),
            TdApi.ReactionNotificationSourceContacts(),
            TdApi.ReactionNotificationSourceContacts(),
            -1,
            true,
        )
        settings.messageReactionSource = when (value) {
            0 -> TdApi.ReactionNotificationSourceNone()
            1 -> TdApi.ReactionNotificationSourceContacts()
            else -> TdApi.ReactionNotificationSourceAll()
        }
        client.send(TdApi.SetReactionNotificationSettings(settings)) {}
        _reactionSource.value = value
    }

    private fun onUpdate(update: TdApi.Object) {
        if (update is TdApi.UpdateMessageSendSucceeded) {
            val paths = update.message.content.files().mapNotNull { it?.local?.path?.takeIf(String::isNotEmpty) }
            if (paths.isNotEmpty()) config.onFilesSent?.invoke(paths)
        }
        outgoing.handle(update)
        conversation?.handle(update)
        conversation?.pinned?.handle(update)
        pinnedList?.handle(update)
        topicList?.handle(update)
        if (chatStore.handle(update)) {
            if (update is TdApi.UpdateChatReadInbox || update is TdApi.UpdateChatUnreadMentionCount ||
                update is TdApi.UpdateNewChat || update is TdApi.UpdateSupergroup
            ) forumCounter.request()
            return
        }
        if (notificationStore.handle(update)) return
        when (update) {
            is TdApi.UpdateFile -> fileStore.put(update.file)
            is TdApi.UpdateAccentColors -> accents.set(update)
            is TdApi.UpdateReactionNotificationSettings -> {
                reactionSettings = update.notificationSettings
                _reactionSource.value = when (update.notificationSettings.messageReactionSource) {
                    is TdApi.ReactionNotificationSourceNone -> 0
                    is TdApi.ReactionNotificationSourceContacts -> 1
                    else -> 2
                }
            }
            is TdApi.UpdateAuthorizationState -> onAuthorizationState(update.authorizationState)
            is TdApi.UpdateConnectionState -> {
                Diag.log("TDLib: connessione ${update.state.toConnection()}")
                _status.update { it.copy(connection = update.state.toConnection()) }
            }
            is TdApi.UpdateOption -> {
                val value = update.value
                if (update.name == "version" && value is TdApi.OptionValueString) {
                    _status.update { it.copy(tdlibVersion = value.value) }
                }
                // Serve a riconoscere la chat dei Messaggi salvati.
                if (update.name == "my_id" && value is TdApi.OptionValueInteger) {
                    chatStore.setMyUserId(value.value)
                }
            }
        }
    }

    private fun onAuthorizationState(state: TdApi.AuthorizationState) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> sendParameters()
            is TdApi.AuthorizationStateReady -> {
                loadAccount()
                loadChats(TdApi.ChatListMain())
                loadChats(TdApi.ChatListArchive())
                onAuthorizationReady()
                if (!shownOnline) sendOnline()
                // Senza queste opzioni TDLib non prepara le notifiche.
                client.send(TdApi.SetOption("notification_group_count_max", TdApi.OptionValueInteger(25))) {}
                client.send(TdApi.SetOption("notification_group_size_max", TdApi.OptionValueInteger(10))) {}
            }
            // Dopo l'uscita TDLib si chiude: se ne avvia una nuova, pronta per un altro accesso.
            is TdApi.AuthorizationStateClosed -> {
                synchronized(this) { pushReady = false }
                chatStore.clear()
                fileStore.clear()
                customEmojis.clear()
                outgoing.clear()
                notificationStore.clear()
                topicCache.clear()
                savedTopics.clear()
                _ownedBots.value = null
                synchronized(preparedTopics) { preparedTopics.clear() }
                val again = if (restarting) true else runCatching { config.onLoggedOut?.invoke() }.getOrNull() ?: true
                restarting = false
                if (again) {
                    client = createClient()
                    if (!networkOn) sendNetworkType()
                }
            }
        }
        _status.update {
            it.copy(
                authorization = state.toAuthorization(),
                account = if (state is TdApi.AuthorizationStateReady) it.account else null,
            )
        }
    }

    private fun loadAccount() {
        client.send(TdApi.GetMe()) { result ->
            if (result is TdApi.User) {
                _status.update { it.copy(account = result.toAccount()) }
            }
        }
    }

    // Chiede a TDLib le chat a blocchi di 100, finché risponde 404: allora ci sono tutte.
    // Le chat arrivano come aggiornamenti e finiscono in chatStore.
    private fun loadChats(list: TdApi.ChatList) {
        client.send(TdApi.LoadChats(list, 100)) { result ->
            if (result !is TdApi.Error) loadChats(list)
        }
    }

    private fun sendParameters() {
        val keys = config.keys
        val state = keys?.state() ?: DatabaseKeys.State.None
        // Il database già cifrato si apre con la chiave; uno in chiaro (prima volta, o installazione
        // di una versione vecchia) si apre senza e subito dopo si cifra, senza rifare l'accesso.
        open(if (state == DatabaseKeys.State.Active) keys?.key() else null, state, retryWithKey = state == DatabaseKeys.State.Pending)
    }

    private fun open(key: ByteArray?, state: DatabaseKeys.State, retryWithKey: Boolean) {
        val request = TdApi.SetTdlibParameters().apply {
            databaseDirectory = File(config.dataDir, "tdlib").absolutePath
            filesDirectory = File(config.dataDir, "tdlib-files").absolutePath
            databaseEncryptionKey = key ?: ByteArray(0)
            useFileDatabase = true
            useChatInfoDatabase = true
            useMessageDatabase = true
            useSecretChats = config.secretChats()
            apiId = config.apiId
            apiHash = config.apiHash
            systemLanguageCode = config.languageCode
            deviceModel = config.deviceModel
            systemVersion = config.systemVersion
            applicationVersion = config.appVersion
        }
        client.send(request) { result ->
            val keys = config.keys
            when {
                // Cifratura iniziata in un avvio precedente e non finita nel registro: il database
                // potrebbe già essere cifrato, si riprova con la chiave.
                result is TdApi.Error && retryWithKey && keys != null -> {
                    Diag.log("Database: non si apre in chiaro, provo con la chiave")
                    open(keys.key(), DatabaseKeys.State.Active, retryWithKey = false)
                }
                result is TdApi.Error -> _status.update { it.copy(error = result.message) }
                keys != null && state == DatabaseKeys.State.Active -> {}
                keys != null -> encryptDatabase(keys)
            }
        }
    }

    private fun encryptDatabase(keys: DatabaseKeys) {
        client.send(TdApi.SetDatabaseEncryptionKey(keys.key())) { result ->
            if (result is TdApi.Error) {
                // Resta in chiaro e riprova al prossimo avvio.
                Diag.log("Database: cifratura non riuscita (${result.code})")
            } else {
                keys.activate()
                Diag.log("Database cifrato")
            }
        }
    }
}

// A quale account è destinato un push (vedi TelegramConfig.onPushReceiver); 0 se non si capisce.
fun pushReceiver(payload: String): Long =
    runCatching { (Client.execute(TdApi.GetPushReceiverId(payload)) as? TdApi.PushReceiverId)?.id }.getOrNull() ?: 0L

// Manda una richiesta a TDLib e aspetta la risposta senza bloccare chi chiama.
internal suspend fun <T : TdApi.Object> Client.query(function: TdApi.Function<T>): T =
    suspendCancellableCoroutine { continuation ->
        send(function) { result ->
            if (result is TdApi.Error) {
                continuation.resumeWithException(TelegramException(result.code, result.message))
            } else {
                @Suppress("UNCHECKED_CAST")
                continuation.resume(result as T)
            }
        }
    }

private fun TdApi.ConnectionState.toConnection() = when (this) {
    is TdApi.ConnectionStateWaitingForNetwork -> Connection.WaitingForNetwork
    is TdApi.ConnectionStateConnecting, is TdApi.ConnectionStateConnectingToProxy -> Connection.Connecting
    is TdApi.ConnectionStateUpdating -> Connection.Updating
    is TdApi.ConnectionStateReady -> Connection.Ready
    else -> Connection.Unknown
}

private fun TdApi.AuthorizationState.toAuthorization(): Authorization = when (this) {
    is TdApi.AuthorizationStateWaitTdlibParameters -> Authorization.Starting
    is TdApi.AuthorizationStateWaitPhoneNumber -> Authorization.WaitPhoneNumber
    is TdApi.AuthorizationStateWaitCode -> codeInfo.toWaitCode()
    is TdApi.AuthorizationStateWaitPassword -> Authorization.WaitPassword(passwordHint)
    is TdApi.AuthorizationStateWaitEmailAddress, is TdApi.AuthorizationStateWaitEmailCode -> Authorization.WaitEmail
    is TdApi.AuthorizationStateWaitRegistration -> Authorization.WaitRegistration
    is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> Authorization.WaitOtherDevice
    is TdApi.AuthorizationStateReady -> Authorization.Ready
    is TdApi.AuthorizationStateLoggingOut -> Authorization.LoggingOut
    is TdApi.AuthorizationStateClosing, is TdApi.AuthorizationStateClosed -> Authorization.Closed
    else -> Authorization.Other
}

private fun TdApi.AuthenticationCodeInfo.toWaitCode(): Authorization.WaitCode {
    val (delivery, length) = when (val type = type) {
        is TdApi.AuthenticationCodeTypeTelegramMessage -> CodeDelivery.TelegramApp to type.length
        is TdApi.AuthenticationCodeTypeSms -> CodeDelivery.Sms to type.length
        is TdApi.AuthenticationCodeTypeCall -> CodeDelivery.Call to type.length
        else -> CodeDelivery.Other to 0
    }
    return Authorization.WaitCode(phoneNumber, delivery, length)
}

private fun TdApi.User.toAccount() = Account(
    firstName = firstName,
    lastName = lastName,
    username = usernames?.activeUsernames?.firstOrNull(),
    phoneNumber = phoneNumber,
    photo = profilePhoto.toAvatar(),
    userId = id,
)
