package it.ntngram.app

import it.ntngram.app.tdlib.Notice
import it.ntngram.app.tdlib.NoticeKind

// La frase di un avviso di servizio, mostrata in chat, nella lista e nelle notifiche.
fun noticeText(n: Notice): String {
    val who = n.who.ifBlank { tr(R.string.utente) }
    fun per(channel: Int, group: Int) = if (n.channel) channel else group
    val text = when (n.kind) {
        NoticeKind.ChatCreated -> tr(per(R.string.avviso_canale_creato, R.string.avviso_gruppo_creato))
        NoticeKind.TitleChanged -> tr(per(R.string.avviso_nome_canale, R.string.avviso_nome_gruppo), n.detail)
        NoticeKind.PhotoChanged -> tr(per(R.string.avviso_foto_canale, R.string.avviso_foto_gruppo))
        NoticeKind.PhotoRemoved -> tr(per(R.string.avviso_foto_canale_tolta, R.string.avviso_foto_gruppo_tolta))
        NoticeKind.Joined ->
            if (n.byMe) tr(per(R.string.avviso_ti_sei_unito_canale, R.string.avviso_ti_sei_unito_gruppo))
            else tr(R.string.avviso_si_e_unito, who)
        NoticeKind.Added -> when {
            n.byMe -> tr(R.string.avviso_hai_aggiunto, n.targets)
            n.toMe -> tr(R.string.avviso_ti_ha_aggiunto, who)
            else -> tr(R.string.avviso_ha_aggiunto, who, n.targets)
        }
        NoticeKind.Left -> if (n.byMe) tr(R.string.avviso_sei_uscito) else tr(R.string.avviso_e_uscito, who)
        NoticeKind.Removed -> when {
            n.byMe -> tr(R.string.avviso_hai_rimosso, n.targets)
            n.toMe -> tr(R.string.avviso_ti_ha_rimosso, who)
            else -> tr(R.string.avviso_ha_rimosso, who, n.targets)
        }
        NoticeKind.Pinned -> tr(R.string.avviso_fissato)
        NoticeKind.TimerOn -> tr(R.string.avviso_timer_acceso, autoDeleteLabel(n.seconds))
        NoticeKind.TimerOff -> tr(R.string.avviso_timer_spento)
        NoticeKind.VideoChatStarted -> tr(R.string.avviso_videochat_avviata)
        NoticeKind.VideoChatEnded -> tr(R.string.avviso_videochat_finita)
        NoticeKind.VideoChatScheduled -> tr(R.string.avviso_videochat_programmata)
        NoticeKind.TopicCreated -> tr(R.string.avviso_argomento_creato, n.detail)
        NoticeKind.TopicEdited -> tr(R.string.avviso_argomento_modificato)
        NoticeKind.TopicClosed -> tr(R.string.avviso_argomento_chiuso)
        NoticeKind.TopicReopened -> tr(R.string.avviso_argomento_riaperto)
        NoticeKind.JoinedTelegram -> tr(R.string.avviso_su_telegram, who)
        NoticeKind.Upgraded -> tr(R.string.avviso_supergruppo)
    }
    // Nei gruppi si dice anche chi è stato, quando la frase non lo contiene già.
    val named = n.kind == NoticeKind.Joined || n.kind == NoticeKind.Added || n.kind == NoticeKind.Left ||
        n.kind == NoticeKind.Removed || n.kind == NoticeKind.JoinedTelegram
    return if (n.group && !named && n.who.isNotBlank()) "$text · ${if (n.byMe) tr(R.string.tu) else n.who}" else text
}
