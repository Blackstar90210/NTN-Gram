package it.ntngram.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.Badge
import it.ntngram.app.designsystem.ChevronIcon
import it.ntngram.app.designsystem.MenuItem
import it.ntngram.app.designsystem.NtnMenu
import it.ntngram.app.designsystem.NtnPanel
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.PanelButton
import it.ntngram.app.designsystem.PlusIcon
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.tdlib.Managed
import it.ntngram.app.tdlib.ManagedKind
import it.ntngram.app.tdlib.TelegramEngine

// "Gestiti": i canali, i gruppi e i bot di cui si è proprietari o amministratori.
@Composable
fun ManagedSection(
    telegram: TelegramEngine,
    insets: PaddingValues,
    onOpen: (Managed) -> Unit,
    onNew: (ManagedKind) -> Unit,
    onOpenBotFather: () -> Unit,
) {
    val chats by telegram.managedChats.collectAsState()
    val bots by telegram.ownedBots.collectAsState()
    // Tornando qui da BotFather il bot appena creato c'è già. Quando torna la rete si riprova.
    val offline = LocalOffline.current
    LaunchedEffect(offline) { if (!offline) telegram.refreshManaged() }
    val pins = (LocalContext.current.applicationContext as NtnGramApp).managedPins
    val pinned by pins.ids.collectAsState()

    ManagedList(chats + bots.orEmpty(), insets, onOpen, onNew, onOpenBotFather, pinned, pins::pin, pins::unpin, pins::reorder)
}

@Composable
internal fun ManagedList(
    all: List<Managed>,
    insets: PaddingValues,
    onOpen: (Managed) -> Unit,
    onNew: (ManagedKind) -> Unit,
    onOpenBotFather: () -> Unit,
    pins: List<Long> = emptyList(),
    onPin: (Long) -> Unit = {},
    onUnpin: (Long) -> Unit = {},
    onReorder: (List<Long>) -> Unit = {},
) {
    var menu by remember { mutableStateOf(false) }
    var newBot by remember { mutableStateOf(false) }
    // La voce con il menu aperto, e il riordino delle fissate (come in "Chat").
    var menuFor by remember { mutableStateOf<Long?>(null) }
    var reordering by remember { mutableStateOf(false) }
    // Le sezioni aperte con la freccia, come "Tutte le chat".
    var open by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val (pinned, others) = splitPinned(all, pins)
    val reorder = remember(reordering) { PinnedReorder(listState, pinned.map { it.id }) }
    BackHandler(enabled = reordering) { reordering = false }

    // Una riga di "Gestiti": il tocco la apre, tenendo premuto si fissa o si toglie.
    @Composable
    fun Entry(item: Managed, index: Int, lastIndex: Int, isPinned: Boolean, modifier: Modifier) {
        Box(modifier) {
            ManagedRow(
                item.title.ifBlank { tr(R.string.senza_nome) }, item.subtitle(), index, lastIndex, item.photo, avatar = true,
                onClick = { onOpen(item) },
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuFor = item.id
                },
            ) { ManagedTrailing(item) }
            if (menuFor == item.id) {
                NtnMenu(
                    buildList {
                        add(MenuItem(tr(if (isPinned) R.string.togli_dalle_fissate else R.string.fissa)) { if (isPinned) onUnpin(item.id) else onPin(item.id) })
                        if (isPinned) add(MenuItem(tr(R.string.riordina_le_fissate)) { reordering = true })
                    },
                    onDismiss = { menuFor = null },
                    alignEnd = true,
                )
            }
        }
    }

    SectionColumn(insets, loading = false, listState) {
        item(key = "titolo") {
            Row {
                Box(Modifier.weight(1f)) { BigHeadline(managedHeadline(all, NtnTheme.colors.textSecondary)) }
                Box(Modifier.padding(end = 4.dp)) {
                    RoundButton(tr(R.string.nuovo_gruppo_canale_bot), { menu = true }, background = NtnTheme.colors.raised) { PlusIcon() }
                    if (menu) {
                        NtnMenu(
                            listOf(
                                MenuItem(tr(R.string.nuovo_gruppo)) { onNew(ManagedKind.Group) },
                                MenuItem(tr(R.string.nuovo_canale)) { onNew(ManagedKind.Channel) },
                                MenuItem(tr(R.string.nuovo_bot)) { newBot = true },
                            ),
                            onDismiss = { menu = false },
                            alignEnd = true,
                        )
                    }
                }
            }
        }
        if (all.isEmpty()) item(key = "vuoto") { ManagedNote(tr(R.string.nessuno_da_gestire_nota)) }
        if (reordering) {
            // Si vedono solo le fissate, ognuna con la maniglia. Le chiavi sono numeri: servono al trascinamento.
            val byId = pinned.associateBy { it.id }
            val shown = reorder.order.mapNotNull(byId::get)
            item(key = "riordino") { ReorderHeader(reorder) { reordering = false } }
            itemsIndexed(shown, key = { _, item -> item.id }) { index, item ->
                ManagedRow(
                    item.title.ifBlank { tr(R.string.senza_nome) }, item.subtitle(), index, shown.lastIndex, item.photo, avatar = true,
                    modifier = reorderMotion(reorder, item.id, groupShape(index, shown.lastIndex)),
                ) { ReorderHandle(reorder, item.id) { onReorder(reorder.order) } }
            }
            return@SectionColumn
        }
        if (pinned.isNotEmpty()) {
            item(key = "etichetta-fissate") { ManagedLabel(tr(R.string.fissate)) }
            itemsIndexed(pinned, key = { _, item -> "fissata-${item.id}" }) { index, item -> Entry(item, index, pinned.lastIndex, isPinned = true, Modifier.animateItem()) }
        }
        ManagedKind.entries.forEach { kind ->
            val list = others.filter { it.kind == kind }
            if (list.isEmpty()) return@forEach
            val expanded = kind.name in open
            val shown = if (expanded) list else list.take(CollapsedChats)
            item(key = "etichetta-$kind") {
                CollapsibleLabel(kind.sectionName(), list.size, expanded) { open = if (expanded) open - kind.name else open + kind.name }
            }
            itemsIndexed(shown, key = { _, item -> "$kind-${item.id}" }) { index, item -> Entry(item, index, shown.lastIndex, isPinned = false, Modifier.animateItem()) }
        }
    }
    if (newBot) {
        NtnPanel(
            title = tr(R.string.nuovo_bot),
            text = tr(R.string.nuovo_bot_testo),
            buttons = listOf(
                PanelButton(tr(R.string.annulla)) {},
                PanelButton(tr(R.string.apri_botfather), primary = true, onClick = onOpenBotFather),
            ),
            onDismiss = { newBot = false },
        )
    }
}

// In fondo alla riga: quante richieste di ingresso ci sono, oppure la freccia.
@Composable
private fun ManagedTrailing(item: Managed) {
    if (item.requests > 0) {
        val label = if (item.requests == 1) tr(R.string.n1_richiesta) else tr(R.string.n_richieste, item.requests)
        Box(Modifier.semantics(mergeDescendants = true) { contentDescription = label }) { Badge(item.requests.toString()) }
    } else {
        ChevronIcon()
    }
}

private fun ManagedKind.sectionName(): String = when (this) {
    ManagedKind.Channel -> tr(R.string.canali)
    ManagedKind.Group -> tr(R.string.gruppi_2)
    ManagedKind.Bot -> tr(R.string.sezione_bot)
}

// "1284 iscritti · Proprietario"; per i bot solo gli utenti attivi.
internal fun Managed.subtitle(): String {
    val role = (if (owner) tr(R.string.proprietario) else tr(R.string.amministratore)).replaceFirstChar { it.uppercase() }
    return when (kind) {
        ManagedKind.Bot -> peopleText()
        // Finché Telegram non dice quanti sono, solo il ruolo.
        else -> listOfNotNull(peopleText().takeIf { people > 0 }, role).joinToString(" · ")
    }
}

internal fun Managed.peopleText(): String = "$people " + when (kind) {
    ManagedKind.Channel -> if (people == 1) tr(R.string.iscritto) else tr(R.string.iscritti)
    ManagedKind.Group -> if (people == 1) tr(R.string.membro) else tr(R.string.membri_2)
    ManagedKind.Bot -> if (people == 1) tr(R.string.utente_attivo) else tr(R.string.utenti_attivi)
}

// "Gestisci 2 canali, 1 gruppo e 3 bot.": i numeri nel colore del testo, il resto in grigio.
private fun managedHeadline(all: List<Managed>, grey: androidx.compose.ui.graphics.Color): AnnotatedString {
    val parts = ManagedKind.entries.mapNotNull { kind ->
        val count = all.count { it.kind == kind }
        when {
            count == 0 -> null
            kind == ManagedKind.Channel -> if (count == 1) tr(R.string.n1_canale) else tr(R.string.n_canali, count)
            kind == ManagedKind.Group -> if (count == 1) tr(R.string.n1_gruppo) else tr(R.string.n_gruppi, count)
            else -> if (count == 1) tr(R.string.n1_bot) else tr(R.string.n_bot, count)
        }
    }
    if (parts.isEmpty()) return AnnotatedString(tr(R.string.nessuno_da_gestire))
    return emphasized(tr(R.string.gestisci, joinNames(parts.map { MARK + it + MARK }, tr(R.string.e_tra))), grey)
}

private const val MARK = "\u0001"

// Quello che sta tra due segni resta nel colore del testo, il resto prende grey.
internal fun emphasized(text: String, grey: androidx.compose.ui.graphics.Color): AnnotatedString = buildAnnotatedString {
    text.split(MARK).forEachIndexed { index, part ->
        if (index % 2 == 1) append(part) else withStyle(SpanStyle(color = grey)) { append(part) }
    }
}
