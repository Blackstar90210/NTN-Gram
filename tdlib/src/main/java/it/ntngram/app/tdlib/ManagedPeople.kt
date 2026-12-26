package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

// Quello che si può concedere a un amministratore da NTN-Gram. Gli altri permessi di Telegram restano come sono.
enum class AdminRight { Post, Edit, Delete, Ban, Info, Invite, Pin, Promote }

private val channelRights = listOf(AdminRight.Post, AdminRight.Edit, AdminRight.Delete, AdminRight.Info, AdminRight.Invite, AdminRight.Promote)
private val groupRights = listOf(AdminRight.Delete, AdminRight.Ban, AdminRight.Invite, AdminRight.Info, AdminRight.Pin, AdminRight.Promote)

fun adminRightsFor(kind: ManagedKind): List<AdminRight> = if (kind == ManagedKind.Channel) channelRights else groupRights

internal fun TdApi.ChatAdministratorRights.toSet(): Set<AdminRight> = buildSet {
    if (canPostMessages) add(AdminRight.Post)
    if (canEditMessages) add(AdminRight.Edit)
    if (canDeleteMessages) add(AdminRight.Delete)
    if (canRestrictMembers) add(AdminRight.Ban)
    if (canChangeInfo) add(AdminRight.Info)
    if (canInviteUsers) add(AdminRight.Invite)
    if (canPinMessages) add(AdminRight.Pin)
    if (canPromoteMembers) add(AdminRight.Promote)
}

// Cambia solo i permessi in shown, gli altri restano com'erano.
internal fun TdApi.ChatAdministratorRights.with(chosen: Set<AdminRight>, shown: Collection<AdminRight>) = apply {
    canManageChat = true
    if (AdminRight.Post in shown) canPostMessages = AdminRight.Post in chosen
    if (AdminRight.Edit in shown) canEditMessages = AdminRight.Edit in chosen
    if (AdminRight.Delete in shown) canDeleteMessages = AdminRight.Delete in chosen
    if (AdminRight.Ban in shown) canRestrictMembers = AdminRight.Ban in chosen
    if (AdminRight.Info in shown) canChangeInfo = AdminRight.Info in chosen
    if (AdminRight.Invite in shown) canInviteUsers = AdminRight.Invite in chosen
    if (AdminRight.Pin in shown) canPinMessages = AdminRight.Pin in chosen
    if (AdminRight.Promote in shown) canPromoteMembers = AdminRight.Promote in chosen
}

// Quello che possono fare i membri di un gruppo che non sono amministratori.
enum class MemberPermission { Write, Media, Files, Pin, Invite, Info }

internal fun TdApi.ChatPermissions.toSet(): Set<MemberPermission> = buildSet {
    if (canSendBasicMessages) add(MemberPermission.Write)
    if (canSendPhotos && canSendVideos) add(MemberPermission.Media)
    if (canSendVoiceNotes && canSendDocuments) add(MemberPermission.Files)
    if (canPinMessages) add(MemberPermission.Pin)
    if (canInviteUsers) add(MemberPermission.Invite)
    if (canChangeInfo) add(MemberPermission.Info)
}

// Tocca solo le voci cambiate: chi ha scelto altro da un'altra app non lo perde. Ogni voce porta con sé i permessi
// vicini che qui non si vedono: chi non può scrivere non manda nemmeno sticker e sondaggi.
internal fun TdApi.ChatPermissions.with(chosen: Set<MemberPermission>) = apply {
    val before = toSet()
    (MemberPermission.entries.filter { (it in before) != (it in chosen) }).forEach { permission ->
        val on = permission in chosen
        when (permission) {
            MemberPermission.Write -> {
                canSendBasicMessages = on
                canSendPolls = on
                canSendOtherMessages = on
                canAddLinkPreviews = on
            }
            MemberPermission.Media -> {
                canSendPhotos = on
                canSendVideos = on
            }
            MemberPermission.Files -> {
                canSendVoiceNotes = on
                canSendDocuments = on
                canSendAudios = on
                canSendVideoNotes = on
            }
            MemberPermission.Pin -> canPinMessages = on
            MemberPermission.Invite -> canInviteUsers = on
            MemberPermission.Info -> canChangeInfo = on
        }
    }
}

// Fino a 200 persone: per trovare le altre c'è la ricerca.
internal suspend fun Client.managedPeople(chatId: Long, search: String): List<Member> = when (val type = query(TdApi.GetChat(chatId)).type) {
    is TdApi.ChatTypeSupergroup -> {
        val filter = if (search.isBlank()) TdApi.SupergroupMembersFilterRecent() else TdApi.SupergroupMembersFilterSearch(search.trim())
        members(query(TdApi.GetSupergroupMembers(type.supergroupId, filter, 0, 200)).members, 0)
    }
    is TdApi.ChatTypeBasicGroup -> {
        val full = query(TdApi.GetBasicGroupFullInfo(type.basicGroupId))
        members(full.members, full.creatorUserId).filter { it.name.contains(search.trim(), ignoreCase = true) }
    }
    else -> emptyList()
}

internal suspend fun Client.blockedPeople(chatId: Long): List<Member> {
    val type = query(TdApi.GetChat(chatId)).type as? TdApi.ChatTypeSupergroup ?: return emptyList()
    return members(query(TdApi.GetSupergroupMembers(type.supergroupId, TdApi.SupergroupMembersFilterBanned(""), 0, 200)).members, 0)
}

// Restituisce quante persone non si sono lasciate aggiungere.
internal suspend fun Client.addPeople(chatId: Long, userIds: List<Long>): Int {
    if (query(TdApi.GetChat(chatId)).type is TdApi.ChatTypeBasicGroup) {
        return userIds.sumOf { query(TdApi.AddChatMember(chatId, it, 0)).failedToAddMembers.size }
    }
    // Telegram ne accetta al massimo 20 per volta nei gruppi.
    return userIds.chunked(20).sumOf { query(TdApi.AddChatMembers(chatId, it.toLongArray())).failedToAddMembers.size }
}

// Nei supergruppi e nei canali chi è tolto non può rientrare finché resta tra le persone bloccate.
internal suspend fun Client.removePerson(chatId: Long, userId: Long) {
    val basic = query(TdApi.GetChat(chatId)).type is TdApi.ChatTypeBasicGroup
    setStatus(chatId, userId, if (basic) TdApi.ChatMemberStatusLeft() else TdApi.ChatMemberStatusBanned(0))
}

internal suspend fun Client.unblockPerson(chatId: Long, userId: Long) = setStatus(chatId, userId, TdApi.ChatMemberStatusLeft())

// editable è falso per gli amministratori nominati da altri: Telegram non li lascia cambiare.
data class PersonRights(val admin: Boolean, val editable: Boolean, val rights: Set<AdminRight>)

internal suspend fun Client.personRights(chatId: Long, userId: Long): PersonRights =
    when (val status = query(TdApi.GetChatMember(chatId, TdApi.MessageSenderUser(userId))).status) {
        is TdApi.ChatMemberStatusAdministrator -> PersonRights(true, status.canBeEdited, status.rights.toSet())
        is TdApi.ChatMemberStatusCreator -> PersonRights(true, false, AdminRight.entries.toSet())
        else -> PersonRights(false, true, AdminRight.entries.toSet() - AdminRight.Promote)
    }

// Un gruppo piccolo non ha permessi diversi per ogni amministratore: prima diventa supergruppo.
// moved riceve il numero nuovo appena c'è, anche se poi la nomina non riesce.
internal suspend fun Client.saveAdmin(chatId: Long, userId: Long, chosen: Set<AdminRight>, shown: Collection<AdminRight>, moved: (Long) -> Unit) {
    val now = asSupergroup(chatId)
    if (now != chatId) moved(now)
    val old = query(TdApi.GetChatMember(now, TdApi.MessageSenderUser(userId))).status as? TdApi.ChatMemberStatusAdministrator
    val rights = (old?.rights ?: TdApi.ChatAdministratorRights()).with(chosen, shown)
    setStatus(now, userId, TdApi.ChatMemberStatusAdministrator(true, rights))
}

internal suspend fun Client.removeAdmin(chatId: Long, userId: Long) = setStatus(chatId, userId, TdApi.ChatMemberStatusMember(0))

private suspend fun Client.setStatus(chatId: Long, userId: Long, status: TdApi.ChatMemberStatus) {
    query(TdApi.SetChatMemberStatus(chatId, TdApi.MessageSenderUser(userId), status))
}

internal suspend fun Client.saveMemberPermissions(chatId: Long, chosen: Set<MemberPermission>) {
    query(TdApi.SetChatPermissions(chatId, query(TdApi.GetChat(chatId)).permissions.with(chosen)))
}

internal suspend fun Client.deleteForEveryone(chatId: Long) {
    query(TdApi.DeleteChat(chatId))
}

internal suspend fun Client.leave(chatId: Long) {
    query(TdApi.LeaveChat(chatId))
}
