package it.ntngram.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.Badge
import it.ntngram.app.designsystem.CheckIcon
import it.ntngram.app.designsystem.NtnPopup
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.PlusIcon

// "Indietro" nelle pagine di accesso, solo mentre si aggiunge un altro account.
internal val LocalCancelAdding = compositionLocalOf<(() -> Unit)?> { null }

// Quante chat ha da leggere un account, anche se non è quello in uso.
@Composable
internal fun chatsToRead(slot: AccountSlot): Int {
    val chats = slot.telegram.chats.collectAsState()
    val count by remember(slot) { derivedStateOf { chats.value.count { it.isToRead() } } }
    return count
}

// Foto, nome e username di un account. La sua foto sta tra i suoi file, non tra quelli dell'account in uso.
@Composable
internal fun AccountRow(slot: AccountSlot, current: Boolean, modifier: Modifier, showToRead: Boolean = true, onClick: () -> Unit) {
    val colors = NtnTheme.colors
    val status by slot.telegram.status.collectAsState()
    val files = slot.telegram.files.collectAsState()
    val account = status.account
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = current }
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalFiles provides files, LocalDownload provides { id, priority -> slot.telegram.download(id, priority) }) {
            PhotoAvatar(account?.firstName.orEmpty().initial(), account?.photo, size = 40.dp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            NtnText(account?.fullName() ?: "…", NtnTheme.type.body, maxLines = 1)
            if (account != null) {
                NtnText(account.username?.let { "@$it" } ?: "+${account.phoneNumber}", NtnTheme.type.bodySmall, color = colors.textSecondary, maxLines = 1)
            }
        }
        val toRead = if (current || !showToRead) 0 else chatsToRead(slot)
        if (current || toRead > 0) Spacer(Modifier.width(12.dp))
        if (current) CheckIcon(read = false, color = colors.text, modifier = Modifier.size(22.dp))
        if (toRead > 0) Badge(toRead.toString())
    }
}

@Composable
internal fun AddAccountRow(modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(NtnTheme.colors.raised, CircleShape), contentAlignment = Alignment.Center) { PlusIcon() }
        Spacer(Modifier.width(14.dp))
        NtnText(tr(R.string.aggiungi_account), NtnTheme.type.body, Modifier.weight(1f), maxLines = 2)
    }
}

// Il menu che si apre tenendo premuta la propria foto in basso.
@Composable
internal fun AccountMenu(accounts: Accounts, onDismiss: () -> Unit) {
    val slots by accounts.shown.collectAsState()
    val active by accounts.active.collectAsState()
    NtnPopup(onDismiss, maxWidth = 320.dp) { close ->
        slots.forEach { slot ->
            AccountRow(slot, slot == active, Modifier) { close { accounts.switchTo(slot) } }
        }
        if (slots.size < MAX_ACCOUNTS) AddAccountRow(Modifier) { close(accounts::add) }
    }
}
