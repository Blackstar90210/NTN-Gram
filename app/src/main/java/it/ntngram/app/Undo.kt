package it.ntngram.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.ChatAction
import it.ntngram.app.tdlib.ChatSummary
import kotlinx.coroutines.delay

// Uno swipe appena fatto. A Telegram arriva solo quando l'avviso "Annulla" sparisce: una lettura già
// inviata l'altra persona la vedrebbe, e una chat fissata archiviata e ripresa non sarebbe più fissata.
data class WaitingAction(val chatId: Long, val action: ChatAction, val readUpTo: Long? = null, val unread: Int = 0)

// Le liste (principale, Archiviate) come saranno dopo lo swipe in attesa.
internal fun WaitingAction?.applyTo(main: List<ChatSummary>, archive: List<ChatSummary>): Pair<List<ChatSummary>, List<ChatSummary>> {
    if (this == null) return main to archive
    fun List<ChatSummary>.change(edit: (ChatSummary) -> ChatSummary) = map { if (it.id == chatId) edit(it) else it }
    fun move(from: List<ChatSummary>, to: List<ChatSummary>, archived: Boolean): Pair<List<ChatSummary>, List<ChatSummary>> {
        val chat = from.firstOrNull { it.id == chatId } ?: return from to to
        return from - chat to listOf(chat.copy(archived = archived, pinned = false)) + to
    }
    return when (action) {
        ChatAction.MarkRead -> {
            val read = { chat: ChatSummary ->
                val left = (chat.unreadCount - unread).coerceAtLeast(0)
                chat.copy(unreadCount = left, mentionCount = if (left == 0) 0 else chat.mentionCount, markedUnread = false)
            }
            main.change(read) to archive.change(read)
        }
        ChatAction.MarkUnread -> {
            val mark = { chat: ChatSummary -> chat.copy(markedUnread = true) }
            main.change(mark) to archive.change(mark)
        }
        ChatAction.Archive -> move(main, archive, archived = true)
        ChatAction.Unarchive -> move(archive, main, archived = false).let { (from, to) -> to to from }
        else -> main to archive
    }
}

// Passato il tempo per ripensarci, o uscendo dall'app, l'azione parte.
@Composable
fun CommitWaitingAction(actions: ChatListActions) {
    val waiting = actions.waiting
    // Chi usa TalkBack può aver chiesto ad Android più tempo per gli avvisi.
    val time = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(UNDO_MS, containsText = true, containsControls = true) ?: UNDO_MS
    LaunchedEffect(waiting) {
        if (waiting != null) {
            delay(time)
            actions.commit()
        }
    }
    val settling = actions.settling
    LaunchedEffect(settling) {
        if (settling != null) {
            delay(SETTLE_MS)
            actions.settled()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { actions.commit() }
}

// L'avviso in basso dopo uno swipe: cosa è successo e "Annulla".
@Composable
fun UndoPill(actions: ChatListActions, modifier: Modifier = Modifier) =
    UndoPill(actions.waiting?.action?.doneText(), actions::undo, modifier)

// text: cosa è successo, null se non c'è niente da annullare.
@Composable
internal fun UndoPill(waiting: String?, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    // Mentre l'avviso sparisce si legge ancora l'ultima azione.
    var last by remember { mutableStateOf(waiting) }
    LaunchedEffect(waiting) { if (waiting != null) last = waiting }
    val colors = NtnTheme.colors
    AnimatedVisibility(
        waiting != null,
        modifier,
        enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 2 },
        exit = fadeOut(tween(220)) + slideOutVertically(tween(220)) { it / 2 },
        label = "annulla",
    ) {
        Row(
            Modifier
                .height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.inverse)
                .padding(start = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NtnText(
                (waiting ?: last).orEmpty(),
                NtnTheme.type.bodySmall,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.onInverse,
                maxLines = 1,
            )
            Box(
                Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(role = Role.Button) { onUndo() }
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                NtnText(tr(R.string.annulla_azione), NtnTheme.type.bodySmall.copy(fontWeight = FontWeight.Bold), color = colors.onInverse, maxLines = 1)
            }
        }
    }
}

private fun ChatAction.doneText(): String = when (this) {
    ChatAction.MarkRead -> tr(R.string.segnata_letta)
    ChatAction.MarkUnread -> tr(R.string.segnata_da_leggere)
    ChatAction.Archive -> tr(R.string.chat_archiviata)
    ChatAction.Unarchive -> tr(R.string.chat_ripristinata)
    else -> ""
}

internal const val UNDO_MS = 5_000L
private const val SETTLE_MS = 1_000L
