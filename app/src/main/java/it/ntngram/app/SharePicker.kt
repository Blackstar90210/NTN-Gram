package it.ntngram.app

import it.ntngram.app.designsystem.SectionLabel
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTextField
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.tdlib.ChatSummary

// Scelta della chat a cui inviare quello che un'altra app ha condiviso con NTN-Gram.
@Composable
fun SharePicker(chats: List<ChatSummary>, accounts: Accounts, summary: String, onPick: (Long) -> Unit, onCancel: () -> Unit) {
    val colors = NtnTheme.colors
    val slots by accounts.shown.collectAsState()
    val active by accounts.active.collectAsState()
    var query by remember { mutableStateOf("") }
    val shown = chats.filter { query.isBlank() || it.title.contains(query.trim(), ignoreCase = true) }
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
                .clickable(role = Role.Button, onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) {
            BackIcon()
        }
        Box(Modifier.fillMaxSize()) { LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottomInset() + 32.dp),
        ) {
            item { NtnText(tr(R.string.condividi_con), NtnTheme.type.title, Modifier.padding(start = 16.dp)) }
            item {
                NtnText(
                    summary,
                    NtnTheme.type.body,
                    Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
                    color = colors.textSecondary,
                    maxLines = 2,
                )
            }
            // Con più account si sceglie prima da quale parte; quello che si condivide resta in attesa.
            if (slots.size > 1) {
                item { SectionLabel(tr(R.string.invia_da)) }
                itemsIndexed(slots, key = { _, slot -> "account ${slot.number}" }) { index, slot ->
                    AccountRow(
                        slot,
                        slot == active,
                        Modifier.padding(top = if (index == 0) 0.dp else 2.dp).clip(groupShape(index, slots.lastIndex)).background(colors.surface),
                        showToRead = false,
                    ) { accounts.switchTo(slot) }
                }
                item { SectionLabel(tr(R.string.a_chi)) }
            }
            item { NtnTextField(query, { query = it }, tr(R.string.cerca_una_chat), Modifier.padding(bottom = 16.dp)) }
            itemsIndexed(shown, key = { _, chat -> chat.id }) { index, chat ->
                Row(
                    Modifier
                        .padding(top = if (index == 0) 0.dp else 2.dp)
                        .fillMaxWidth()
                        .clip(groupShape(index, shown.lastIndex))
                        .background(colors.surface)
                        .clickable(role = Role.Button) { onPick(chat.id) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PhotoAvatar(chat.title.initial(), chat.photo)
                    Spacer(Modifier.width(14.dp))
                    NtnText(chat.title, NtnTheme.type.body, Modifier.weight(1f), maxLines = 1)
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
            BottomFade()
        }
    }
}
