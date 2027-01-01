package it.ntngram.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import it.ntngram.app.designsystem.DialogButton
import it.ntngram.app.designsystem.ListIcon
import it.ntngram.app.designsystem.MenuItem
import it.ntngram.app.designsystem.MoreIcon
import it.ntngram.app.designsystem.NtnDialog
import it.ntngram.app.designsystem.NtnMenu
import it.ntngram.app.designsystem.NtnSwitch
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.PinIcon
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.designsystem.named
import it.ntngram.app.tdlib.PinChange
import it.ntngram.app.tdlib.PinnedMessage
import it.ntngram.app.tdlib.PinnedMessages
import it.ntngram.app.tdlib.PinnedState
import kotlinx.coroutines.delay

// I messaggi fissati: la fascia in cima alla chat, l'elenco, le finestre.

// I messaggi con la puntina accanto all'ora.
internal val LocalPinnedIds = compositionLocalOf<Set<Long>> { emptySet() }

// Un tocco porta al messaggio e la fascia passa a quello fissato prima.
@Composable
internal fun PinnedBar(items: List<PinnedMessage>, onJump: (Long) -> Unit, onOpenList: () -> Unit) {
    if (items.isEmpty()) return
    val colors = NtnTheme.colors
    val ids = items.map { it.id }
    var turn by remember(ids) { mutableIntStateOf(0) }
    val now = items[turn.coerceIn(items.indices)]
    Row(
        Modifier
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 60.dp)
                .clickable(role = Role.Button, onClickLabel = tr(R.string.vai_al_messaggio)) {
                    onJump(now.id)
                    turn = (turn + 1) % items.size
                }
                .padding(start = 16.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) {
                if (items.size == 1) PinIcon(size = 20.dp) else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(minOf(items.size, DOTS)) { index ->
                        Box(Modifier.size(6.dp).clip(CircleShape).background(if (index == minOf(turn, DOTS - 1)) colors.text else colors.raised))
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                NtnText(
                    if (items.size == 1) tr(R.string.messaggio_fissato) else tr(R.string.messaggio_fissato_n, turn + 1, items.size),
                    NtnTheme.type.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp), color = colors.textSecondary, maxLines = 1,
                )
                NtnText(describe(now.kind, now.text, LocalVoiceText.current), NtnTheme.type.body.copy(fontSize = 15.sp, lineHeight = 21.sp), maxLines = 1)
            }
        }
        Box(
            Modifier.padding(horizontal = 4.dp).size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onOpenList).named(tr(R.string.messaggi_fissati)),
            contentAlignment = Alignment.Center,
        ) { ListIcon() }
    }
}

private const val DOTS = 4

@Composable
internal fun PinnedPage(
    state: PinnedState,
    // Con una persona i fissati li vede anche l'altra, non "tutti".
    private: Boolean,
    onOpen: (PinnedMessage) -> Unit,
    onUnpin: (Long) -> Unit,
    onUnpinAll: () -> Unit,
    onUndo: () -> Unit,
    onBack: () -> Unit,
) {
    var menu by remember { mutableStateOf(0L) }
    var asking by remember { mutableStateOf(false) }
    if (asking) NtnDialog(
        title = tr(R.string.togliere_tutti_titolo),
        text = tr(if (private) R.string.togliere_tutti_nota else R.string.togliere_tutti_nota_gruppo),
        buttons = listOf(DialogButton(tr(R.string.togli_tutti), destructive = true, onClick = onUnpinAll), DialogButton(tr(R.string.annulla)) {}),
        onDismiss = { asking = false },
    )
    val items = state.items
    ManagedPage(
        tr(R.string.messaggi_fissati), onBack,
        button = tr(R.string.togli_tutti).takeIf { state.canPin && items.size > 1 },
        onButton = { asking = true },
        enabled = !LocalOffline.current,
        error = state.error,
        destructive = true,
        notice = { PinUndo(state.waiting, onUndo) },
    ) {
        if (!state.loaded) {
            item(key = "attesa") { ManagedNote(tr(R.string.caricamento)) }
            return@ManagedPage
        }
        itemsIndexed(items, key = { _, message -> message.id }) { index, message ->
            Row(
                Modifier
                    .padding(top = if (index == 0) 0.dp else 2.dp)
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)
                    .clip(groupShape(index, items.lastIndex))
                    .background(NtnTheme.colors.surface)
                    .clickable(role = Role.Button, onClickLabel = tr(R.string.vai_al_messaggio)) { onOpen(message) }
                    .padding(start = 18.dp, top = 12.dp, bottom = 12.dp, end = if (state.canPin) 6.dp else 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val name = message.senderName.ifBlank { tr(R.string.senza_nome) }
                PhotoAvatar(name.initial(), message.senderPhoto)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    NtnText(name, NtnTheme.type.body.copy(fontSize = 17.sp, lineHeight = 23.sp), maxLines = 1)
                    Spacer(Modifier.height(2.dp))
                    NtnText(
                        formatListTime(message.date) + " · " + describe(message.kind, message.text, LocalVoiceText.current),
                        NtnTheme.type.bodySmall, color = NtnTheme.colors.textSecondary, maxLines = 2,
                    )
                }
                if (state.canPin) Box {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { menu = message.id },
                        contentAlignment = Alignment.Center,
                    ) { MoreIcon() }
                    if (menu == message.id) NtnMenu(
                        listOf(
                            MenuItem(tr(R.string.vai_al_messaggio)) { onOpen(message) },
                            MenuItem(tr(R.string.togli_dai_fissati)) { onUnpin(message.id) },
                        ),
                        onDismiss = { menu = 0L },
                        alignEnd = true,
                    )
                }
            }
        }
        item(key = "nota") {
            ManagedNote(when {
                items.isNotEmpty() -> tr(R.string.tocca_per_vederlo)
                state.canPin -> tr(R.string.nessun_fissato_nota, tr(R.string.fissa))
                else -> tr(R.string.nessun_fissato)
            })
        }
    }
}

// L'elenco aperto dalla gestione, senza la chat: gli aggiornamenti li tiene finché è aperto.
@Composable
internal fun PinnedOf(pinned: PinnedMessages, state: PinnedState, onOpen: (PinnedMessage) -> Unit, onBack: () -> Unit) {
    CommitPin(pinned, state.waiting)
    DisposableEffect(pinned) { onDispose { pinned.commit() } }
    PinnedPage(state, private = false, onOpen, pinned::unpin, pinned::unpinAll, pinned::undo, onBack)
}

// Passato il tempo per ripensarci, o uscendo dall'app, la modifica parte.
@Composable
internal fun CommitPin(pinned: PinnedMessages, waiting: PinChange?) {
    val time = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(UNDO_MS, containsText = true, containsControls = true) ?: UNDO_MS
    LaunchedEffect(pinned, waiting) {
        if (waiting != null) {
            delay(time)
            pinned.commit()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { pinned.commit() }
}

@Composable
internal fun PinUndo(waiting: PinChange?, onUndo: () -> Unit, modifier: Modifier = Modifier) =
    UndoPill(waiting?.let { tr(if (it.pin) R.string.messaggio_fissato else R.string.tolto_dai_fissati) }, onUndo, modifier)

// person: il nome dell'altra persona, null in un gruppo.
@Composable
internal fun PinDialog(person: String?, onPin: (notify: Boolean, onlyForSelf: Boolean) -> Unit, onDismiss: () -> Unit) {
    var on by remember { mutableStateOf(person != null) }
    NtnDialog(
        title = tr(R.string.fissare_il_messaggio),
        text = tr(if (person != null) R.string.fissare_nota else R.string.fissare_nota_gruppo),
        buttons = listOf(
            DialogButton(tr(R.string.fissa)) { if (person != null) onPin(false, !on) else onPin(on, false) },
            DialogButton(tr(R.string.annulla)) {},
        ),
        onDismiss = onDismiss,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(NtnTheme.colors.dialogButton)
                .clickable(role = Role.Switch) { on = !on }
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                NtnText(if (person != null) tr(R.string.anche_per, person) else tr(R.string.avvisa_tutti), NtnTheme.type.body.copy(fontSize = 17.sp, lineHeight = 23.sp), maxLines = 2)
                NtnText(tr(if (person != null) R.string.anche_per_nota else R.string.avvisa_tutti_nota), NtnTheme.type.bodySmall, color = NtnTheme.colors.textSecondary)
            }
            Spacer(Modifier.width(14.dp))
            NtnSwitch(on)
        }
    }
}
