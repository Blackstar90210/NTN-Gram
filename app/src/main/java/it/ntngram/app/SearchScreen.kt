package it.ntngram.app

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.CloseIcon
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SearchIcon
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.tdlib.FoundMessage
import it.ntngram.app.tdlib.SearchResults
import it.ntngram.app.tdlib.TelegramEngine
import it.ntngram.app.tdlib.TelegramException
import kotlinx.coroutines.delay

// Pagina "Cerca" come in Essential Space: freccia e titolo in alto, testo d'aiuto
// al centro, campo di ricerca in basso che sale insieme alla tastiera.
// La ricerca scritta resta quando si apre una chat e si torna indietro: per questo
// la tiene chi chiama.
@Composable
fun SearchScreen(
    telegram: TelegramEngine,
    query: String,
    onQueryChange: (String) -> Unit,
    onOpenChat: (Long) -> Unit,
    onOpenMessage: (chatId: Long, messageId: Long, topicId: Int) -> Unit,
    onBack: () -> Unit,
    // Se diverso da 0 si cerca solo dentro quella chat (chatTitle è il suo nome).
    chatId: Long = 0L,
    chatTitle: String = "",
) {
    val colors = NtnTheme.colors
    SecureScreen(chatId != 0L && telegram.hasProtectedContent(chatId))
    var results by remember { mutableStateOf<SearchResults?>(null) }
    // Altri risultati arrivati scorrendo, e da dove continuare.
    var more by remember { mutableStateOf<List<FoundMessage>>(emptyList()) }
    var next by remember { mutableStateOf<String?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }

    // Si cerca quando si smette di scrivere per un attimo, non a ogni lettera.
    LaunchedEffect(query) {
        val text = query.trim()
        more = emptyList()
        next = null
        if (text.isEmpty()) {
            results = null
            error = null
            return@LaunchedEffect
        }
        delay(350)
        searching = true
        try {
            results = if (chatId != 0L) {
                val page = telegram.searchInChat(chatId, text, null)
                SearchResults(emptyList(), page.messages, page.next)
            } else {
                telegram.search(text)
            }
            next = results?.next
            error = null
        } catch (e: TelegramException) {
            error = e.message
        } finally {
            // Anche se intanto si è scritto altro e questa ricerca si interrompe.
            searching = false
        }
    }

    // Scorrendo verso la fine dell'elenco si caricano altri risultati.
    val nearEnd by remember {
        androidx.compose.runtime.derivedStateOf {
            val info = listState.layoutInfo
            info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearEnd, next, results) {
        val token = next ?: return@LaunchedEffect
        if (!nearEnd || loadingMore) return@LaunchedEffect
        val text = query.trim()
        loadingMore = true
        try {
            val page = if (chatId != 0L) telegram.searchInChat(chatId, text, token) else telegram.searchMore(text, token)
            more = more + page.messages
            next = page.next
        } catch (e: TelegramException) {
            next = null
        } finally {
            loadingMore = false
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                BackIcon()
            }
            NtnText(
                if (chatId != 0L) tr(R.string.cerca_in, chatTitle) else tr(R.string.cerca),
                NtnTheme.type.body.copy(fontSize = 24.sp, lineHeight = 30.sp, textAlign = TextAlign.Center),
                Modifier.weight(1f),
                maxLines = 1,
            )
            Spacer(Modifier.width(48.dp))
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val current = results
            val message = when {
                error != null -> error
                query.isBlank() -> if (chatId != 0L) tr(R.string.cerca_nei_messaggi_di_questa) else tr(R.string.cerca_tra_le_tue_chat)
                current == null -> if (searching) tr(R.string.ricerca) else null
                current.chats.isEmpty() && current.messages.isEmpty() -> tr(R.string.nessun_risultato_per, query.trim())
                else -> null
            }
            if (message != null) {
                NtnText(
                    message,
                    NtnTheme.type.body.copy(textAlign = TextAlign.Center),
                    Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 40.dp),
                    color = colors.textSecondary,
                )
            } else if (current != null) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                ) {
                    if (current.chats.isNotEmpty()) {
                        item(key = "label-chat") { SectionLabel("Chat") }
                        itemsIndexed(current.chats, key = { _, chat -> "chat-${chat.id}" }) { index, chat ->
                            ChatRow(
                                chat,
                                Modifier.padding(top = if (index == 0) 0.dp else 2.dp),
                                groupShape(index, current.chats.lastIndex),
                                onClick = {
                                    keyboard?.hide()
                                    onOpenChat(chat.id)
                                },
                            )
                        }
                    }
                    messageSection((current.messages + more).distinctBy { it.chatId to it.messageId }) { found ->
                        keyboard?.hide()
                        onOpenMessage(found.chatId, found.messageId, found.topicId)
                    }
                }
            }
            OfflinePill(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp))
        }

        // Campo di ricerca in basso, a pillola da 56dp, attaccato sopra la tastiera.
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)
                .focusRequester(focus),
            singleLine = true,
            textStyle = NtnTheme.type.body.copy(color = colors.text),
            cursorBrush = SolidColor(colors.text),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            decorationBox = { field ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .background(colors.raised, RoundedCornerShape(28.dp))
                        .padding(start = 20.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SearchIcon(colors.textSecondary)
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) NtnText(tr(R.string.cerca), NtnTheme.type.body, color = colors.textSecondary)
                        field()
                    }
                    if (query.isNotEmpty()) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { onQueryChange("") },
                            contentAlignment = Alignment.Center,
                        ) {
                            CloseIcon()
                        }
                    }
                }
            },
        )
    }
}

private fun LazyListScope.messageSection(messages: List<FoundMessage>, onOpen: (FoundMessage) -> Unit) {
    if (messages.isEmpty()) return
    item(key = "label-messages") { SectionLabel(tr(R.string.messaggi_2)) }
    itemsIndexed(messages, key = { _, m -> "msg-${m.chatId}-${m.messageId}" }) { index, message ->
        FoundMessageRow(
            message,
            Modifier.padding(top = if (index == 0) 0.dp else 2.dp),
            groupShape(index, messages.lastIndex),
            onClick = { onOpen(message) },
        )
    }
}

// Un messaggio trovato: chat, data e testo, con "Tu:" o il nome di chi ha scritto.
@Composable
private fun FoundMessageRow(message: FoundMessage, modifier: Modifier, shape: RoundedCornerShape, onClick: () -> Unit) {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PhotoAvatar(message.chatTitle.initial(), message.photo)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NtnText(message.chatTitle, type.body, Modifier.weight(1f), maxLines = 1)
                Spacer(Modifier.width(8.dp))
                NtnText(formatListTime(message.date), type.bodySmall.copy(fontSize = 12.sp), color = colors.textSecondary)
            }
            Spacer(Modifier.height(2.dp))
            val prefix = when {
                message.outgoing -> tr(R.string.tu_prefisso)
                message.senderName != null -> "${message.senderName}: "
                else -> ""
            }
            NtnText(
                prefix + describe(message.kind, message.text),
                type.bodySmall,
                color = colors.textSecondary,
                maxLines = 2,
            )
        }
    }
}
