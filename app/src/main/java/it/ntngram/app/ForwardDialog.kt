package it.ntngram.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTextField
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.tdlib.ChatSummary
import kotlinx.coroutines.launch

// Una riga dell'elenco: una sezione col suo titolo e le sue chat.
private data class ForwardSection(val label: String, val chats: List<ChatSummary>)

// La finestra "Inoltra a…": compare ingrandendosi in 260 ms sopra uno sfondo che si scurisce e
// sparisce in dissolvenza in 180 ms, come i menu dell'app. In cima le chat scelte nelle
// impostazioni (di base le fissate), poi tutte le chat in ordine alfabetico; la ricerca filtra tutto.
@Composable
fun ForwardDialog(
    chats: List<ChatSummary>,
    top: ForwardTop,
    topChatIds: suspend () -> List<Long>,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NtnTheme.colors
    val scope = rememberCoroutineScope()
    val shown = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(260, easing = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1f))) }
    fun close(then: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch {
            shown.animateTo(0f, tween(180))
            then()
        }
    }

    var query by remember { mutableStateOf("") }
    // Le chat più usate arrivano da Telegram, a finestra già aperta.
    var usedIds by remember { mutableStateOf<List<Long>?>(null) }
    LaunchedEffect(top) {
        if (top == ForwardTop.MostUsed) usedIds = runCatching { topChatIds() }.getOrDefault(emptyList())
    }

    val byId = remember(chats) { chats.associateBy { it.id } }
    val topChats = when (top) {
        ForwardTop.Pinned -> chats.filter { it.pinned }
        ForwardTop.MostUsed -> usedIds?.mapNotNull(byId::get).orEmpty().ifEmpty { chats.take(8) }
        ForwardTop.Recent -> chats.take(8)
    }
    val topLabel = when (top) {
        ForwardTop.Pinned -> tr(R.string.fissate)
        ForwardTop.MostUsed -> tr(R.string.sezione_piu_usate)
        ForwardTop.Recent -> tr(R.string.sezione_recenti)
    }
    val needle = query.trim()
    fun List<ChatSummary>.filtered() = filter { needle.isEmpty() || it.title.contains(needle, ignoreCase = true) }
    val topIds = topChats.map { it.id }.toSet()
    val sections = listOf(
        ForwardSection(topLabel, topChats.filtered()),
        ForwardSection(tr(R.string.tutte_le_chat), chats.filter { it.id !in topIds }.sortedBy { it.title.lowercase() }.filtered()),
    ).filter { it.chats.isNotEmpty() }

    val height = (LocalConfiguration.current.screenHeightDp * 0.66f).dp
    Dialog(
        onDismissRequest = { close(onDismiss) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // Lo sfondo scuro lo disegna la finestra qui sotto, in dissolvenza: si toglie quello di sistema.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f * shown.value))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close(onDismiss) },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .graphicsLayer {
                        val p = shown.value
                        val scale = if (closing) 0.94f + 0.06f * p else 0.88f + 0.12f * p
                        scaleX = scale
                        scaleY = scale
                        alpha = p
                    }
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .height(height)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(32.dp))
                    .background(colors.menu)
                    // Tocchi dentro la finestra non la chiudono.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            ) {
                NtnText(
                    tr(R.string.inoltra_a),
                    NtnTheme.type.title.copy(fontSize = 26.sp, lineHeight = 32.sp),
                    Modifier.padding(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 12.dp),
                )
                NtnTextField(query, { query = it }, tr(R.string.cerca_una_chat), Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                ) {
                    sections.forEach { section ->
                        item(key = "label-${section.label}") {
                            SectionLabel(section.label, Modifier.padding(start = 8.dp, top = 12.dp, bottom = 8.dp))
                        }
                        items(section.chats.size, key = { index -> "${section.label}-${section.chats[index].id}" }) { index ->
                            val chat = section.chats[index]
                            Row(
                                Modifier
                                    .padding(top = if (index == 0) 0.dp else 2.dp)
                                    .fillMaxWidth()
                                    .clip(groupShape(index, section.chats.lastIndex))
                                    .background(colors.dialogButton)
                                    .clickable(role = Role.Button) { close { onPick(chat.id) } }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PhotoAvatar(chat.title.initial(), chat.photo, size = 40.dp)
                                Spacer(Modifier.width(14.dp))
                                NtnText(chat.title, NtnTheme.type.body, Modifier.weight(1f), maxLines = 1)
                            }
                        }
                    }
                }
                Box(
                    Modifier
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 4.dp)
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp, 8.dp, 28.dp, 28.dp))
                        .background(colors.dialogButton)
                        .clickable(role = Role.Button) { close(onDismiss) },
                    contentAlignment = Alignment.Center,
                ) {
                    NtnText(tr(R.string.annulla), NtnTheme.type.body.copy(fontSize = 18.sp))
                }
            }
        }
    }
}
