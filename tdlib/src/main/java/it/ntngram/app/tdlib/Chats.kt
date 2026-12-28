package it.ntngram.app.tdlib

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.drinkless.tdlib.TdApi

enum class ChatKind { Private, Group, Channel, Saved }

enum class ContentKind { Text, Photo, Video, File, Voice, VideoNote, Sticker, Gif, Audio, Poll, Location, Contact, Expired, Service, Other }

data class LastMessage(
    val kind: ContentKind,
    val text: String,
    val outgoing: Boolean,
    // Nome di chi ha scritto, solo nei gruppi e solo per i messaggi degli altri.
    val senderName: String?,
    val date: Int,
    // Grassetto, corsivo, spoiler... del testo; le posizioni valgono per text.
    val styles: List<TextStyleSpan> = emptyList(),
)

data class ChatSummary(
    val id: Long,
    val title: String,
    val kind: ChatKind,
    val lastMessage: LastMessage?,
    val unreadCount: Int,
    val mentionCount: Int,
    val muted: Boolean,
    val pinned: Boolean,
    // Segnata come da leggere a mano, senza messaggi non letti.
    val markedUnread: Boolean = false,
    val archived: Boolean = false,
    // Nelle chat private si può eliminare anche per l'altra persona.
    val canDeleteForAll: Boolean = false,
    // Gruppo diviso in argomenti (topic): si apre sulla lista degli argomenti.
    val isForum: Boolean = false,
    val photo: AvatarPhoto? = null,
    // Falso nei canali degli altri e nei gruppi dove l'utente non può scrivere.
    val canSend: Boolean = true,
    // Solo nelle chat segrete. Per loro lastMessage non ha mai il testo, solo la data.
    val secret: SecretState? = null,
)

// Tiene la lista chat principale allineata agli aggiornamenti di TDLib,
// come nell'esempio ufficiale: TDLib manda le chat e le loro posizioni,
// il client le ordina per "order", dalla più alta alla più bassa.
internal class ChatStore {

    private val chats = HashMap<Long, TdApi.Chat>()
    private val mainPositions = HashMap<Long, TdApi.ChatPosition>()
    private val archivePositions = HashMap<Long, TdApi.ChatPosition>()
    private val userNames = HashMap<Long, String>()
    private val bots = HashSet<Long>()
    // Le persone vere: né bot né account eliminati, né l'assistenza di Telegram.
    private val people = HashSet<Long>()
    private val userPhotos = HashMap<Long, AvatarPhoto>()
    private val userStatuses = HashMap<Long, TdApi.UserStatus>()
    private val supergroups = HashMap<Long, TdApi.Supergroup>()
    private val basicGroups = HashMap<Long, TdApi.BasicGroup>()
    private val forumSupergroups = HashSet<Long>()
    private val scopeMuteFor = HashMap<ChatKind, Int>()
    private var myUserId = 0L
    private val secrets = HashMap<Int, TdApi.SecretChat>()
    // Quanti sono in un canale o in un supergruppo: il gruppo da solo non lo dice, arriva con le sue informazioni complete.
    private val peopleCounts = HashMap<Long, Int>()

    private val _list = MutableStateFlow<List<ChatSummary>>(emptyList())
    val list: StateFlow<List<ChatSummary>> = _list.asStateFlow()

    private val _archive = MutableStateFlow<List<ChatSummary>>(emptyList())
    val archive: StateFlow<List<ChatSummary>> = _archive.asStateFlow()

    // I canali e i gruppi della sezione "Gestiti".
    private val _managed = MutableStateFlow<List<Managed>>(emptyList())
    val managed: StateFlow<List<Managed>> = _managed.asStateFlow()
    private val managedPublisher = Coalescer(150) { _managed.value = managedNow() }

    // Restituisce true se l'aggiornamento riguardava la lista chat.
    @Synchronized
    fun handle(update: TdApi.Object): Boolean {
        when (update) {
            is TdApi.UpdateActiveEmojiReactions -> {
                reactionEmoji = update.emojis.toList()
                return false
            }
            is TdApi.UpdateNewChat -> {
                chats[update.chat.id] = update.chat
                setPositions(update.chat.id, update.chat.positions)
                managedPublisher.request()
            }
            is TdApi.UpdateChatTitle -> {
                chats[update.chatId]?.title = update.title
                managedPublisher.request()
            }
            is TdApi.UpdateChatPhoto -> {
                chats[update.chatId]?.photo = update.photo
                managedPublisher.request()
            }
            is TdApi.UpdateChatPendingJoinRequests -> {
                chats[update.chatId]?.pendingJoinRequests = update.pendingJoinRequests
                managedPublisher.request()
                return false
            }
            is TdApi.UpdateSupergroupFullInfo -> {
                setPeople(update.supergroupId, update.supergroupFullInfo.memberCount)
                return false
            }
            is TdApi.UpdateChatLastMessage -> {
                chats[update.chatId]?.lastMessage = update.lastMessage
                setPositions(update.chatId, update.positions)
            }
            is TdApi.UpdateChatPosition -> {
                val positions = positionsOf(update.position.list) ?: return false
                if (update.position.order == 0L) {
                    positions.remove(update.chatId)
                } else {
                    positions[update.chatId] = update.position
                }
            }
            is TdApi.UpdateChatIsMarkedAsUnread -> chats[update.chatId]?.isMarkedAsUnread = update.isMarkedAsUnread
            is TdApi.UpdateChatDraftMessage -> setPositions(update.chatId, update.positions)
            is TdApi.UpdateChatReadInbox -> chats[update.chatId]?.apply {
                unreadCount = update.unreadCount
                lastReadInboxMessageId = update.lastReadInboxMessageId
            }
            is TdApi.UpdateChatUnreadMentionCount ->
                chats[update.chatId]?.unreadMentionCount = update.unreadMentionCount
            is TdApi.UpdateMessageMentionRead ->
                chats[update.chatId]?.unreadMentionCount = update.unreadMentionCount
            is TdApi.UpdateChatNotificationSettings ->
                chats[update.chatId]?.notificationSettings = update.notificationSettings
            is TdApi.UpdateScopeNotificationSettings -> {
                val kind = when (update.scope) {
                    is TdApi.NotificationSettingsScopePrivateChats -> ChatKind.Private
                    is TdApi.NotificationSettingsScopeGroupChats -> ChatKind.Group
                    else -> ChatKind.Channel
                }
                scopeMuteFor[kind] = update.notificationSettings.muteFor
            }
            is TdApi.UpdateChatReadOutbox -> {
                chats[update.chatId]?.lastReadOutboxMessageId = update.lastReadOutboxMessageId
                return false
            }
            is TdApi.UpdateUser -> {
                userNames[update.user.id] = update.user.firstName.ifBlank { update.user.lastName }
                update.user.profilePhoto.toAvatar()?.let { userPhotos[update.user.id] = it } ?: userPhotos.remove(update.user.id)
                userStatuses[update.user.id] = update.user.status
                if (update.user.type is TdApi.UserTypeBot) bots.add(update.user.id)
                if (update.user.type is TdApi.UserTypeRegular && !update.user.isSupport) people.add(update.user.id) else people.remove(update.user.id)
                return false
            }
            is TdApi.UpdateChatReplyMarkup -> {
                chats[update.chatId]?.replyMarkupMessageId = update.replyMarkupMessage?.id ?: 0L
                return false
            }
            is TdApi.UpdateUserStatus -> {
                userStatuses[update.userId] = update.status
                return false
            }
            is TdApi.UpdateSupergroup -> {
                // Si aggiorna la lista solo se un gruppo diventa o smette di essere a argomenti, o se cambia
                // cosa ci può fare l'utente.
                val before = supergroups.put(update.supergroup.id, update.supergroup)
                if (before?.status.manages() || update.supergroup.status.manages()) managedPublisher.request()
                val rights = before == null || before.status.rights() != update.supergroup.status.rights()
                val changed = if (update.supergroup.isForum) {
                    forumSupergroups.add(update.supergroup.id)
                } else {
                    forumSupergroups.remove(update.supergroup.id)
                }
                if (!changed && !rights) return false
            }
            is TdApi.UpdateBasicGroup -> {
                val before = basicGroups.put(update.basicGroup.id, update.basicGroup)
                if (before?.status.manages() || update.basicGroup.status.manages()) managedPublisher.request()
                if (before != null && before.isActive == update.basicGroup.isActive &&
                    before.status.rights() == update.basicGroup.status.rights()
                ) return false
            }
            is TdApi.UpdateSecretChat -> secrets[update.secretChat.id] = update.secretChat
            is TdApi.UpdateChatPermissions -> chats[update.chatId]?.permissions = update.permissions
            is TdApi.UpdateChatHasProtectedContent -> chats[update.chatId]?.hasProtectedContent = update.hasProtectedContent
            else -> return false
        }
        publish()
        return true
    }

    @Synchronized
    fun setPeople(supergroupId: Long, count: Int) {
        if (count > 0 && peopleCounts.put(supergroupId, count) != count) managedPublisher.request()
    }

    // I canali e i supergruppi gestiti, per chiederne il numero di persone.
    @Synchronized
    fun managedSupergroups(): List<Long> = chats.values
        .mapNotNull { (it.type as? TdApi.ChatTypeSupergroup)?.supergroupId }
        .filter { supergroups[it]?.status.manages() }

    // Tutte le emoji con cui Telegram lascia reagire, nel suo ordine.
    @Volatile
    var reactionEmoji: List<String> = emptyList()
        private set

    @Synchronized
    fun isBasicGroup(chatId: Long): Boolean = chats[chatId]?.type is TdApi.ChatTypeBasicGroup

    @Synchronized
    fun managedNow(): List<Managed> = chats.values.mapNotNull { it.toManaged() }.inOrder()

    private fun TdApi.Chat.toManaged(): Managed? {
        val requests = pendingJoinRequests?.totalCount ?: 0
        return when (val type = type) {
            is TdApi.ChatTypeSupergroup -> supergroups[type.supergroupId]
                // I messaggi privati a un canale sono un gruppo a parte, che si gestisce dal canale.
                ?.takeIf { it.status.manages() && !it.isDirectMessagesGroup }
                ?.let { group ->
                    Managed(
                        id = id,
                        kind = if (type.isChannel) ManagedKind.Channel else ManagedKind.Group,
                        title = title,
                        photo = photo.toAvatar(),
                        people = peopleCounts[type.supergroupId] ?: group.memberCount,
                        owner = group.status is TdApi.ChatMemberStatusCreator,
                        requests = requests,
                        username = group.usernames?.activeUsernames?.firstOrNull(),
                    )
                }
            is TdApi.ChatTypeBasicGroup -> basicGroups[type.basicGroupId]
                // Un gruppo passato a supergruppo resta in memoria, ma non è più attivo.
                ?.takeIf { it.status.manages() && it.isActive }
                ?.let { Managed(id, ManagedKind.Group, title, photo.toAvatar(), it.memberCount, it.status is TdApi.ChatMemberStatusCreator, requests) }
            else -> null
        }
    }

    @Synchronized
    fun chat(id: Long): TdApi.Chat? = chats[id]

    @Synchronized
    fun secretChat(chatId: Long): TdApi.SecretChat? =
        (chats[chatId]?.type as? TdApi.ChatTypeSecret)?.let { secrets[it.secretChatId] }

    @Synchronized
    fun isPerson(userId: Long): Boolean = userId in people && userId != myUserId

    @Synchronized
    fun isSecret(chatId: Long): Boolean = chats[chatId]?.type is TdApi.ChatTypeSecret

    // null se non è una chat segreta. Finché TDLib non ne ha detto lo stato, è in attesa.
    @Synchronized
    fun secretState(chatId: Long): SecretState? =
        if (isSecret(chatId)) secretChat(chatId)?.state.toSecretState() else null

    // La chat segreta aperta (o in attesa) con una persona, la più recente.
    @Synchronized
    fun secretChatWith(userId: Long): Long? = chats.values
        .filter { chat -> (chat.type as? TdApi.ChatTypeSecret)?.userId == userId && secretState(chat.id) != SecretState.Closed }
        .maxByOrNull { (it.type as TdApi.ChatTypeSecret).secretChatId }?.id

    @Synchronized
    fun hasOpenSecretChats(): Boolean =
        chats.values.any { it.type is TdApi.ChatTypeSecret && secretState(it.id) != SecretState.Closed }

    @Synchronized
    fun userName(id: Long): String? = userNames[id]

    @Synchronized
    fun userStatus(id: Long): TdApi.UserStatus? = userStatuses[id]

    @Synchronized
    fun kindOf(chat: TdApi.Chat): ChatKind = chat.kind()

    // Telegram mette gli annunci solo nei canali e nelle chat con i bot.
    @Synchronized
    fun canHaveAds(chatId: Long): Boolean = when (val type = chats[chatId]?.type) {
        is TdApi.ChatTypeSupergroup -> type.isChannel
        is TdApi.ChatTypePrivate -> type.userId in bots
        else -> false
    }

    @Synchronized
    fun isBot(chatId: Long): Boolean = (chats[chatId]?.type as? TdApi.ChatTypePrivate)?.userId in bots

    @Synchronized
    fun isBotSender(sender: TdApi.MessageSender): Boolean = (sender as? TdApi.MessageSenderUser)?.userId in bots

    // Il codice di un link "t.me/bot?start=codice": aspetta che si tocchi "Avvia" nella chat del bot.
    private val botStarts = HashMap<Long, String>()

    @Synchronized
    fun botStart(chatId: Long): String? = botStarts[chatId]

    @Synchronized
    fun setBotStart(chatId: Long, parameter: String?) {
        if (parameter == null) botStarts.remove(chatId) else botStarts[chatId] = parameter
    }

    // Aprendo un'altra chat, i codici non usati si dimenticano.
    @Synchronized
    fun keepBotStart(chatId: Long) {
        botStarts.keys.retainAll(setOf(chatId))
    }

    @Synchronized
    fun isForum(chatId: Long): Boolean = chats[chatId]?.isForum() ?: false

    @Synchronized
    fun lastMessageOf(message: TdApi.Message, kind: ChatKind): LastMessage = message.toLastMessage(kind)

    @Synchronized
    fun isMuted(chatId: Long): Boolean = chats[chatId]?.let { it.isMuted(it.kind()) } ?: false

    // Nei gruppi divisi in argomenti Telegram non abbassa i numeri del gruppo quando si
    // leggono gli argomenti: dopo aver visto la lista si usano le somme degli argomenti,
    // più quello che il gruppo ha aggiunto da allora.
    private class ForumCounts(val unread: Int, val mentions: Int, val chatUnread: Int, val chatMentions: Int)

    private val forumCounts = HashMap<Long, ForumCounts>()

    @Synchronized
    fun setForumCounts(chatId: Long, unread: Int, mentions: Int) {
        val chat = chats[chatId] ?: return
        val old = forumCounts[chatId]
        if (old != null && old.unread == unread && old.mentions == mentions &&
            old.chatUnread == chat.unreadCount && old.chatMentions == chat.unreadMentionCount
        ) return
        forumCounts[chatId] = ForumCounts(unread, mentions, chat.unreadCount, chat.unreadMentionCount)
        publish()
    }

    // Argomenti non disponibili: si tengono i numeri di Telegram.
    @Synchronized
    fun useTelegramCounts(chatId: Long) {
        val chat = chats[chatId] ?: return
        setForumCounts(chatId, chat.unreadCount, chat.unreadMentionCount)
    }

    // I gruppi con argomenti che Telegram dà con dei non letti e i cui numeri non sono
    // ancora stati presi dagli argomenti, o sono cambiati da allora.
    @Synchronized
    fun forumsToCount(): List<Long> = chats.values
        .filter { it.isForum() && (it.unreadCount > 0 || it.unreadMentionCount > 0) }
        .filter { chat ->
            val counts = forumCounts[chat.id]
            counts == null || counts.chatUnread != chat.unreadCount || counts.chatMentions != chat.unreadMentionCount
        }
        .map { it.id }

    @Synchronized
    fun isArchived(id: Long): Boolean = id in archivePositions

    // Nei canali scrivono solo il creatore e gli amministratori con il permesso di pubblicare. Nei gruppi
    // decidono i permessi del gruppo e quelli dati (o tolti) alla singola persona.
    @Synchronized
    fun canPost(chat: TdApi.Chat): Boolean = when (val type = chat.type) {
        is TdApi.ChatTypeSupergroup -> {
            val group = supergroups[type.supergroupId]
            if (type.isChannel) {
                when (val status = group?.status) {
                    is TdApi.ChatMemberStatusCreator -> true
                    is TdApi.ChatMemberStatusAdministrator -> status.rights.canPostMessages
                    else -> false
                }
            } else {
                // Nei gruppi di discussione di un canale si può scrivere anche senza esserne membri.
                val open = group != null && group.hasLinkedChat && !group.joinToSendMessages
                canWrite(group?.status, chat.permissions, open)
            }
        }
        is TdApi.ChatTypeBasicGroup -> {
            val group = basicGroups[type.basicGroupId]
            group?.isActive != false && canWrite(group?.status, chat.permissions, open = false)
        }
        is TdApi.ChatTypeSecret -> secretState(chat.id) == SecretState.Ready
        else -> true
    }

    // Con una persona si può sempre; nei gruppi e nei canali decidono i permessi.
    @Synchronized
    fun canPin(chatId: Long): Boolean {
        val chat = chats[chatId] ?: return false
        return when (val type = chat.type) {
            is TdApi.ChatTypeSupergroup -> canPin(type.isChannel, supergroups[type.supergroupId]?.status, chat.permissions)
            is TdApi.ChatTypeBasicGroup -> basicGroups[type.basicGroupId]?.let { it.isActive && canPin(false, it.status, chat.permissions) } == true
            is TdApi.ChatTypeSecret -> false
            else -> true
        }
    }

    private fun canWrite(status: TdApi.ChatMemberStatus?, everyone: TdApi.ChatPermissions?, open: Boolean): Boolean {
        val allowed = everyone?.canSendSomething() ?: true
        return when (status) {
            // Non ancora arrivato da Telegram: si fa come se si potesse.
            null, is TdApi.ChatMemberStatusCreator, is TdApi.ChatMemberStatusAdministrator -> true
            is TdApi.ChatMemberStatusRestricted ->
                (status.isMember || open) && allowed && status.permissions.canSendSomething()
            is TdApi.ChatMemberStatusLeft -> open && allowed
            is TdApi.ChatMemberStatusBanned -> false
            else -> allowed
        }
    }

    // Anche solo foto o vocali: in quel caso la barra di scrittura serve comunque.
    private fun TdApi.ChatPermissions.canSendSomething() = canSendBasicMessages || canSendPhotos || canSendVideos ||
        canSendDocuments || canSendAudios || canSendVoiceNotes || canSendVideoNotes || canSendOtherMessages

    // Quello che conta di uno stato per sapere se si può scrivere.
    private fun TdApi.ChatMemberStatus.rights(): List<Any> = when (this) {
        is TdApi.ChatMemberStatusAdministrator -> listOf("admin", rights.canPostMessages)
        is TdApi.ChatMemberStatusRestricted -> listOf("limitato", isMember, permissions.canSendSomething())
        else -> listOf(javaClass.simpleName)
    }

    @Synchronized
    fun setMyUserId(id: Long) {
        myUserId = id
        publish()
    }

    @Synchronized
    fun clear() {
        chats.clear()
        mainPositions.clear()
        archivePositions.clear()
        supergroups.clear()
        basicGroups.clear()
        forumSupergroups.clear()
        secrets.clear()
        people.clear()
        bots.clear()
        botStarts.clear()
        peopleCounts.clear()
        managedPublisher.request()
        publish()
    }

    private fun positionsOf(list: TdApi.ChatList): HashMap<Long, TdApi.ChatPosition>? = when (list) {
        is TdApi.ChatListMain -> mainPositions
        is TdApi.ChatListArchive -> archivePositions
        else -> null
    }

    private fun setPositions(chatId: Long, positions: Array<TdApi.ChatPosition>) {
        val main = positions.firstOrNull { it.list is TdApi.ChatListMain }
        val archive = positions.firstOrNull { it.list is TdApi.ChatListArchive }
        if (main == null || main.order == 0L) mainPositions.remove(chatId) else mainPositions[chatId] = main
        if (archive == null || archive.order == 0L) archivePositions.remove(chatId) else archivePositions[chatId] = archive
    }

    // Riassunto di una chat qualsiasi, anche se non è nella lista principale (ricerca).
    @Synchronized
    fun summary(id: Long): ChatSummary? =
        chats[id]?.toSummary((mainPositions[id] ?: archivePositions[id])?.isPinned ?: false)

    @Synchronized
    fun senderName(sender: TdApi.MessageSender): String? = when (sender) {
        is TdApi.MessageSenderUser -> userNames[sender.userId]
        is TdApi.MessageSenderChat -> chats[sender.chatId]?.title
        else -> null
    }

    // La foto di profilo di chi ha scritto, per le notifiche.
    @Synchronized
    fun senderPhoto(sender: TdApi.MessageSender): AvatarPhoto? = when (sender) {
        is TdApi.MessageSenderUser -> userPhotos[sender.userId]
        is TdApi.MessageSenderChat -> chats[sender.chatId]?.photo.toAvatar()
        else -> null
    }

    private val publisher = Coalescer(150) { synchronized(this) { publishNow() } }

    private fun publish() = publisher.request()

    private fun publishNow() {
        _list.value = sorted(mainPositions)
        _archive.value = sorted(archivePositions)
    }

    private fun sorted(positions: Map<Long, TdApi.ChatPosition>): List<ChatSummary> =
        positions.entries
            .sortedByDescending { it.value.order }
            .mapNotNull { (id, position) -> chats[id]?.toSummary(position.isPinned) }

    private fun TdApi.Chat.toSummary(pinned: Boolean): ChatSummary {
        val kind = kind()
        val secret = secretState(id)
        return ChatSummary(
            id = id,
            title = if (kind == ChatKind.Saved) TdLabels.savedMessages else title,
            kind = kind,
            // Di una chat segreta l'elenco non dice niente: né testo né chi ha scritto.
            lastMessage = if (secret != null) {
                lastMessage?.let { LastMessage(ContentKind.Service, "", outgoing = false, senderName = null, date = it.date) }
            } else {
                lastMessage?.toLastMessage(kind)
            },
            // Gruppo con argomenti non ancora contato: niente numero piuttosto che quello vecchio
            // di Telegram, che poi sparirebbe; compare appena arrivano le somme degli argomenti.
            unreadCount = forumCounts[id]?.let { it.unread + maxOf(0, unreadCount - it.chatUnread) }
                ?: when {
                    isForum() -> 0
                    readUpToLast(lastMessage, lastReadInboxMessageId) -> 0
                    else -> unreadCount
                },
            mentionCount = forumCounts[id]?.let { it.mentions + maxOf(0, unreadMentionCount - it.chatMentions) }
                ?: if (isForum()) 0 else unreadMentionCount,
            muted = isMuted(kind),
            pinned = pinned,
            markedUnread = isMarkedAsUnread,
            archived = id in archivePositions,
            canDeleteForAll = kind == ChatKind.Private && secret == null && canBeDeletedForAllUsers,
            isForum = isForum(),
            photo = photo.toAvatar(),
            canSend = canPost(this),
            secret = secret,
        )
    }

    private fun TdApi.Chat.isForum(): Boolean {
        val type = type
        return type is TdApi.ChatTypeSupergroup && !type.isChannel && type.supergroupId in forumSupergroups
    }

    private fun TdApi.Chat.kind(): ChatKind = when (val type = type) {
        is TdApi.ChatTypePrivate -> if (type.userId == myUserId) ChatKind.Saved else ChatKind.Private
        is TdApi.ChatTypeSupergroup -> if (type.isChannel) ChatKind.Channel else ChatKind.Group
        is TdApi.ChatTypeBasicGroup -> ChatKind.Group
        else -> ChatKind.Private
    }

    private fun TdApi.Chat.isMuted(kind: ChatKind): Boolean {
        val settings = notificationSettings
        val muteFor = if (settings.useDefaultMuteFor) {
            scopeMuteFor[if (kind == ChatKind.Saved) ChatKind.Private else kind] ?: 0
        } else {
            settings.muteFor
        }
        return muteFor > 0
    }

    private fun TdApi.Message.toLastMessage(chatKind: ChatKind): LastMessage {
        val sender = senderId
        val senderName = if (!isOutgoing && chatKind == ChatKind.Group && sender is TdApi.MessageSenderUser) {
            userNames[sender.userId]
        } else {
            null
        }
        val (kind, text) = describeMessage(this)
        val styles = if (text.isBlank()) emptyList() else content.formattedText()?.styles().orEmpty()
        // Un avviso dice già chi: niente "Tu:" o il nome davanti.
        val service = kind == ContentKind.Service
        return LastMessage(kind, text.replace('\n', ' '), isOutgoing && !service, senderName.takeUnless { service }, date, styles)
    }

    // Il contenuto di un messaggio, avvisi di servizio compresi.
    @Synchronized
    fun describeMessage(message: TdApi.Message, sayWho: Boolean = true): Pair<ContentKind, String> {
        val kind = chats[message.chatId]?.kind()
        val notice = message.notice(kind == ChatKind.Channel, sayWho && kind == ChatKind.Group, myUserId, ::senderName)
        return if (notice != null) ContentKind.Service to TdLabels.notice(notice) else message.content.describe()
    }

    // Quando si è entrati in un canale di cui si è semplici iscritti; 0 negli altri casi.
    @Synchronized
    fun channelJoinDate(chatId: Long): Int {
        val type = chats[chatId]?.type as? TdApi.ChatTypeSupergroup ?: return 0
        val group = supergroups[type.supergroupId] ?: return 0
        return if (type.isChannel && group.status is TdApi.ChatMemberStatusMember) group.date else 0
    }
}

// Tipo di contenuto e testo leggibile (testo, didascalia, nome del file...).
internal fun TdApi.MessageContent.describe(): Pair<ContentKind, String> = when (val content = this) {
    is TdApi.MessageText -> ContentKind.Text to content.text.text
    // Un articolo senza parole (solo foto, per esempio) resta un messaggio generico.
    is TdApi.MessageRichMessage -> content.message.plainText().text.let { (if (it.isBlank()) ContentKind.Other else ContentKind.Text) to it }
    // Telegram manda così un messaggio fatto di una sola emoji, e così il dado e gli altri giochi a sorte: qui sono testo.
    is TdApi.MessageAnimatedEmoji -> ContentKind.Text to content.emoji
    is TdApi.MessageDice -> ContentKind.Text to content.emoji
    is TdApi.MessagePhoto -> ContentKind.Photo to content.caption.text
    is TdApi.MessageVideo -> ContentKind.Video to content.caption.text
    is TdApi.MessageDocument -> ContentKind.File to content.caption.text.ifBlank { content.document.fileName }
    is TdApi.MessageVoiceNote -> ContentKind.Voice to content.caption.text
    is TdApi.MessageVideoNote -> ContentKind.VideoNote to ""
    is TdApi.MessageSticker -> ContentKind.Sticker to content.sticker.emoji
    is TdApi.MessageAnimation -> ContentKind.Gif to content.caption.text
    is TdApi.MessageAudio -> ContentKind.Audio to content.audio.title.ifBlank { content.audio.fileName }
    is TdApi.MessagePoll -> ContentKind.Poll to content.poll.question.text
    is TdApi.MessageLocation -> ContentKind.Location to ""
    is TdApi.MessageContact -> ContentKind.Contact to "${content.contact.firstName} ${content.contact.lastName}".trim()
    is TdApi.MessageExpiredPhoto, is TdApi.MessageExpiredVideo,
    is TdApi.MessageExpiredVideoNote, is TdApi.MessageExpiredVoiceNote -> ContentKind.Expired to ""
    else -> ContentKind.Other to ""
}
