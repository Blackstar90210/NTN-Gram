package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

// Dove porta un link di Telegram (t.me/..., tg://...).
sealed interface LinkTarget {
    // Una chat, con eventualmente il messaggio e l'argomento a cui punta il link. botStart: il codice per avviare un bot.
    data class Chat(val chatId: Long, val messageId: Long = 0, val topicId: Int = 0, val botStart: String? = null) : LinkTarget

    // Un invito a un gruppo o canale: prima di entrare si chiede conferma.
    data class Invite(val link: String, val title: String, val members: Int) : LinkTarget

    // Un link che NTN-Gram non sa ancora aprire (sticker, bot con pagina web, impostazioni...).
    data object Unsupported : LinkTarget
}

// TDLib dice che tipo di link è; poi si cerca la chat giusta. Se già si fa parte del gruppo
// di un invito, si apre direttamente.
internal suspend fun Client.resolveLink(url: String): LinkTarget {
    return when (val type = query(TdApi.GetInternalLinkType(url))) {
        is TdApi.InternalLinkTypePublicChat -> LinkTarget.Chat(query(TdApi.SearchPublicChat(type.chatUsername)).id)
        // Il codice non parte da solo nemmeno se il link lo chiede (autostart): serve sempre un tocco su "Avvia".
        is TdApi.InternalLinkTypeBotStart ->
            LinkTarget.Chat(query(TdApi.SearchPublicChat(type.botUsername)).id, botStart = type.startParameter)
        is TdApi.InternalLinkTypeMessage -> {
            val info = query(TdApi.GetMessageLinkInfo(type.url))
            if (info.chatId == 0L) {
                LinkTarget.Unsupported
            } else {
                val topic = (info.topicId as? TdApi.MessageTopicForum)?.forumTopicId ?: 0
                LinkTarget.Chat(info.chatId, info.message?.id ?: 0L, topic)
            }
        }
        is TdApi.InternalLinkTypeChatInvite -> {
            val info = query(TdApi.CheckChatInviteLink(type.inviteLink))
            if (info.chatId != 0L) {
                LinkTarget.Chat(info.chatId)
            } else {
                LinkTarget.Invite(type.inviteLink, info.title, info.memberCount)
            }
        }
        is TdApi.InternalLinkTypeSavedMessages -> LinkTarget.Chat(privateChat(query(TdApi.GetMe()).id))
        is TdApi.InternalLinkTypeUserPhoneNumber -> {
            val user = query(TdApi.SearchUserByPhoneNumber(type.phoneNumber, false))
            LinkTarget.Chat(privateChat(user.id))
        }
        else -> LinkTarget.Unsupported
    }
}

// Entra nel gruppo o canale di un invito (già confermato da chi usa l'app) e restituisce la chat.
// 0 se serve l'approvazione degli amministratori: la richiesta è partita ma non si è ancora dentro.
internal suspend fun Client.joinInvite(link: String): Long =
    (query(TdApi.JoinChatByInviteLink(link)) as? TdApi.ChatJoinResultSuccess)?.chatId ?: 0L
