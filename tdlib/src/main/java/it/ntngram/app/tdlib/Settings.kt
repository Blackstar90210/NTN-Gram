package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

// I dati del profilo che si possono modificare.
data class Profile(val firstName: String, val lastName: String, val username: String, val bio: String)

// Le voci di privacy mostrate dal client, come nelle app ufficiali.
enum class PrivacyItem {
    PhoneNumber,
    LastSeen,
    ProfilePhoto,
    Bio,
    Forwards,
    Calls,
    ChatInvites,
}

// Il livello di base di una voce di privacy.
enum class PrivacyLevel { Everyone, Contacts, Nobody }

// hasExceptions: ci sono eccezioni per singole persone o chat, impostate da un'altra app.
data class Privacy(val level: PrivacyLevel, val hasExceptions: Boolean)

data class ActiveSession(
    val id: Long,
    val isCurrent: Boolean,
    val appName: String,
    val appVersion: String,
    val official: Boolean,
    val device: String,
    val system: String,
    val location: String,
    val lastActive: Int,
)

internal suspend fun Client.loadProfile(): Profile {
    val me = query(TdApi.GetMe())
    val full = query(TdApi.GetUserFullInfo(me.id))
    return Profile(
        firstName = me.firstName,
        lastName = me.lastName,
        username = me.usernames?.editableUsername.orEmpty(),
        bio = full.bio?.text.orEmpty(),
    )
}

// Manda a Telegram solo quello che è cambiato.
internal suspend fun Client.saveProfile(old: Profile, new: Profile) {
    if (new.firstName != old.firstName || new.lastName != old.lastName) {
        query(TdApi.SetName(new.firstName, new.lastName))
    }
    if (new.bio != old.bio) query(TdApi.SetBio(new.bio))
    if (new.username != old.username) query(TdApi.SetUsername(new.username))
}

internal suspend fun Client.privacy(item: PrivacyItem): Privacy {
    val rules = query(TdApi.GetUserPrivacySettingRules(item.toSetting())).rules
    val level = rules.firstNotNullOfOrNull { it.toLevel() } ?: PrivacyLevel.Nobody
    return Privacy(level, rules.any { it.toLevel() == null })
}

// Cambia solo la regola di base: le eccezioni restano, prima della regola,
// perché Telegram applica la prima regola che vale per una persona.
internal suspend fun Client.setPrivacy(item: PrivacyItem, level: PrivacyLevel) {
    val setting = item.toSetting()
    val exceptions = query(TdApi.GetUserPrivacySettingRules(setting)).rules.filter { it.toLevel() == null }
    val base = when (level) {
        PrivacyLevel.Everyone -> TdApi.UserPrivacySettingRuleAllowAll()
        PrivacyLevel.Contacts -> TdApi.UserPrivacySettingRuleAllowContacts()
        PrivacyLevel.Nobody -> TdApi.UserPrivacySettingRuleRestrictAll()
    }
    query(TdApi.SetUserPrivacySettingRules(setting, TdApi.UserPrivacySettingRules((exceptions + base).toTypedArray())))
}

// Prima questo dispositivo, poi le altre sessioni dalla più recente.
internal suspend fun Client.activeSessions(): List<ActiveSession> =
    query(TdApi.GetActiveSessions()).sessions
        .map { it.toActiveSession() }
        .sortedWith(compareByDescending<ActiveSession> { it.isCurrent }.thenByDescending { it.lastActive })

private fun TdApi.UserPrivacySettingRule.toLevel(): PrivacyLevel? = when (this) {
    is TdApi.UserPrivacySettingRuleAllowAll -> PrivacyLevel.Everyone
    is TdApi.UserPrivacySettingRuleAllowContacts -> PrivacyLevel.Contacts
    is TdApi.UserPrivacySettingRuleRestrictAll -> PrivacyLevel.Nobody
    else -> null
}

private fun PrivacyItem.toSetting(): TdApi.UserPrivacySetting = when (this) {
    PrivacyItem.PhoneNumber -> TdApi.UserPrivacySettingShowPhoneNumber()
    PrivacyItem.LastSeen -> TdApi.UserPrivacySettingShowStatus()
    PrivacyItem.ProfilePhoto -> TdApi.UserPrivacySettingShowProfilePhoto()
    PrivacyItem.Bio -> TdApi.UserPrivacySettingShowBio()
    PrivacyItem.Forwards -> TdApi.UserPrivacySettingShowLinkInForwardedMessages()
    PrivacyItem.Calls -> TdApi.UserPrivacySettingAllowCalls()
    PrivacyItem.ChatInvites -> TdApi.UserPrivacySettingAllowChatInvites()
}

private fun TdApi.Session.toActiveSession() = ActiveSession(
    id = id,
    isCurrent = isCurrent,
    appName = applicationName,
    appVersion = applicationVersion,
    official = isOfficialApplication,
    device = deviceModel,
    system = listOf(platform, systemVersion).filter { it.isNotBlank() }.joinToString(" "),
    location = location,
    lastActive = lastActiveDate,
)
