package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

enum class MemberRole { Owner, Admin, Member }

data class Member(val userId: Long, val name: String, val presence: Presence, val role: MemberRole, val photo: AvatarPhoto? = null)

// Quello che si vede nella scheda di una chat. I campi che non riguardano
// quel tipo di chat restano vuoti: il telefono solo per le persone, i membri solo per i gruppi.
data class ChatProfile(
    val chatId: Long,
    val title: String,
    val kind: ChatKind,
    val presence: Presence = Presence.Unknown,
    val phoneNumber: String? = null,
    val username: String? = null,
    val bio: String? = null,
    val description: String? = null,
    val memberCount: Int = 0,
    val inviteLink: String? = null,
    val members: List<Member> = emptyList(),
    // Secondi dopo cui i nuovi messaggi si cancellano da soli, 0 se disattivato.
    val autoDeleteTime: Int = 0,
    // Chat privata con una persona che si è bloccato.
    val blocked: Boolean = false,
    // Solo nelle chat segrete; secretKey manca finché l'altra persona non si collega.
    val secret: SecretState? = null,
    val secretKey: SecretKey? = null,
    // Chat privata con una persona vera: con lei si può aprire una chat segreta.
    val canStartSecret: Boolean = false,
    // La chat segreta già aperta con questa persona.
    val secretChatId: Long? = null,
)

// I numeri delle quattro schede del profilo; -1 quando Telegram non li fornisce.
data class ChatCounts(val messages: Int, val photosVideos: Int, val files: Int, val links: Int)

// topicId: l'argomento del messaggio nei gruppi che ne hanno, 0 altrimenti.
data class SharedLink(val messageId: Long, val url: String, val text: String, val date: Int, val topicId: Int = 0)

// Foto o video mandato nella chat, per la griglia della scheda.
data class SharedMedia(val messageId: Long, val kind: ContentKind, val media: Media, val topicId: Int = 0)

// nextFrom è il messaggio da cui chiedere gli elementi più vecchi, 0 se non ce ne sono altri.
data class SharedMediaPage(val items: List<SharedMedia>, val totalCount: Int, val nextFrom: Long = 0L)

// Cosa mostrare nella pagina "Foto e video".
enum class MediaFilter { All, Photos, Videos }

// Notifiche di una chat: quelle della sua categoria, oppure scelte a mano.
// mutedUntil è l'istante (secondi Unix) in cui tornano attive, 0 se sono attive,
// Int.MAX_VALUE se sono silenziate per sempre.
data class ChatMute(val useDefault: Boolean, val mutedUntil: Int)

internal suspend fun Client.chatProfile(store: ChatStore, chatId: Long): ChatProfile {
    val chat = query(TdApi.GetChat(chatId))
    return basicProfile(store, chat).copy(autoDeleteTime = chat.messageAutoDeleteTime, blocked = chat.blockList != null)
}

private suspend fun Client.basicProfile(store: ChatStore, chat: TdApi.Chat): ChatProfile {
    val chatId = chat.id
    val kind = store.kindOf(chat)
    val title = if (kind == ChatKind.Saved) TdLabels.savedMessages else chat.title
    return when (val type = chat.type) {
        is TdApi.ChatTypePrivate -> {
            val user = query(TdApi.GetUser(type.userId))
            val full = runCatching { query(TdApi.GetUserFullInfo(type.userId)) }.getOrNull()
            ChatProfile(
                chatId = chatId,
                title = title,
                kind = kind,
                presence = user.presence(),
                phoneNumber = user.phoneNumber.takeIf { it.isNotBlank() },
                username = user.usernames?.activeUsernames?.firstOrNull(),
                bio = full?.bio?.text?.takeIf { it.isNotBlank() },
                canStartSecret = kind == ChatKind.Private && user.type is TdApi.UserTypeRegular && !user.isSupport,
                secretChatId = store.secretChatWith(type.userId),
            )
        }
        is TdApi.ChatTypeSecret -> {
            val user = query(TdApi.GetUser(type.userId))
            ChatProfile(
                chatId = chatId,
                title = title,
                kind = kind,
                presence = user.presence(),
                username = user.usernames?.activeUsernames?.firstOrNull(),
                secret = store.secretState(chatId),
                secretKey = store.secretChat(chatId)?.keyHash?.takeIf { it.isNotEmpty() }?.let(::SecretKey),
            )
        }
        is TdApi.ChatTypeBasicGroup -> {
            val full = query(TdApi.GetBasicGroupFullInfo(type.basicGroupId))
            ChatProfile(
                chatId = chatId,
                title = title,
                kind = kind,
                description = full.description.takeIf { it.isNotBlank() },
                memberCount = full.members.size,
                inviteLink = full.inviteLink?.inviteLink,
                members = members(full.members, full.creatorUserId),
            )
        }
        is TdApi.ChatTypeSupergroup -> {
            val group = query(TdApi.GetSupergroup(type.supergroupId))
            val full = runCatching { query(TdApi.GetSupergroupFullInfo(type.supergroupId)) }.getOrNull()
            // Nei canali e nei gruppi con i membri nascosti l'elenco non è disponibile.
            val list = if (full?.canGetMembers == true && !type.isChannel) {
                runCatching {
                    query(TdApi.GetSupergroupMembers(type.supergroupId, TdApi.SupergroupMembersFilterRecent(), 0, 200)).members
                }.getOrNull()
            } else {
                null
            }
            val username = group.usernames?.activeUsernames?.firstOrNull()
            ChatProfile(
                chatId = chatId,
                title = title,
                kind = kind,
                username = username,
                description = full?.description?.takeIf { it.isNotBlank() },
                memberCount = full?.memberCount?.takeIf { it > 0 } ?: group.memberCount,
                inviteLink = username?.let { "https://t.me/$it" } ?: full?.inviteLink?.inviteLink,
                members = list?.let { members(it, 0) } ?: emptyList(),
            )
        }
        else -> ChatProfile(chatId, title, kind)
    }
}

// Prima il creatore, poi gli amministratori, poi gli altri in ordine alfabetico.
internal suspend fun Client.members(list: Array<TdApi.ChatMember>, creatorUserId: Long): List<Member> =
    list.mapNotNull { member ->
        val sender = member.memberId as? TdApi.MessageSenderUser ?: return@mapNotNull null
        val user = runCatching { query(TdApi.GetUser(sender.userId)) }.getOrNull() ?: return@mapNotNull null
        val role = when {
            member.status is TdApi.ChatMemberStatusCreator || user.id == creatorUserId -> MemberRole.Owner
            member.status is TdApi.ChatMemberStatusAdministrator -> MemberRole.Admin
            else -> MemberRole.Member
        }
        val name = listOf(user.firstName, user.lastName).filter { it.isNotBlank() }.joinToString(" ")
        Member(user.id, name, user.presence(), role, user.profilePhoto.toAvatar())
    }.sortedWith(compareBy<Member> { it.role.ordinal }.thenBy { it.name.lowercase() })

// Il totale dei messaggi arriva solo da una ricerca senza filtro.
internal suspend fun Client.messageCount(chatId: Long): Int =
    query(TdApi.SearchChatMessages(chatId, null, "", null, 0, 0, 1, null)).totalCount

internal suspend fun Client.chatCounts(chatId: Long): ChatCounts {
    suspend fun count(filter: TdApi.SearchMessagesFilter) =
        runCatching { query(TdApi.GetChatMessageCount(chatId, null, filter, false)).count }.getOrDefault(-1)
    val messages = runCatching { messageCount(chatId) }.getOrDefault(-1)
    return ChatCounts(
        messages = messages,
        photosVideos = count(TdApi.SearchMessagesFilterPhotoAndVideo()),
        files = count(TdApi.SearchMessagesFilterDocument()),
        links = count(TdApi.SearchMessagesFilterUrl()),
    )
}

// Se il contenuto di un messaggio si può salvare sul telefono: alcune chat lo vietano.
internal suspend fun Client.canSave(chatId: Long, messageId: Long): Boolean =
    query(TdApi.GetMessageProperties(chatId, messageId)).canBeSaved

private fun TdApi.Message.forumTopic(): Int = (topicId as? TdApi.MessageTopicForum)?.forumTopicId ?: 0

// Foto e video della chat (o i file), dal più recente. from: da quale messaggio andare indietro, 0 = dall'ultimo.
internal suspend fun Client.sharedMedia(
    fileStore: FileStore,
    chatId: Long,
    files: Boolean = false,
    only: MediaFilter = MediaFilter.All,
    from: Long = 0L,
    limit: Int = 60,
): SharedMediaPage {
    val filter = when {
        files -> TdApi.SearchMessagesFilterDocument()
        only == MediaFilter.Photos -> TdApi.SearchMessagesFilterPhoto()
        only == MediaFilter.Videos -> TdApi.SearchMessagesFilterVideo()
        else -> TdApi.SearchMessagesFilterPhotoAndVideo()
    }
    val found = query(TdApi.SearchChatMessages(chatId, null, "", null, from, 0, limit, filter))
    val items = found.messages.mapNotNull { message ->
        fileStore.put(*message.content.files())
        val media = message.content.media() ?: return@mapNotNull null
        SharedMedia(message.id, message.content.describe().first, media, message.forumTopic())
    }
    return SharedMediaPage(items, if (found.totalCount >= 0) found.totalCount else items.size, found.nextFromMessageId)
}

// Gli ultimi link mandati nella chat: uno per messaggio, con il testo del messaggio.
internal suspend fun Client.sharedLinks(chatId: Long, limit: Int = 60): List<SharedLink> {
    val found = query(TdApi.SearchChatMessages(chatId, null, "", null, 0, 0, limit, TdApi.SearchMessagesFilterUrl()))
    return found.messages.mapNotNull { message ->
        val text = when (val content = message.content) {
            is TdApi.MessageText -> content.text
            is TdApi.MessagePhoto -> content.caption
            is TdApi.MessageVideo -> content.caption
            is TdApi.MessageDocument -> content.caption
            else -> null
        } ?: return@mapNotNull null
        val preview = (message.content as? TdApi.MessageText)?.linkPreview?.url
        val url = preview ?: text.entities.firstNotNullOfOrNull { entity ->
            when (val type = entity.type) {
                is TdApi.TextEntityTypeTextUrl -> type.url
                is TdApi.TextEntityTypeUrl -> text.text.substring(entity.offset, entity.offset + entity.length)
                else -> null
            }
        } ?: return@mapNotNull null
        SharedLink(message.id, url, text.text, message.date, message.forumTopic())
    }
}

internal suspend fun Client.setAutoDelete(chatId: Long, seconds: Int) {
    query(TdApi.SetChatMessageAutoDeleteTime(chatId, seconds))
}

internal suspend fun Client.chatMute(chatId: Long): ChatMute {
    val settings = query(TdApi.GetChat(chatId)).notificationSettings
    return ChatMute(settings.useDefaultMuteFor, mutedUntil(settings.muteFor))
}

// seconds: null torna alle impostazioni della categoria, 0 attiva, altrimenti silenzia per quel tempo.
internal suspend fun Client.setChatMute(chatId: Long, seconds: Int?) {
    val current = query(TdApi.GetChat(chatId)).notificationSettings
    current.useDefaultMuteFor = seconds == null
    current.muteFor = seconds ?: 0
    query(TdApi.SetChatNotificationSettings(chatId, current))
}

private fun mutedUntil(muteFor: Int): Int = when {
    muteFor <= 0 -> 0
    // Oltre un anno vale come "per sempre".
    muteFor > 366 * 24 * 3600 -> Int.MAX_VALUE
    else -> (System.currentTimeMillis() / 1000).toInt() + muteFor
}

private fun ChatKind.scope(): TdApi.NotificationSettingsScope = when (this) {
    ChatKind.Group -> TdApi.NotificationSettingsScopeGroupChats()
    ChatKind.Channel -> TdApi.NotificationSettingsScopeChannelChats()
    else -> TdApi.NotificationSettingsScopePrivateChats()
}

// true se le notifiche di quella categoria (chat private, gruppi, canali) sono attive.
internal suspend fun Client.categoryEnabled(kind: ChatKind): Boolean =
    query(TdApi.GetScopeNotificationSettings(kind.scope())).muteFor == 0

internal suspend fun Client.setCategoryEnabled(kind: ChatKind, enabled: Boolean) {
    val current = query(TdApi.GetScopeNotificationSettings(kind.scope()))
    current.muteFor = if (enabled) 0 else Int.MAX_VALUE
    query(TdApi.SetScopeNotificationSettings(kind.scope(), current))
}
