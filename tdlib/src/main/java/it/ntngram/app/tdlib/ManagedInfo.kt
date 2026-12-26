package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

// Quello che si vede e si cambia nella pagina di gestione di un gruppo o di un canale.
data class ManagedInfo(
    val chatId: Long,
    val kind: ManagedKind,
    val title: String,
    val photo: AvatarPhoto?,
    val description: String,
    val people: Int,
    val owner: Boolean,
    val username: String?,
    // L'indirizzo che si può cambiare da qui, "" se non c'è: quelli comprati su Fragment non si cambiano.
    val address: String,
    // Il link d'invito principale; null se non c'è ancora o se non si può vedere.
    val link: String?,
    val admins: List<Member>,
    // L'utente che usa l'app e cosa può fare qui; il proprietario può tutto.
    val me: Long = 0,
    val rights: Set<AdminRight> = emptySet(),
    // Solo nei canali: sotto ogni post il nome di chi lo ha scritto.
    val signMessages: Boolean = false,
    // Solo nei gruppi: cosa possono fare i membri.
    val permissions: Set<MemberPermission> = emptySet(),
    // Le persone bloccate; null nei gruppi piccoli, che non ne hanno un elenco.
    val blocked: Int? = null,
    // Telegram non lascia eliminare i canali e i gruppi con molte persone.
    val canBeDeleted: Boolean = false,
    // Un gruppo piccolo: modalità lenta, messaggi di prima e argomenti lo fanno diventare un supergruppo.
    val basic: Boolean = false,
    val reactions: ChatReactions = ChatReactions(),
    // Secondi dopo cui i messaggi nuovi spariscono; 0 = mai.
    val autoDelete: Int = 0,
    val protectedContent: Boolean = false,
    // Secondi tra un messaggio e il successivo della stessa persona; 0 = spenta.
    val slowMode: Int = 0,
    // Per un canale il gruppo dei commenti, per un gruppo il suo canale; 0 se non c'è.
    val linkedChat: Long = 0,
    val linkedTitle: String = "",
    // Chi entra vede i messaggi scritti prima.
    val oldMessages: Boolean = false,
    // Nei gruppi pubblici si entra solo dopo il sì di un amministratore.
    val approves: Boolean = false,
    val topics: Boolean = false,
) {
    val canChangeInfo get() = owner || AdminRight.Info in rights
    val canInvite get() = owner || AdminRight.Invite in rights
    val canBan get() = owner || AdminRight.Ban in rights
    val canPromote get() = owner || AdminRight.Promote in rights
}

internal suspend fun Client.managedInfo(chatId: Long): ManagedInfo {
    val chat = query(TdApi.GetChat(chatId))
    val status: TdApi.ChatMemberStatus
    val info = when (val type = chat.type) {
        is TdApi.ChatTypeSupergroup -> {
            val group = query(TdApi.GetSupergroup(type.supergroupId))
            val full = query(TdApi.GetSupergroupFullInfo(type.supergroupId))
            status = group.status
            ManagedInfo(
                chatId = chatId,
                kind = if (type.isChannel) ManagedKind.Channel else ManagedKind.Group,
                title = chat.title,
                photo = chat.photo.toAvatar(),
                description = full.description,
                people = full.memberCount.takeIf { it > 0 } ?: group.memberCount,
                owner = status is TdApi.ChatMemberStatusCreator,
                username = group.usernames?.activeUsernames?.firstOrNull(),
                address = group.usernames?.editableUsername.orEmpty(),
                link = full.inviteLink?.inviteLink,
                admins = orEmpty { members(query(TdApi.GetSupergroupMembers(type.supergroupId, TdApi.SupergroupMembersFilterAdministrators(), 0, 200)).members, 0) },
                signMessages = group.signMessages,
                blocked = full.bannedCount,
                slowMode = full.slowModeDelay,
                linkedChat = full.linkedChatId,
                linkedTitle = if (full.linkedChatId == 0L) "" else titleOf(full.linkedChatId),
                oldMessages = full.isAllHistoryAvailable,
                approves = group.joinByRequest,
                topics = group.isForum,
            )
        }
        is TdApi.ChatTypeBasicGroup -> {
            val group = query(TdApi.GetBasicGroup(type.basicGroupId))
            val full = query(TdApi.GetBasicGroupFullInfo(type.basicGroupId))
            status = group.status
            ManagedInfo(
                chatId = chatId,
                kind = ManagedKind.Group,
                title = chat.title,
                photo = chat.photo.toAvatar(),
                description = full.description,
                people = group.memberCount,
                owner = status is TdApi.ChatMemberStatusCreator,
                username = null,
                address = "",
                link = full.inviteLink?.inviteLink,
                admins = members(full.members, full.creatorUserId).filter { it.role != MemberRole.Member },
                basic = true,
            )
        }
        else -> throw TelegramException(400, "CHAT_INVALID")
    }
    return info.copy(
        me = query(TdApi.GetMe()).id,
        rights = (status as? TdApi.ChatMemberStatusAdministrator)?.rights?.toSet().orEmpty(),
        permissions = if (info.kind == ManagedKind.Group) chat.permissions.toSet() else emptySet(),
        canBeDeleted = chat.canBeDeletedForAllUsers,
        reactions = chat.availableReactions.toReactions(),
        autoDelete = chat.messageAutoDeleteTime,
        protectedContent = chat.hasProtectedContent,
    )
}

private suspend fun Client.titleOf(chatId: Long): String = try {
    query(TdApi.GetChat(chatId)).title
} catch (e: TelegramException) {
    ""
}

private suspend fun <T> orEmpty(block: suspend () -> List<T>): List<T> = try {
    block()
} catch (e: TelegramException) {
    emptyList()
}

// Si manda solo quello che è cambiato: Telegram rifiuta un nome o una descrizione uguali a prima.
internal suspend fun Client.saveManaged(old: ManagedInfo, title: String, description: String, photoPath: String?) {
    if (title != old.title) query(TdApi.SetChatTitle(old.chatId, title))
    if (description != old.description) query(TdApi.SetChatDescription(old.chatId, description))
    if (photoPath != null) setChatPhoto(old.chatId, photoPath)
}

// Un gruppo piccolo diventa un supergruppo, l'unico tipo che può essere pubblico: i messaggi restano, cambia il
// numero della chat. Gli altri restano come sono.
internal suspend fun Client.asSupergroup(chatId: Long): Long {
    if (query(TdApi.GetChat(chatId)).type !is TdApi.ChatTypeBasicGroup) return chatId
    return query(TdApi.UpgradeBasicGroupChatToSupergroupChat(chatId)).id
}

internal suspend fun Client.setSignMessages(chatId: Long, sign: Boolean) {
    val type = query(TdApi.GetChat(chatId)).type as? TdApi.ChatTypeSupergroup ?: return
    val group = query(TdApi.GetSupergroup(type.supergroupId))
    query(TdApi.ToggleSupergroupSignMessages(type.supergroupId, sign, sign && group.showMessageSender))
}

// Il link di prima smette di funzionare; se non c'era, nasce il primo.
internal suspend fun Client.newInviteLink(chatId: Long): String = query(TdApi.ReplacePrimaryChatInviteLink(chatId)).inviteLink

// Una persona che ha chiesto di entrare, con la presentazione che ha scritto di sé.
data class JoinRequest(val userId: Long, val name: String, val bio: String, val photo: AvatarPhoto?)

internal suspend fun Client.joinRequests(chatId: Long): List<JoinRequest> =
    query(TdApi.GetChatJoinRequests(chatId, "", "", null, 100)).requests.map { request ->
        val user = query(TdApi.GetUser(request.userId))
        JoinRequest(user.id, user.fullName(), request.bio, user.profilePhoto.toAvatar())
    }

internal suspend fun Client.answerJoinRequest(chatId: Long, userId: Long, accept: Boolean) {
    query(TdApi.ProcessChatJoinRequest(chatId, userId, accept))
}

internal fun TdApi.User.fullName(): String = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ")

// Un bot creato con questo account. Chiave, comandi ed eliminazione restano a BotFather.
data class BotInfo(
    val userId: Long,
    val name: String,
    val username: String,
    val photo: AvatarPhoto?,
    // Quello che si legge aprendo la chat con il bot, prima di avviarlo.
    val description: String,
    val activeUsers: Int,
    val commands: Int,
    val canBeEdited: Boolean,
    val joinsGroups: Boolean,
    val readsAll: Boolean,
)

internal suspend fun Client.botInfo(userId: Long): BotInfo {
    val user = query(TdApi.GetUser(userId))
    val type = user.type as? TdApi.UserTypeBot ?: throw TelegramException(400, "BOT_INVALID")
    val full = query(TdApi.GetUserFullInfo(userId)).botInfo
    // Nome e descrizione per tutte le lingue: quelli visti nel profilo possono essere di una lingua sola.
    val name = if (type.canBeEdited) query(TdApi.GetBotName(userId, "")).text else user.fullName()
    val description = if (type.canBeEdited) query(TdApi.GetBotInfoDescription(userId, "")).text else full?.description.orEmpty()
    return BotInfo(
        userId = userId,
        name = name.ifBlank { user.fullName() },
        username = user.usernames?.activeUsernames?.firstOrNull().orEmpty(),
        photo = user.profilePhoto.toAvatar(),
        description = description,
        activeUsers = type.activeUserCount,
        commands = full?.commands?.size ?: 0,
        canBeEdited = type.canBeEdited,
        joinsGroups = type.canJoinGroups,
        readsAll = type.canReadAllGroupMessages,
    )
}

internal suspend fun Client.saveBot(old: BotInfo, name: String, description: String, photoPath: String?) {
    if (name != old.name) query(TdApi.SetBotName(old.userId, "", name))
    if (description != old.description) query(TdApi.SetBotInfoDescription(old.userId, "", description))
    if (photoPath != null) query(TdApi.SetBotProfilePhoto(old.userId, TdApi.InputChatPhotoStatic(TdApi.InputFileLocal(photoPath))))
}

internal suspend fun Client.setBotJoinsGroups(userId: Long, on: Boolean) {
    query(TdApi.SetBotSettings(userId, arrayOf(TdApi.BotSettingCanJoinGroups(on))))
}

internal suspend fun Client.setBotReadsAll(userId: Long, on: Boolean) {
    query(TdApi.SetBotSettings(userId, arrayOf(TdApi.BotSettingCanReadAllGroupMessages(on))))
}
