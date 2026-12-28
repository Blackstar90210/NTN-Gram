package it.ntngram.app.tdlib

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

data class NotificationMessage(
    val id: Int,
    val date: Int,
    // Chi ha scritto; null per i propri messaggi.
    val senderId: Long?,
    val senderName: String,
    val kind: ContentKind,
    // Vuoto se la chat nasconde l'anteprima dei messaggi.
    val text: String,
    val showPreview: Boolean,
    // L'argomento del messaggio nei gruppi divisi in argomenti, altrimenti 0.
    val topicId: Int = 0,
    // Menziona l'utente o risponde a un suo messaggio: si notifica anche negli argomenti silenziati.
    val mention: Boolean = false,
    // Il nome dell'argomento, quando TDLib lo ha già comunicato; vuoto altrimenti.
    val topicName: String = "",
    // Il messaggio di Telegram (non della notifica): serve per segnarlo come letto e per rispondere.
    val messageId: Long = 0,
    // Grassetto, corsivo, spoiler... del testo; le posizioni valgono per text.
    val styles: List<TextStyleSpan> = emptyList(),
    // La foto di profilo di chi ha scritto, se ce l'ha.
    val senderPhoto: AvatarPhoto? = null,
    // Una reazione a un messaggio dell'utente (l'emoji), invece di un messaggio nuovo; vuoto altrimenti.
    val reaction: String = "",
)

// Le notifiche di una chat, come le raggruppa TDLib: messaggi o menzioni.
data class ChatNotifications(
    val groupId: Int,
    val chatId: Long,
    val chatTitle: String,
    val isGroupChat: Boolean,
    val messages: List<NotificationMessage>,
    // L'ultimo aggiornamento ha aggiunto un messaggio da far suonare.
    val alert: Boolean,
    // La foto della chat o del gruppo.
    val chatPhoto: AvatarPhoto? = null,
    // Chat segreta: titolo generico, niente testo e niente "Rispondi".
    val secret: Boolean = false,
)

// Tiene le notifiche attive allineate a TDLib, che decide da sola quali
// messaggi notificare (chat silenziate, letti altrove, menzioni...).
// TDLib però non tiene conto degli argomenti silenziati: quelli si scartano qui,
// tranne le menzioni e le risposte, come nelle app ufficiali.
internal class NotificationStore(private val chats: ChatStore, private val client: () -> Client) {

    private val groups = HashMap<Int, ChatNotifications>()

    // Impostazioni delle notifiche degli argomenti, per chat e argomento.
    private val topicSettings = HashMap<Pair<Long, Int>, TdApi.ChatNotificationSettings>()
    // Argomenti chiesti a TDLib e non ancora arrivati: le loro notifiche aspettano.
    private val asked = HashSet<Pair<Long, Int>>()
    // Nomi degli argomenti per le notifiche; stringa vuota se non si è trovato.
    private val topicNames = HashMap<Pair<Long, Int>, String>()
    // Fin dove si è letto, per chat e argomento. Nei gruppi divisi in argomenti TDLib non toglie
    // le notifiche di ciò che si legge: le toglie l'app.
    private val readUpTo = HashMap<Pair<Long, Int>, Long>()

    private val _state = MutableStateFlow<Map<Int, ChatNotifications>>(emptyMap())
    val state: StateFlow<Map<Int, ChatNotifications>> = _state.asStateFlow()

    // Restituisce true se l'aggiornamento riguardava le notifiche.
    @Synchronized
    fun handle(update: TdApi.Object): Boolean {
        when (update) {
            is TdApi.UpdateActiveNotifications -> {
                groups.clear()
                update.groups.forEach { group ->
                    put(group.id, group.chatId, group.notifications.mapNotNull { it.toMessage(group.chatId) }, alert = false)
                }
            }
            is TdApi.UpdateNotificationGroup -> {
                Diag.log(
                    "TDLib: gruppo ${update.notificationGroupId}, aggiunte ${update.addedNotifications.size} " +
                        "(silenziose ${update.addedNotifications.count { it.isSilent }}), " +
                        "tolte ${update.removedNotificationIds.size}",
                )
                val removed = update.removedNotificationIds.toSet()
                val kept = groups[update.notificationGroupId]?.messages.orEmpty().filter { it.id !in removed }
                val added = update.addedNotifications.mapNotNull { it.toMessage(update.chatId) }
                put(
                    update.notificationGroupId,
                    update.chatId,
                    (kept + added).sortedBy { it.id },
                    alert = update.addedNotifications.any { !it.isSilent },
                )
            }
            is TdApi.UpdateForumTopic -> {
                val key = update.chatId to update.forumTopicId
                val muted = key in topicSettings && topicMuted(key)
                topicSettings[key] = update.notificationSettings
                markRead(key, update.lastReadInboxMessageId)
                val removed = removeRead()
                if (removed || topicMuted(key) != muted) publish()
                return false
            }
            is TdApi.UpdateNotification -> {
                val group = groups[update.notificationGroupId] ?: return true
                val edited = update.notification.toMessage(group.chatId) ?: return true
                groups[group.groupId] = group.copy(
                    messages = group.messages.map { if (it.id == edited.id) edited else it },
                    alert = false,
                )
            }
            else -> return false
        }
        publish()
        return true
    }

    // ids: i messaggi appena comparsi sullo schermo.
    @Synchronized
    fun seen(chatId: Long, topicId: Int, ids: Collection<Long>) {
        if (ids.isEmpty()) return
        markRead(chatId to topicId, ids.max())
        if (removeRead(ids)) publish()
    }

    private fun markRead(key: Pair<Long, Int>, messageId: Long) {
        readUpTo[key] = maxOf(readUpTo[key] ?: 0L, messageId)
    }

    // Toglie, anche in TDLib, le notifiche dei messaggi già letti. Quelle di una reazione riguardano
    // un proprio messaggio vecchio: se ne vanno solo quando quel messaggio compare sullo schermo.
    private fun removeRead(seen: Collection<Long> = emptyList()): Boolean {
        var removed = false
        groups.keys.toList().forEach { id ->
            val group = groups.getValue(id)
            val (read, left) = group.messages.partition { message ->
                if (message.reaction.isNotEmpty()) {
                    message.messageId in seen
                } else {
                    message.messageId != 0L && message.messageId <= (readUpTo[group.chatId to message.topicId] ?: 0L)
                }
            }
            if (read.isEmpty()) return@forEach
            removed = true
            Diag.log("Notifiche: tolte ${read.size} già lette dal gruppo $id")
            read.forEach { client().send(TdApi.RemoveNotification(id, it.id)) {} }
            if (left.isEmpty()) groups.remove(id) else groups[id] = group.copy(messages = left)
        }
        return removed
    }

    private fun publish() {
        removeRead()
        // Gruppi con notifiche in attesa dell'argomento: suoneranno quando arriva.
        val waiting = HashSet<Int>()
        _state.value = groups.mapNotNull { (id, group) ->
            val visible = group.messages.filter { message ->
                val key = group.chatId to message.topicId
                // Il nome dell'argomento si chiede una volta; la notifica si aggiorna all'arrivo.
                if (message.topicId != 0 && key !in topicNames) askTopic(key)
                when {
                    message.topicId == 0 || message.mention -> true
                    key !in topicSettings -> {
                        askTopic(key)
                        waiting.add(id)
                        false
                    }
                    else -> !topicMuted(key)
                }
            }
            val named = visible.map { message ->
                val name = topicNames[group.chatId to message.topicId].orEmpty()
                if (name.isEmpty()) message else message.copy(topicName = name)
            }
            if (visible.isEmpty()) null else id to group.copy(messages = named, alert = group.alert && id !in waiting)
        }.toMap()
        // Il suono vale una volta sola: ripubblicando, le notifiche già mostrate restano zitte.
        groups.replaceAll { id, group -> if (group.alert && id !in waiting) group.copy(alert = false) else group }
    }

    private fun topicMuted(key: Pair<Long, Int>): Boolean {
        val settings = topicSettings[key] ?: return false
        return if (settings.useDefaultMuteFor) chats.isMuted(key.first) else settings.muteFor > 0
    }

    private fun askTopic(key: Pair<Long, Int>) {
        if (!asked.add(key)) return
        client().send(TdApi.GetForumTopic(key.first, key.second)) { result ->
            synchronized(this) {
                asked.remove(key)
                topicNames[key] = (result as? TdApi.ForumTopic)?.info?.name.orEmpty()
                // Se l'argomento non si trova, le sue notifiche si mostrano come quelle del gruppo.
                topicSettings[key] = (result as? TdApi.ForumTopic)?.notificationSettings
                    ?: TdApi.ChatNotificationSettings().apply { useDefaultMuteFor = true }
                (result as? TdApi.ForumTopic)?.let { markRead(key, it.lastReadInboxMessageId) }
                publish()
            }
        }
    }

    @Synchronized
    fun clear() {
        groups.clear()
        readUpTo.clear()
        _state.value = emptyMap()
    }

    private fun put(groupId: Int, chatId: Long, messages: List<NotificationMessage>, alert: Boolean) {
        if (messages.isEmpty()) {
            groups.remove(groupId)
            return
        }
        // Di una chat segreta la notifica non dice né con chi né cosa.
        if (chats.isSecret(chatId)) {
            groups[groupId] = ChatNotifications(groupId, chatId, TdLabels.secretChat, false, messages, alert, secret = true)
            return
        }
        val chat = chats.summary(chatId)
        groups[groupId] = ChatNotifications(
            groupId = groupId,
            chatId = chatId,
            chatTitle = chat?.title ?: "Telegram",
            isGroupChat = chat?.kind == ChatKind.Group || chat?.kind == ChatKind.Channel,
            messages = messages,
            alert = alert,
            chatPhoto = chats.chat(chatId)?.photo.toAvatar(),
        )
    }

    // Solo i messaggi: le chiamate non sono ancora nel client.
    private fun TdApi.Notification.toMessage(chatId: Long): NotificationMessage? {
        if (chats.isSecret(chatId)) {
            val message = (type as? TdApi.NotificationTypeNewMessage)?.message
            return NotificationMessage(
                id = id,
                date = date,
                senderId = 1L,
                senderName = TdLabels.secretChat,
                kind = ContentKind.Text,
                text = "",
                showPreview = false,
                messageId = message?.id ?: 0L,
            )
        }
        val type = type as? TdApi.NotificationTypeNewMessage ?: return null
        val message = type.message
        val (kind, text) = chats.describeMessage(message, sayWho = false)
        // Una reazione a un messaggio proprio: TDLib la dà come notifica del messaggio con la reazione non vista.
        val reacted = if (message.isOutgoing) message.unreadReactions.lastOrNull() else null
        if (reacted != null) {
            val emoji = (reacted.type as? TdApi.ReactionTypeEmoji)?.emoji ?: "♥"
            val who = reacted.senderId
            return NotificationMessage(
                id = id,
                date = date,
                senderId = who.id(),
                senderName = chats.senderName(who) ?: chats.summary(message.chatId)?.title.orEmpty(),
                kind = ContentKind.Text,
                text = if (type.showPreview) text else "",
                showPreview = type.showPreview,
                topicId = (message.topicId as? TdApi.MessageTopicForum)?.forumTopicId ?: 0,
                mention = true,
                messageId = message.id,
                senderPhoto = chats.senderPhoto(who),
                reaction = emoji,
            )
        }
        val sender = message.senderId
        return NotificationMessage(
            id = id,
            date = date,
            senderId = if (message.isOutgoing) null else sender.id(),
            senderName = chats.senderName(sender) ?: chats.summary(message.chatId)?.title.orEmpty(),
            kind = kind,
            text = if (type.showPreview) text else "",
            showPreview = type.showPreview,
            topicId = (message.topicId as? TdApi.MessageTopicForum)?.forumTopicId ?: 0,
            mention = message.containsUnreadMention,
            messageId = message.id,
            senderPhoto = if (message.isOutgoing) null else chats.senderPhoto(sender),
            styles = if (type.showPreview && text.isNotBlank()) message.content.formattedText()?.styles().orEmpty() else emptyList(),
        )
    }

    private fun TdApi.MessageSender.id(): Long = when (this) {
        is TdApi.MessageSenderUser -> userId
        is TdApi.MessageSenderChat -> chatId
        else -> 0L
    }
}
