package it.ntngram.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.Chip
import it.ntngram.app.designsystem.ChevronIcon
import it.ntngram.app.designsystem.DialogButton
import it.ntngram.app.designsystem.NtnBoxField
import it.ntngram.app.designsystem.NtnButton
import it.ntngram.app.designsystem.NtnDialog
import it.ntngram.app.designsystem.NtnSwitch
import it.ntngram.app.designsystem.emojiInColor
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.ChatReactions
import it.ntngram.app.tdlib.CommentsGroup
import it.ntngram.app.tdlib.EventFilter
import it.ntngram.app.tdlib.EventKind
import it.ntngram.app.tdlib.InviteLink
import it.ntngram.app.tdlib.ManagedEvent
import it.ntngram.app.tdlib.ManagedInfo
import it.ntngram.app.tdlib.ReactionsMode
import it.ntngram.app.tdlib.TelegramEngine

private const val HOUR = 3600
private const val DAY = 24 * HOUR
private const val LINK_NAME_MAX = 32

// Le regole di un gruppo o di un canale: ogni pagina sceglie e poi salva.

@Composable
private fun RadioPage(title: String, note: String, choices: List<Pair<String, Int>>, saved: Int, busy: Boolean, error: String?, onSave: (Int) -> Unit, onBack: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(saved) }
    ManagedPage(
        title, onBack, tr(if (busy) R.string.salvataggio else R.string.salva), { onSave(chosen) },
        enabled = chosen != saved && !busy && !LocalOffline.current, error = error,
    ) {
        itemsIndexed(choices, key = { _, choice -> choice.second }) { index, (label, value) ->
            ManagedRow(label, null, index, choices.lastIndex, role = Role.RadioButton, onClick = { chosen = value }) { CheckCircle(chosen == value) }
        }
        item(key = "nota") { ManagedNote(note) }
    }
}

// Una durata scelta da un'altra app resta visibile nell'elenco, al suo posto.
internal fun withCurrent(choices: List<Pair<String, Int>>, current: Int, label: (Int) -> String): List<Pair<String, Int>> =
    if (choices.any { it.second == current }) choices else (choices + (label(current) to current)).sortedBy { it.second }

internal fun autoDeleteLabel(seconds: Int): String = when (seconds) {
    0 -> tr(R.string.mai_maiuscolo)
    DAY -> tr(R.string.dopo_1_giorno)
    7 * DAY -> tr(R.string.dopo_1_settimana)
    30 * DAY, 31 * DAY -> tr(R.string.dopo_1_mese)
    else -> tr(R.string.dopo_giorni, seconds / DAY)
}

internal fun slowModeLabel(seconds: Int): String = when {
    seconds == 0 -> tr(R.string.spenta)
    seconds < 60 -> tr(R.string.secondi, seconds)
    seconds == 60 -> tr(R.string.un_minuto)
    seconds < HOUR -> tr(R.string.n_minuti, seconds / 60)
    else -> tr(R.string.un_ora)
}

internal fun reactionsLabel(reactions: ChatReactions): String = when (reactions.mode) {
    ReactionsMode.All -> tr(R.string.tutte)
    ReactionsMode.Some -> tr(R.string.solo_n, reactions.emoji.size + reactions.custom)
    ReactionsMode.None -> tr(R.string.nessuna)
}

@Composable
internal fun AutoDeletePage(info: ManagedInfo, busy: Boolean, error: String?, onSave: (Int) -> Unit, onBack: () -> Unit) {
    val choices = withCurrent(listOf(0, DAY, 7 * DAY, 31 * DAY).map { autoDeleteLabel(it) to it }, info.autoDelete, ::autoDeleteLabel)
    RadioPage(tr(R.string.eliminazione_automatica), tr(R.string.eliminazione_automatica_nota), choices, info.autoDelete, busy, error, onSave, onBack)
}

@Composable
internal fun SlowModePage(info: ManagedInfo, busy: Boolean, error: String?, onSave: (Int) -> Unit, onBack: () -> Unit) {
    val choices = withCurrent(listOf(0, 10, 30, 60, 300, 900, HOUR).map { slowModeLabel(it) to it }, info.slowMode, ::slowModeLabel)
    RadioPage(tr(R.string.modalita_lenta), tr(R.string.modalita_lenta_nota), choices, info.slowMode, busy, error, onSave, onBack)
}

// Se Telegram non ha ancora mandato il suo elenco si parte da queste.
private val CommonReactions = listOf("👍", "❤", "🔥", "👏", "😁", "🤔", "👀", "🎉", "🙏", "😢", "🤯", "👎")

@Composable
internal fun ReactionsPage(info: ManagedInfo, all: List<String>, busy: Boolean, error: String?, onSave: (ChatReactions) -> Unit, onBack: () -> Unit) {
    val old = info.reactions
    var mode by rememberSaveable { mutableStateOf(old.mode) }
    var chosen by rememberSaveable { mutableStateOf(old.emoji) }
    // Le scelte di prima restano toccabili anche se Telegram non le propone più.
    val shown = remember(all, old) { (all.ifEmpty { CommonReactions } + old.emoji).distinct() }
    val count = chosen.size + old.custom
    val new = ChatReactions(mode, if (mode == ReactionsMode.Some) chosen else emptyList(), if (mode == ReactionsMode.Some) old.custom else 0)
    val changed = new.mode != old.mode || new.emoji.toSet() != old.emoji.toSet()
    ManagedPage(
        tr(R.string.reazioni), onBack, tr(if (busy) R.string.salvataggio else R.string.salva), { onSave(new) },
        enabled = changed && (mode != ReactionsMode.Some || count > 0) && !busy && !LocalOffline.current, error = error,
    ) {
        val modes = listOf(ReactionsMode.All to R.string.tutte, ReactionsMode.Some to R.string.solo_alcune, ReactionsMode.None to R.string.nessuna)
        itemsIndexed(modes, key = { _, choice -> choice.first.name }) { index, (value, label) ->
            ManagedRow(tr(label), null, index, modes.lastIndex, role = Role.RadioButton, onClick = { mode = value }) { CheckCircle(mode == value) }
        }
        if (mode == ReactionsMode.Some) item(key = "emoji") {
            ManagedLabel(if (count > 0) tr(R.string.scelte_n, count) else tr(R.string.scegline_una))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(NtnTheme.colors.surface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                shown.chunked(6).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { emoji ->
                            val on = emoji in chosen
                            Box(
                                Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(CircleShape)
                                    .background(if (on) NtnTheme.colors.raised else Color.Transparent)
                                    .clickable(role = Role.Checkbox) { chosen = if (on) chosen - emoji else chosen + emoji }
                                    .semantics { selected = on }
                                    .alpha(if (on) 1f else 0.38f),
                                contentAlignment = Alignment.Center,
                            ) { NtnText(emojiInColor(emoji), NtnTheme.type.body.copy(fontSize = 24.sp, lineHeight = 30.sp)) }
                        }
                        repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            if (old.custom > 0) ManagedNote(tr(R.string.emoji_personalizzate_nota, old.custom))
        }
    }
}

@Composable
internal fun CommentsPage(telegram: TelegramEngine, info: ManagedInfo, task: ManagedTask, onSave: (CommentsGroup?) -> Unit, onBack: () -> Unit) {
    var groups by remember { mutableStateOf<List<CommentsGroup>?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    val offline = LocalOffline.current
    LaunchedEffect(offline) {
        if (groups == null) failed = attemptManaged { groups = telegram.commentsGroups(info.linkedChat) }
    }
    CommentsForm(info, groups, task.busy, task.error ?: failed, onSave, onBack)
}

@Composable
internal fun CommentsForm(info: ManagedInfo, groups: List<CommentsGroup>?, busy: Boolean, error: String?, onSave: (CommentsGroup?) -> Unit, onBack: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(info.linkedChat) }
    ManagedPage(
        tr(R.string.gruppo_dei_commenti), onBack, tr(if (busy) R.string.salvataggio else R.string.salva),
        { onSave(groups?.firstOrNull { it.chatId == chosen }) },
        enabled = groups != null && chosen != info.linkedChat && !busy && !LocalOffline.current, error = error,
    ) {
        if (groups == null) {
            if (error == null) item(key = "attesa") { ManagedNote(tr(R.string.caricamento)) }
            return@ManagedPage
        }
        item(key = "nessuno") {
            ManagedRow(tr(R.string.nessuno), tr(R.string.senza_commenti), 0, groups.size, role = Role.RadioButton, onClick = { chosen = 0 }) { CheckCircle(chosen == 0L) }
        }
        itemsIndexed(groups, key = { _, group -> group.chatId }) { index, group ->
            ManagedRow(
                group.title, tr(R.string.membri_n, group.people) + " · " + tr(if (group.public) R.string.gruppo_pubblico else R.string.gruppo_privato),
                index + 1, groups.size, group.photo, avatar = true, role = Role.RadioButton, onClick = { chosen = group.chatId },
            ) { CheckCircle(chosen == group.chatId) }
        }
        item(key = "nota") { ManagedNote(tr(if (groups.isEmpty()) R.string.commenti_senza_gruppi else R.string.commenti_nota)) }
    }
}

// Avviso prima di una modifica che cambia per sempre il tipo di gruppo.
@Composable
internal fun UpgradeDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    NtnDialog(
        title = tr(R.string.diventa_supergruppo),
        text = tr(R.string.diventa_supergruppo_nota),
        buttons = listOf(DialogButton(tr(R.string.continua), onClick = onConfirm), DialogButton(tr(R.string.annulla)) {}),
        onDismiss = onDismiss,
    )
}

internal fun InviteLink.shownTitle(): String = name.ifBlank { tr(R.string.link_senza_nome) }

internal fun InviteLink.expired(now: Int): Boolean = expires in 1..now

// "Entrati: 3 su 10 · scade il 12/1, 14:20 · con approvazione"
internal fun InviteLink.details(now: Int): String = listOfNotNull(
    if (limit > 0) tr(R.string.entrati_n_su, joined, limit) else tr(R.string.entrati_n, joined),
    tr(R.string.esaurito).takeIf { limit in 1..joined },
    if (expired(now)) tr(R.string.scaduto) else if (expires > 0) tr(R.string.scade_il, formatDateTime(expires)) else null,
    tr(R.string.con_approvazione).takeIf { approval },
    tr(R.string.in_attesa_n, waiting).takeIf { waiting > 0 },
    tr(R.string.in_abbonamento).takeIf { paid },
).joinToString(" · ")

internal fun nowSeconds(): Int = (System.currentTimeMillis() / 1000).toInt()

@Composable
internal fun LinkCard(link: String) {
    val context = LocalContext.current
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(NtnTheme.colors.surface)
            .padding(horizontal = 20.dp, vertical = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        NtnText(link.removePrefix("https://"), NtnTheme.type.body.copy(fontSize = 19.sp, lineHeight = 26.sp, textAlign = TextAlign.Center))
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NtnButton(tr(R.string.copia), { copyToClipboard(context, link) }, Modifier.weight(1f))
        NtnButton(tr(R.string.condividi), { shareText(context, link) }, Modifier.weight(1f), primary = false)
    }
}

// Annullare un link non si può disfare: chiede un secondo tocco.
@Composable
internal fun RevokeRow(link: String, note: String, index: Int, last: Int, enabled: Boolean, onRevoke: () -> Unit) {
    var ask by remember(link) { mutableStateOf(false) }
    ManagedRow(
        tr(R.string.annulla_questo_link), if (ask) tr(R.string.annulla_link_conferma) else note, index, last,
        color = NtnTheme.colors.danger,
        onClick = { if (enabled) if (ask) onRevoke() else ask = true },
    )
}

@Composable
internal fun OneLinkPage(link: InviteLink?, loaded: Boolean, busy: Boolean, error: String?, onEdit: () -> Unit, onRevoke: () -> Unit, onBack: () -> Unit) {
    val offline = LocalOffline.current
    ManagedPage(link?.shownTitle() ?: tr(R.string.link_d_invito), onBack, error = error) {
        if (link == null) {
            if (error == null) item(key = "attesa") { ManagedNote(tr(if (loaded) R.string.link_non_piu_valido else R.string.caricamento)) }
            return@ManagedPage
        }
        item(key = "link") {
            LinkCard(link.link)
            ManagedNote(link.details(nowSeconds()))
            Spacer(Modifier.height(24.dp))
            val last = if (link.paid) 0 else 1
            if (!link.paid) ManagedRow(tr(R.string.modifica), tr(R.string.modifica_link_nota), 0, last, onClick = onEdit) { ChevronIcon() }
            RevokeRow(link.link, tr(R.string.smette_di_funzionare), last, last, !busy && !offline, onRevoke)
        }
    }
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

private val LinkExpiry: List<Pair<Int, Int>> = listOf(0 to R.string.mai_maiuscolo, HOUR to R.string.un_ora, DAY to R.string.n1_giorno, 7 * DAY to R.string.n1_settimana)

// old null = link nuovo.
@Composable
internal fun LinkFormPage(old: InviteLink?, busy: Boolean, error: String?, onSave: (name: String, expires: Int, limit: Int, approval: Boolean) -> Unit, onBack: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var approval by rememberSaveable { mutableStateOf(old?.approval ?: false) }
    // -1: resta la scadenza che ha già.
    var after by rememberSaveable { mutableStateOf(if (old == null || old.expires == 0) 0 else -1) }
    var limit by rememberSaveable { mutableStateOf(old?.limit ?: 0) }
    val stale = after == -1 && old != null && old.expired(nowSeconds())
    ManagedPage(
        tr(if (old == null) R.string.nuovo_link else R.string.modifica_il_link), onBack,
        tr(if (busy) R.string.salvataggio else if (old == null) R.string.crea_il_link else R.string.salva),
        {
            val expires = when (after) {
                -1 -> old?.expires ?: 0
                0 -> 0
                else -> nowSeconds() + after
            }
            onSave(name.trim(), expires, limit, approval)
        },
        enabled = !busy && !stale && !LocalOffline.current, error = error,
    ) {
        item(key = "nome") {
            NtnBoxField(name, { name = it.take(LINK_NAME_MAX) }, tr(R.string.nome_facoltativo))
            ManagedNote(tr(R.string.nome_link_nota))
            Spacer(Modifier.height(24.dp))
            ManagedRow(tr(R.string.approva_chi_entra), tr(R.string.approva_link_nota), 0, 0, role = Role.Switch, onClick = { approval = !approval }) { NtnSwitch(approval) }
        }
        item(key = "scadenza") {
            ManagedLabel(tr(R.string.scade_dopo))
            ChipRow { LinkExpiry.forEach { (seconds, label) -> Chip(tr(label), 0, after == seconds) { after = seconds } } }
            if (after == -1 && old != null) ManagedNote(if (stale) tr(R.string.scaduto_scegli) else tr(R.string.ora_scade_il, formatDateTime(old.expires)))
        }
        if (!approval) item(key = "persone") {
            ManagedLabel(tr(R.string.quante_persone))
            val limits = (listOf(0, 1, 10, 50, 100) + (old?.limit ?: 0)).distinct().sorted()
            ChipRow { limits.forEach { n -> Chip(if (n == 0) tr(R.string.senza_limite) else "$n", 0, limit == n) { limit = n } } }
        }
    }
}

private val EventFilter.label: Int
    get() = when (this) {
        EventFilter.All -> R.string.tutte
        EventFilter.Messages -> R.string.messaggi_titolo
        EventFilter.People -> R.string.persone
        EventFilter.Settings -> R.string.impostazioni
    }

@Composable
internal fun EventsPage(telegram: TelegramEngine, chatId: Long, onBack: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf(EventFilter.All) }
    var events by remember(filter) { mutableStateOf<List<ManagedEvent>?>(null) }
    // Arrivati in fondo si chiedono quelle prima, finché ce ne sono.
    var wanted by remember(filter) { mutableStateOf(0) }
    var finished by remember(filter) { mutableStateOf(false) }
    var failed by remember(filter) { mutableStateOf<String?>(null) }
    val offline = LocalOffline.current
    LaunchedEffect(filter, wanted, offline) {
        val have = events.orEmpty()
        if (finished || have.size > wanted) return@LaunchedEffect
        failed = attemptManaged {
            val more = telegram.managedEvents(chatId, filter, have.lastOrNull()?.id ?: 0)
            finished = more.isEmpty()
            events = (have + more).distinctBy { it.id }
        }
    }
    EventsList(filter, { filter = it }, events, failed, onEnd = { wanted = events.orEmpty().size }, onBack)
}

@Composable
internal fun EventsList(filter: EventFilter, onFilter: (EventFilter) -> Unit, events: List<ManagedEvent>?, error: String?, onEnd: () -> Unit, onBack: () -> Unit) {
    val state = rememberLazyListState()
    val atEnd by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 5 } }
    LaunchedEffect(atEnd, events) { if (atEnd && !events.isNullOrEmpty()) onEnd() }
    ManagedPage(tr(R.string.azioni_recenti), onBack, error = error, state = state) {
        item(key = "filtri") { ChipRow { EventFilter.entries.forEach { f -> Chip(tr(f.label), 0, f == filter) { onFilter(f) } } } }
        if (events == null) {
            if (error == null) item(key = "attesa") { ManagedNote(tr(R.string.caricamento)) }
            return@ManagedPage
        }
        events.groupBy { formatDayTitle(it.date) }.forEach { (day, list) ->
            item(key = day) { ManagedLabel(day) }
            itemsIndexed(list, key = { _, event -> event.id }) { index, event ->
                ManagedRow(
                    event.who.ifBlank { tr(R.string.senza_nome) }, formatHour(event.date) + " · " + event.text(),
                    index, list.lastIndex, event.photo, avatar = true, subtitleLines = 3,
                )
            }
        }
        item(key = "nota") { ManagedNote(tr(if (events.isEmpty()) R.string.nessuna_azione else R.string.azioni_nota)) }
    }
}

// "Ha eliminato un messaggio di Fabio Longo: “Vendo bici usata”"
internal fun ManagedEvent.text(): String {
    val person = whom ?: tr(R.string.una_persona)
    val what = when (kind) {
        EventKind.MessageEdited -> tr(R.string.az_messaggio_modificato)
        EventKind.MessageDeleted -> if (whom == null) tr(R.string.az_messaggio_eliminato) else tr(R.string.az_messaggio_eliminato_di, person)
        EventKind.MessagePinned -> tr(R.string.az_messaggio_fissato)
        EventKind.MessageUnpinned -> tr(R.string.az_messaggio_tolto)
        EventKind.PollStopped -> tr(R.string.az_sondaggio_chiuso)
        EventKind.Joined -> tr(R.string.az_entrata)
        EventKind.JoinedByLink -> tr(R.string.az_entrata_link)
        EventKind.JoinedByRequest -> tr(R.string.az_entrata_richiesta, person)
        EventKind.Invited -> tr(R.string.az_aggiunto, person)
        EventKind.Left -> tr(R.string.az_uscita)
        EventKind.Promoted -> tr(R.string.az_nominato, person)
        EventKind.RightsChanged -> tr(R.string.az_poteri, person)
        EventKind.Demoted -> tr(R.string.az_tolto_admin, person)
        EventKind.Removed -> tr(R.string.az_rimosso, person)
        EventKind.Unblocked -> tr(R.string.az_sbloccato, person)
        EventKind.Restricted -> tr(R.string.az_limitato, person)
        EventKind.Title -> tr(R.string.az_nome) + whom?.let { ": “$it”" }.orEmpty()
        EventKind.Description -> tr(R.string.az_descrizione)
        EventKind.Photo -> tr(R.string.az_foto)
        EventKind.Address -> tr(R.string.az_indirizzo)
        EventKind.Reactions -> tr(R.string.az_reazioni)
        EventKind.Permissions -> tr(R.string.az_permessi)
        EventKind.SlowMode -> tr(R.string.az_lenta)
        EventKind.AutoDelete -> tr(R.string.az_eliminazione)
        EventKind.Protection -> tr(R.string.az_protezione)
        EventKind.OldMessages -> tr(R.string.az_messaggi_prima)
        EventKind.Signatures -> tr(R.string.az_firma)
        EventKind.Comments -> tr(R.string.az_commenti)
        EventKind.Topics -> tr(R.string.az_argomenti)
        EventKind.Links -> tr(R.string.az_link)
        EventKind.VideoChat -> tr(R.string.az_videochat)
        EventKind.Other -> tr(R.string.az_altro)
    }
    val quote = content?.let { (kind, text) -> describe(kind, text) }?.trim().orEmpty()
    return if (quote.isEmpty()) what else "$what: “$quote”"
}
