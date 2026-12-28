package it.ntngram.app

import it.ntngram.app.tdlib.SecretState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.IntOffset
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.ChevronIcon
import it.ntngram.app.designsystem.DialogButton
import it.ntngram.app.designsystem.GripIcon
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.designsystem.MenuItem
import it.ntngram.app.designsystem.NothingRed
import it.ntngram.app.designsystem.NtnDialog
import it.ntngram.app.designsystem.NtnMenu
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.tdlib.ChatAction
import it.ntngram.app.tdlib.ChatKind
import it.ntngram.app.tdlib.ChatSummary
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Cosa c'è da confermare prima di agire: eliminare o svuotare una chat.
internal data class Confirm(val chat: ChatSummary, val clear: Boolean)

// Menu aperto e conferma in corso, condivisi da lista chat e Archiviate.
@Stable
class ChatListActions(
    private val send: (Long, ChatAction, Long?) -> Unit,
    private val lastMessageId: (Long) -> Long? = { null },
    val reorderPinned: (List<Long>, Boolean) -> Unit = { _, _ -> },
    val mute: (Long, Int) -> Unit = { _, _ -> },
) {
    // L'ultimo swipe, finché si può annullare: a Telegram arriva solo dopo (vedi Undo.kt).
    var waiting by mutableStateOf<WaitingAction?>(null)
        private set

    // Appena partita: la lista la mostra già fatta finché Telegram non risponde, senza sfarfallii.
    var settling by mutableStateOf<WaitingAction?>(null)
        private set

    fun perform(chatId: Long, action: ChatAction) {
        commit()
        settled()
        send(chatId, action, null)
    }

    // Un messaggio che arriva durante l'attesa resta da leggere: si segna solo fino all'ultimo di adesso.
    fun performLater(chat: ChatSummary, action: ChatAction) {
        commit()
        waiting = WaitingAction(chat.id, action, lastMessageId(chat.id), chat.unreadCount)
    }

    fun commit() {
        val last = waiting ?: return
        settling = last
        waiting = null
        send(last.chatId, last.action, last.readUpTo)
    }

    fun settled() {
        settling = null
    }

    fun undo() {
        waiting = null
    }

    var menuFor by mutableStateOf<Long?>(null)
    // Con "Riordina le fissate" la lista mostra solo le fissate, con la maniglia per trascinarle.
    var reordering by mutableStateOf(false)
    // true se si riordinano le fissate dell'Archivio invece di quelle della lista principale.
    var reorderArchive by mutableStateOf(false)
    internal var confirm by mutableStateOf<Confirm?>(null)
    // La chat da silenziare o riattivare, con la finestra aperta.
    var muteAsk by mutableStateOf<ChatSummary?>(null)
}

@Composable
fun rememberChatListActions(send: (Long, ChatAction, Long?) -> Unit, lastMessageId: (Long) -> Long?, reorderPinned: (List<Long>, Boolean) -> Unit, mute: (Long, Int) -> Unit) =
    remember { ChatListActions(send, lastMessageId, reorderPinned, mute) }

private val ChatSummary.isUnread get() = unreadCount > 0 || markedUnread

// Quante chat mostra "Tutte le chat" finché non si apre con la freccia.
const val CollapsedChats = 8

// expanded null: sezione sempre intera, senza freccia. Altrimenti mostra le prime
// CollapsedChats chat e la freccia apre o chiude le altre, girando verso il basso.
fun LazyListScope.chatSection(
    title: String,
    chats: List<ChatSummary>,
    actions: ChatListActions,
    onOpenChat: (Long) -> Unit,
    expanded: Boolean? = null,
    onToggle: () -> Unit = {},
) {
    if (chats.isEmpty()) return
    val canCollapse = expanded != null && chats.size > CollapsedChats
    val shown = if (canCollapse && expanded == false) chats.take(CollapsedChats) else chats
    item(key = "label-$title") { CollapsibleLabel(title, chats.size, expanded, onToggle) }
    itemsIndexed(shown, key = { _, chat -> chat.id }) { index, chat ->
        SwipeableChatRow(
            chat,
            Modifier
                .animateItem()
                .padding(top = if (index == 0) 0.dp else 2.dp),
            groupShape(index, shown.lastIndex),
            actions,
            onClick = { onOpenChat(chat.id) },
        )
    }
}

// Il titolo di una sezione, con la freccia se ha più di CollapsedChats voci: chiusa dice anche quante sono.
// Usato in "Chat" e in "Gestiti". expanded null: sezione sempre intera.
@Composable
internal fun CollapsibleLabel(title: String, count: Int, expanded: Boolean?, onToggle: () -> Unit) {
    val canCollapse = expanded != null && count > CollapsedChats
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (canCollapse) Modifier.clickable(role = Role.Button, onClick = onToggle) else Modifier),
        verticalAlignment = Alignment.Bottom,
    ) {
        SectionLabel(if (canCollapse && expanded == false) "$title · $count" else title, Modifier.weight(1f))
        if (canCollapse) {
            val angle by animateFloatAsState(if (expanded == true) 90f else 0f, tween(200), label = "freccia")
            ChevronIcon(NtnTheme.colors.text, Modifier.padding(end = 12.dp, bottom = 6.dp).rotate(angle))
        }
    }
}

// Il riordino in corso: l'ordine mostrato, la riga trascinata e di quanto si è spostata.
@Stable
class PinnedReorder(private val list: LazyListState, initial: List<Long>) {
    var order by mutableStateOf(initial)
        private set
    var draggingId by mutableStateOf<Long?>(null)
    var dragOffset by mutableFloatStateOf(0f)
    // true finché il dito è sulla maniglia (dopo il rilascio la riga si assesta e basta).
    var held by mutableStateOf(false)

    // Vicino al bordo la lista scorre da sola, più veloce quanto più il dito è vicino al margine.
    suspend fun autoScroll() {
        while (true) {
            delay(16)
            val id = draggingId
            if (id == null || !held) continue
            val info = list.layoutInfo
            val me = info.visibleItemsInfo.firstOrNull { it.key == id } ?: continue
            val height = info.viewportSize.height.toFloat()
            val zone = height * 0.14f
            val top = me.offset + dragOffset
            val bottom = top + me.size
            val delta = when {
                top < zone -> -((zone - top) / zone).coerceIn(0f, 1f) * 28f
                bottom > height - zone -> ((bottom - (height - zone)) / zone).coerceIn(0f, 1f) * 28f
                else -> 0f
            }
            if (delta != 0f) {
                val moved = list.scrollBy(delta)
                dragOffset += moved
                dragBy(0f)
            }
        }
    }

    // Sposta la riga col dito; quando il suo centro entra in un'altra riga, le scambia.
    // La riga trascinata resta sotto il dito: lo spostamento si riduce quanto la sua posizione cambia.
    fun dragBy(delta: Float) {
        val id = draggingId ?: return
        dragOffset += delta
        val rows = list.layoutInfo.visibleItemsInfo.filter { it.key is Long }
        val keys = rows.map { it.key as Long }
        // Se la lista non ha ancora messo le righe nel nuovo ordine, si aspetta.
        if (keys != order.filter { it in keys }) return
        val me = rows.firstOrNull { it.key == id } ?: return
        val center = me.offset + dragOffset + me.size / 2f
        val other = rows.firstOrNull { it.key != id && center >= it.offset && center < it.offset + it.size } ?: return
        val from = order.indexOf(id)
        val to = order.indexOf(other.key as Long)
        val newOffset = if (to < from) other.offset else other.offset + other.size - me.size
        dragOffset += me.offset - newOffset
        order = order.toMutableList().apply { add(to, removeAt(from)) }
    }
}

// Le fissate da riordinare: ogni riga ha a destra una maniglia da trascinare su e giù.
// Al rilascio il nuovo ordine va a Telegram, così resta anche sugli altri dispositivi.
fun LazyListScope.pinnedReorderSection(pinned: List<ChatSummary>, reorder: PinnedReorder, actions: ChatListActions) {
    val byId = pinned.associateBy { it.id }
    val shown = reorder.order.mapNotNull(byId::get)
    item(key = "label-Fissate") { ReorderHeader(reorder) { actions.reordering = false } }
    itemsIndexed(shown, key = { _, chat -> chat.id }) { index, chat ->
        val shape = groupShape(index, shown.lastIndex)
        ChatRow(
            chat,
            reorderMotion(reorder, chat.id, shape).padding(top = if (index == 0) 0.dp else 2.dp),
            shape,
            onClick = {},
            trailing = { ReorderHandle(reorder, chat.id) { actions.reorderPinned(reorder.order, actions.reorderArchive) } },
        )
    }
}

// L'etichetta "Fissate" con "Fine", usata in "Chat", in Archiviate e in "Gestiti".
@Composable
internal fun ReorderHeader(reorder: PinnedReorder, onDone: () -> Unit) {
    LaunchedEffect(reorder) { reorder.autoScroll() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        SectionLabel(tr(R.string.fissate), Modifier.weight(1f))
        Box(
            Modifier
                .padding(end = 4.dp, bottom = 2.dp)
                .clip(CircleShape)
                .background(NtnTheme.colors.chipSelected)
                .clickable(role = Role.Button, onClick = onDone)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            NtnText(tr(R.string.fine), NtnTheme.type.body, color = NtnTheme.colors.onChipSelected)
        }
    }
}

// Chi trascina non deve animarsi da solo: la sua posizione la decide il dito.
// La riga trascinata si solleva (scala 1,03 e ombra) e segue il dito; le altre scorrono
// nel nuovo posto in 240 ms con una curva morbida.
internal fun LazyItemScope.reorderMotion(reorder: PinnedReorder, id: Long, rowShape: RoundedCornerShape): Modifier =
    if (reorder.draggingId == id) {
        Modifier
            .zIndex(1f)
            .graphicsLayer {
                translationY = reorder.dragOffset
                scaleX = 1.03f
                scaleY = 1.03f
                shadowElevation = 12.dp.toPx()
                shape = rowShape
                clip = false
            }
    } else {
        Modifier.animateItem(placementSpec = tween(240, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)))
    }

// La maniglia a destra della riga: onDrop riceve il nuovo ordine quando si alza il dito.
@Composable
internal fun ReorderHandle(reorder: PinnedReorder, id: Long, onDrop: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val drop by rememberUpdatedState(onDrop)
    Box(
        Modifier
            .padding(start = 8.dp)
            .size(44.dp)
            .pointerInput(id) {
                var active = false
                // Al rilascio la riga si assesta nel suo posto in 220 ms.
                fun release() {
                    if (!active) return
                    active = false
                    reorder.held = false
                    drop()
                    scope.launch {
                        animate(reorder.dragOffset, 0f, animationSpec = tween(220, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))) { value, _ ->
                            reorder.dragOffset = value
                        }
                        reorder.draggingId = null
                    }
                }
                detectVerticalDragGestures(
                    onDragStart = {
                        if (reorder.draggingId == null) {
                            active = true
                            reorder.held = true
                            reorder.dragOffset = 0f
                            reorder.draggingId = id
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    },
                    onDragEnd = { release() },
                    onDragCancel = { release() },
                ) { change, amount ->
                    change.consume()
                    if (active) reorder.dragBy(amount)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        GripIcon()
    }
}

internal enum class Swipe { ToggleRead, Archive, Delete }

// Quale azione vale per uno swipe: fraction è la parte di riga percorsa (positiva a destra), speed la
// velocità al rilascio in dp al secondo. Un colpetto veloce basta anche se corto, ma per eliminare
// serve sempre il 60%; un colpetto all'indietro ci ripensa.
internal fun swipeFor(fraction: Float, speed: Float = 0f): Swipe? {
    if (fraction < -DELETE_SWIPE) return Swipe.Delete
    val flick = abs(speed) >= FLICK_SPEED
    val back = flick && speed * fraction < 0
    val enough = abs(fraction) >= if (flick) FLICK_SWIPE else SHORT_SWIPE
    return when {
        back || !enough -> null
        fraction > 0 -> Swipe.ToggleRead
        else -> Swipe.Archive
    }
}

private const val SHORT_SWIPE = 0.15f
private const val FLICK_SWIPE = 0.04f
private const val DELETE_SWIPE = 0.6f
private const val FLICK_SPEED = 500f

// Riga della lista che si trascina di lato, come in Essential Space: a destra
// letta/non letta, a sinistra archivia e, più a fondo, elimina. Al rilascio
// torna al suo posto con una molla che rallenta molto alla fine, senza oltrepassare.
@Composable
private fun SwipeableChatRow(
    chat: ChatSummary,
    modifier: Modifier,
    shape: RoundedCornerShape,
    actions: ChatListActions,
    onClick: () -> Unit,
) {
    val colors = NtnTheme.colors
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var width by remember { mutableIntStateOf(1) }
    var dragX by remember { mutableFloatStateOf(0f) }
    // Il gesto dura più di una composizione: deve leggere la chat aggiornata.
    val current by rememberUpdatedState(chat)
    val swipe = swipeFor(dragX / width)
    val density = LocalDensity.current
    LaunchedEffect(swipe) {
        if (swipe != null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    Box(
        modifier
            .fillMaxWidth()
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .clip(shape),
    ) {
        if (abs(dragX) > 0.5f) {
            val (label, background, foreground) = when {
                dragX > 0 -> Triple(if (chat.isUnread) tr(R.string.letta) else tr(R.string.non_letta), colors.inverse, colors.onInverse)
                swipe == Swipe.Delete -> Triple(tr(R.string.elimina), NothingRed, Color.White)
                else -> Triple(if (chat.archived) tr(R.string.ripristina) else tr(R.string.archivia), colors.raised, colors.text)
            }
            Box(
                Modifier
                    .matchParentSize()
                    .background(background)
                    .padding(horizontal = 24.dp),
                contentAlignment = if (dragX > 0) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                NtnText(label, NtnTheme.type.body, color = foreground)
            }
        }
        ChatRow(
            chat,
            Modifier
                .offset { IntOffset(dragX.roundToInt(), 0) }
                .pointerInput(chat.id) {
                    // La riga si sposta col dito: la velocità si misura sulla strada fatta, non sulla posizione.
                    val speed = VelocityTracker()
                    var travelled = 0f
                    detectHorizontalDragGestures(
                        onDragStart = {
                            speed.resetTracking()
                            travelled = 0f
                        },
                        onDragEnd = {
                            val chosen = swipeFor(dragX / width, speed.calculateVelocity().x / density.density)
                            scope.launch {
                                animate(dragX, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = Spring.StiffnessLow)) { value, _ ->
                                    dragX = value
                                }
                            }
                            val target = current
                            when (chosen) {
                                Swipe.ToggleRead ->
                                    actions.performLater(target, if (target.isUnread) ChatAction.MarkRead else ChatAction.MarkUnread)
                                Swipe.Archive ->
                                    actions.performLater(target, if (target.archived) ChatAction.Unarchive else ChatAction.Archive)
                                Swipe.Delete -> actions.confirm = Confirm(target, clear = false)
                                null -> Unit
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                animate(dragX, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = Spring.StiffnessLow)) { value, _ ->
                                    dragX = value
                                }
                            }
                        },
                    ) { change, amount ->
                        change.consume()
                        travelled += amount
                        speed.addPosition(change.uptimeMillis, Offset(travelled, 0f))
                        dragX = (dragX + amount).coerceIn(-width.toFloat(), width.toFloat())
                    }
                },
            shape,
            onClick = onClick,
            onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                actions.menuFor = chat.id
            },
        )
        if (actions.menuFor == chat.id) {
            NtnMenu(menuItems(chat, actions), onDismiss = { actions.menuFor = null }, alignEnd = true)
        }
    }
}

private fun menuItems(chat: ChatSummary, actions: ChatListActions): List<MenuItem> = buildList {
    val perform = { action: ChatAction -> actions.perform(chat.id, action) }
    add(MenuItem(if (chat.pinned) tr(R.string.togli_dalle_fissate) else tr(R.string.fissa)) { perform(if (chat.pinned) ChatAction.Unpin else ChatAction.Pin) })
    if (chat.pinned) add(MenuItem(tr(R.string.riordina_le_fissate)) {
        actions.reorderArchive = chat.archived
        actions.reordering = true
    })
    add(MenuItem(if (chat.isUnread) tr(R.string.segna_come_letta) else tr(R.string.segna_come_da_leggere)) {
        perform(if (chat.isUnread) ChatAction.MarkRead else ChatAction.MarkUnread)
    })
    if (chat.kind != ChatKind.Saved) {
        add(MenuItem(muteLabel(chat.muted)) { actions.muteAsk = chat })
    }
    add(MenuItem(if (chat.archived) tr(R.string.ripristina) else tr(R.string.archivia)) { perform(if (chat.archived) ChatAction.Unarchive else ChatAction.Archive) })
    if (chat.kind != ChatKind.Channel && chat.secret == null) {
        add(MenuItem(tr(R.string.svuota_la_chat), destructive = true) { actions.confirm = Confirm(chat, clear = true) })
    }
    add(MenuItem(chat.deleteLabel(), destructive = true) { actions.confirm = Confirm(chat, clear = false) })
}

private fun ChatSummary.deleteLabel() = when {
    secret != null && secret != SecretState.Closed -> tr(R.string.segreta_chiudi)
    kind == ChatKind.Group -> tr(R.string.esci_dal_gruppo)
    kind == ChatKind.Channel -> tr(R.string.esci_dal_canale)
    else -> tr(R.string.elimina_la_chat)
}

// Le finestre per silenziare, svuotare o eliminare: vanno composte una volta per pagina.
@Composable
fun ChatActionDialogs(actions: ChatListActions) {
    actions.muteAsk?.let { chat ->
        MuteDialog(chat.title, chat.kind, chat.muted, onMute = { actions.mute(chat.id, it) }, onDismiss = { actions.muteAsk = null })
    }
    val confirm = actions.confirm ?: return
    val chat = confirm.chat
    val dismiss = { actions.confirm = null }
    if (confirm.clear) {
        NtnDialog(
            title = tr(R.string.svuotare_la_chat),
            text = tr(R.string.tutti_i_messaggi_di_verranno, chat.title),
            buttons = listOf(
                DialogButton(tr(R.string.svuota), destructive = true) { actions.perform(chat.id, ChatAction.ClearHistory) },
                DialogButton(tr(R.string.annulla)) {},
            ),
            onDismiss = dismiss,
        )
        return
    }
    if (chat.secret != null && chat.secret != SecretState.Closed) {
        SecretCloseDialog(onClose = { actions.perform(chat.id, ChatAction.Delete) }, onDismiss = dismiss)
        return
    }
    val buttons = buildList {
        if (chat.canDeleteForAll) {
            add(DialogButton(tr(R.string.elimina_anche_per, chat.title), destructive = true) { actions.perform(chat.id, ChatAction.DeleteForAll) })
            add(DialogButton(tr(R.string.elimina_solo_per_me), destructive = true) { actions.perform(chat.id, ChatAction.Delete) })
        } else {
            val label = if (chat.kind == ChatKind.Group || chat.kind == ChatKind.Channel) tr(R.string.esci) else tr(R.string.elimina)
            add(DialogButton(label, destructive = true) { actions.perform(chat.id, ChatAction.Delete) })
        }
        add(DialogButton(tr(R.string.annulla)) {})
    }
    NtnDialog(
        title = when (chat.kind) {
            ChatKind.Group -> tr(R.string.uscire_dal_gruppo)
            ChatKind.Channel -> tr(R.string.uscire_dal_canale)
            else -> tr(R.string.eliminare_la_chat)
        },
        text = when (chat.kind) {
            ChatKind.Group, ChatKind.Channel -> tr(R.string.sparira_dalla_lista_e_non, chat.title)
            else -> tr(R.string.sparira_dalla_lista_insieme_ai, chat.title)
        },
        buttons = buttons,
        onDismiss = dismiss,
    )
}

// Riga "Archiviate" in cima alla lista chat, con il numero di chat da leggere.
@Composable
fun ArchiveRow(archived: List<ChatSummary>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = NtnTheme.colors
    val toRead = archived.count { it.isUnread }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NtnText(tr(R.string.archiviate), NtnTheme.type.body, Modifier.weight(1f))
        NtnText(
            if (toRead > 0) tr(R.string.da_leggere, toRead) else "${archived.size}",
            NtnTheme.type.bodySmall,
            color = colors.textSecondary,
        )
        Spacer(Modifier.size(4.dp))
        ChevronIcon()
    }
}

// Le chat archiviate: stesse righe, stessi swipe, con "Ripristina" al posto di "Archivia".
@Composable
fun ArchiveScreen(chats: List<ChatSummary>, actions: ChatListActions, onOpenChat: (Long) -> Unit, onBack: () -> Unit) {
    val colors = NtnTheme.colors
    val listState = rememberLazyListState()
    val reordering = actions.reordering && actions.reorderArchive
    val archivePinned = chats.filter { it.pinned }
    val reorder = remember(reordering) { PinnedReorder(listState, archivePinned.map { it.id }) }
    BackHandler(enabled = reordering) { actions.reordering = false }
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .topAndSidesPadding(),
    ) {
        Box(
            Modifier
                .padding(start = 12.dp, top = 8.dp)
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button) { if (reordering) actions.reordering = false else onBack() },
            contentAlignment = Alignment.Center,
        ) {
            BackIcon()
        }
        Box(Modifier.fillMaxSize()) { LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottomInset() + 32.dp),
        ) {
            item { NtnText(tr(R.string.archiviate), NtnTheme.type.title, Modifier.padding(start = 16.dp)) }
            if (reordering) {
                pinnedReorderSection(archivePinned, reorder, actions)
                return@LazyColumn
            }
            if (chats.isEmpty()) {
                item {
                    NtnText(
                        tr(R.string.nessuna_chat_archiviata_trascina_una),
                        NtnTheme.type.body,
                        Modifier.padding(start = 16.dp, top = 24.dp, end = 16.dp),
                        color = colors.textSecondary,
                    )
                }
            }
            chatSection(tr(R.string.fissate), chats.filter { it.pinned }, actions, onOpenChat)
            chatSection(tr(R.string.tutte), chats.filterNot { it.pinned }, actions, onOpenChat)
            item { Spacer(Modifier.height(8.dp)) }
        }
            BottomFade()
            UndoPill(actions, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset() + if (LocalOffline.current) 56.dp else 16.dp))
        }
    }
    ChatActionDialogs(actions)
}
