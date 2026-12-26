package it.ntngram.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.tdlib.Contact
import it.ntngram.app.tdlib.Presence
import it.ntngram.app.tdlib.TelegramEngine
import kotlinx.coroutines.launch

// Risultato di un caricamento da TDLib: in corso, riuscito o fallito.
private sealed interface Loading<out T> {
    data object Busy : Loading<Nothing>
    data class Done<T>(val value: T) : Loading<T>
    data object Failed : Loading<Nothing>
}

// Stessa impaginazione della lista chat: titolo grande in alto, spazio per la barra in basso.
@Composable
internal fun SectionColumn(
    insets: PaddingValues,
    loading: Boolean,
    // Durante il caricamento la lista è quasi vuota: con uno stato a parte non fa perdere il punto in cui si era.
    state: LazyListState = if (loading) remember { LazyListState() } else rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = insets.calculateTopPadding() + 48.dp,
            bottom = insets.calculateBottomPadding() + 104.dp,
        ),
        content = content,
    )
}

@Composable
private fun Note(text: String) {
    NtnText(
        text,
        NtnTheme.type.body,
        Modifier.padding(start = 16.dp, top = 32.dp),
        color = NtnTheme.colors.textSecondary,
    )
}

// I contatti della rubrica di Telegram, divisi per iniziale. Un tocco apre la chat.
@Composable
fun ContactsSection(telegram: TelegramEngine, insets: PaddingValues, onOpenChat: (Long) -> Unit) {
    val scope = rememberCoroutineScope()
    val contacts by produceState<Loading<List<Contact>>>(Loading.Busy) {
        value = runCatching { telegram.contacts() }.fold({ Loading.Done(it) }, { Loading.Failed })
    }
    SectionColumn(insets, contacts is Loading.Busy) {
        when (val state = contacts) {
            Loading.Busy -> {
                item { BigHeadline(tr(R.string.i_tuoi_contatti)) }
                item { Note(tr(R.string.caricamento_dei_contatti)) }
            }
            Loading.Failed -> {
                item { BigHeadline(tr(R.string.i_tuoi_contatti)) }
                item { Note(tr(R.string.non_e_stato_possibile_caricare)) }
            }
            is Loading.Done -> {
                val list = state.value
                item {
                    when (list.size) {
                        0 -> BigHeadline(tr(R.string.nessun_contatto))
                        1 -> BigHeadline(tr(R.string.hai), tr(R.string.n1_contatto), ".")
                        else -> BigHeadline(tr(R.string.hai), tr(R.string.contatti, list.size), ".")
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
                list.groupBy { it.name.letter() }.forEach { (letter, group) ->
                    item(key = "lettera-$letter") { SectionLabel(letter) }
                    itemsIndexed(group, key = { _, contact -> contact.userId }) { index, contact ->
                        ContactRow(
                            contact,
                            Modifier.padding(top = if (index == 0) 0.dp else 2.dp),
                            groupShape(index, group.lastIndex),
                        ) {
                            scope.launch {
                                runCatching { telegram.privateChat(contact.userId) }.onSuccess(onOpenChat)
                            }
                        }
                    }
                }
            }
        }
    }
}

// Lettera sotto cui mettere un nome: "#" per numeri e simboli.
private fun String.letter(): String {
    val first = firstOrNull { !it.isWhitespace() } ?: return "#"
    return if (first.isLetter()) first.uppercase() else "#"
}

@Composable
private fun ContactRow(contact: Contact, modifier: Modifier, shape: RoundedCornerShape, onClick: () -> Unit) {
    val colors = NtnTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PhotoAvatar(contact.name.initial(), contact.photo)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            NtnText(contact.name.ifBlank { tr(R.string.senza_nome) }, NtnTheme.type.body, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            NtnText(
                contact.presence.label(),
                NtnTheme.type.bodySmall,
                color = if (contact.presence is Presence.Online) colors.text else colors.textSecondary,
                maxLines = 1,
            )
        }
    }
}
