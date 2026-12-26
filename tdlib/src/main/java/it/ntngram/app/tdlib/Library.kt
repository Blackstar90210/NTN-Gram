package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

data class Contact(val userId: Long, val name: String, val presence: Presence, val photo: AvatarPhoto? = null)

// I contatti della rubrica di Telegram, in ordine alfabetico.
internal suspend fun Client.contacts(): List<Contact> =
    query(TdApi.GetContacts()).userIds
        .map { query(TdApi.GetUser(it)) }
        .map { user ->
            Contact(
                userId = user.id,
                name = listOf(user.firstName, user.lastName).filter { it.isNotBlank() }.joinToString(" "),
                presence = user.presence(),
                photo = user.profilePhoto.toAvatar(),
            )
        }
        .sortedBy { it.name.lowercase() }

// La chat privata con una persona, creata se non esiste ancora.
internal suspend fun Client.privateChat(userId: Long): Long = query(TdApi.CreatePrivateChat(userId, false)).id

// La chat pubblica di un @nome, per le menzioni e i link t.me.
internal suspend fun Client.publicChat(username: String): Long = query(TdApi.SearchPublicChat(username)).id
