package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

enum class ManagedKind { Channel, Group, Bot }

// Un canale, un gruppo o un bot della sezione "Gestiti": solo quelli di cui si è proprietari o amministratori.
// id è la chat; per i bot è l'utente, perché la chat con il bot potrebbe non esistere ancora.
data class Managed(
    val id: Long,
    val kind: ManagedKind,
    val title: String,
    val photo: AvatarPhoto?,
    // Iscritti, membri o utenti attivi; 0 finché Telegram non lo dice.
    val people: Int,
    val owner: Boolean,
    // Quante persone hanno chiesto di entrare.
    val requests: Int = 0,
    val username: String? = null,
)

// Prima quelli di cui si è proprietari, poi in ordine alfabetico.
internal fun List<Managed>.inOrder(): List<Managed> = sortedWith(compareBy<Managed> { !it.owner }.thenBy { it.title.lowercase() })

internal fun TdApi.ChatMemberStatus?.manages(): Boolean =
    this is TdApi.ChatMemberStatusCreator || this is TdApi.ChatMemberStatusAdministrator

// I bot creati con questo account, chiesti a Telegram ogni volta che si apre "Gestiti".
internal suspend fun Client.ownedBots(): List<Managed> =
    query(TdApi.GetOwnedBots()).userIds.toList().mapNotNull { id ->
        val user = query(TdApi.GetUser(id))
        // Un bot eliminato può restare nell'elenco come account eliminato.
        val type = user.type as? TdApi.UserTypeBot ?: return@mapNotNull null
        Managed(
            id = id,
            kind = ManagedKind.Bot,
            title = user.firstName.ifBlank { user.lastName },
            photo = user.profilePhoto.toAvatar(),
            people = type.activeUserCount,
            owner = true,
            username = user.usernames?.activeUsernames?.firstOrNull(),
        )
    }.inOrder()

// Un gruppo o un canale appena creato. Quello che non è riuscito dopo la creazione non la annulla: si dice e basta.
data class Created(
    val chatId: Long,
    // Le persone che non si lasciano aggiungere ai gruppi da chiunque.
    val notAdded: Int = 0,
    val photoFailed: Boolean = false,
    val addressFailed: Boolean = false,
)

internal suspend fun Client.createGroup(title: String, userIds: List<Long>, photoPath: String?): Created {
    val group = query(TdApi.CreateNewBasicGroupChat(userIds.toLongArray(), title, 0))
    return Created(
        chatId = group.chatId,
        notAdded = group.failedToAddMembers?.failedToAddMembers?.size ?: 0,
        photoFailed = photoPath != null && !works { setChatPhoto(group.chatId, photoPath) },
    )
}

// address: il nome dopo "t.me/" di un canale pubblico, null se nasce privato.
internal suspend fun Client.createChannel(title: String, description: String, photoPath: String?, address: String?): Created {
    val chat = query(TdApi.CreateNewSupergroupChat(title, false, true, description, null, 0, false))
    return Created(
        chatId = chat.id,
        photoFailed = photoPath != null && !works { setChatPhoto(chat.id, photoPath) },
        addressFailed = address != null && !works { setAddress(chat.id, address) },
    )
}

private suspend fun works(block: suspend () -> Unit): Boolean = try {
    block()
    true
} catch (e: TelegramException) {
    Diag.log("Gestiti: non riuscito (${e.code})")
    false
}

internal suspend fun Client.setChatPhoto(chatId: Long, path: String) {
    query(TdApi.SetChatPhoto(chatId, TdApi.InputChatPhotoStatic(TdApi.InputFileLocal(path))))
}

// Vuoto: il gruppo o il canale diventa privato.
internal suspend fun Client.setAddress(chatId: Long, address: String) {
    val type = query(TdApi.GetChat(chatId)).type as? TdApi.ChatTypeSupergroup ?: return
    query(TdApi.SetSupergroupUsername(type.supergroupId, address))
}

enum class AddressCheck { Free, Invalid, Taken, TooMany, Unavailable }

// Se un indirizzo pubblico si può usare; chatId 0 per una chat ancora da creare.
internal suspend fun Client.checkAddress(chatId: Long, address: String): AddressCheck =
    when (query(TdApi.CheckChatUsername(chatId, address))) {
        is TdApi.CheckChatUsernameResultOk -> AddressCheck.Free
        is TdApi.CheckChatUsernameResultUsernameInvalid -> AddressCheck.Invalid
        // In vendita su Fragment: da qui non si può avere.
        is TdApi.CheckChatUsernameResultUsernameOccupied, is TdApi.CheckChatUsernameResultUsernamePurchasable -> AddressCheck.Taken
        is TdApi.CheckChatUsernameResultPublicChatsTooMany -> AddressCheck.TooMany
        else -> AddressCheck.Unavailable
    }
