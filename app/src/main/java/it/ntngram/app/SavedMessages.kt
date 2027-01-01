package it.ntngram.app

import it.ntngram.app.tdlib.StyledText
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import it.ntngram.app.designsystem.ChatIcon
import it.ntngram.app.designsystem.CloseIcon
import it.ntngram.app.designsystem.DialogButton
import it.ntngram.app.designsystem.NothingRed
import it.ntngram.app.designsystem.NtnButton
import it.ntngram.app.designsystem.NtnDialog
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.designsystem.named
import it.ntngram.app.tdlib.ChatSummary
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.Conversation
import it.ntngram.app.tdlib.LinkKind
import it.ntngram.app.tdlib.LinkPreviewInfo
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.MessageItem
import it.ntngram.app.tdlib.SendState
import it.ntngram.app.tdlib.StyleKind
import it.ntngram.app.tdlib.TelegramEngine
import it.ntngram.app.tdlib.TextLink
import it.ntngram.app.tdlib.TextStyleSpan
import kotlin.math.roundToInt
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

// Un box della pagina Salvati: un messaggio, oppure un album intero.
internal class SavedBox(val message: MessageItem, val album: AlbumGroup?) {
    val members: List<MessageItem> get() = album?.members ?: listOf(message)
    val ids: List<Long> get() = members.map { it.id }

    // Il più recente dell'album: non cambia mentre si caricano i messaggi più vecchi.
    val key: Long get() = album?.newest?.id ?: message.id
}

// Dai messaggi (dal più recente) ai box: foto e video dello stesso album stanno in un box solo.
internal fun savedBoxes(messages: List<MessageItem>): List<SavedBox> {
    val albums = groupAlbums(messages)
    return messages.mapNotNull { message ->
        val album = albums[message.id]
        when {
            album == null -> SavedBox(message, null)
            album.newest.id == message.id -> SavedBox(album.main, album)
            else -> null
        }
    }
}

private val Visual = listOf(ContentKind.Photo, ContentKind.Video, ContentKind.Gif)

// I Messaggi salvati come appunti, alla maniera di Essential Space: ogni messaggio è un box
// che, toccato, si apre da solo. "Scrivi un appunto" accetta anche foto, video, file e vocali. Un box si elimina
// trascinandolo a sinistra, oppure tenendolo premuto per sceglierne più d'uno. La chat classica resta sul
// pulsante in alto a destra.
@Composable
fun SavedSection(
    telegram: TelegramEngine,
    insets: PaddingValues,
    // Per «Inoltra»: le chat tra cui scegliere e cosa fare alla scelta.
    forwardChats: List<ChatSummary>,
    onForward: (fromChatId: Long, messageIds: List<Long>, toChatId: Long) -> Unit,
    onLink: (TextLink) -> Unit,
    onOpenAsChat: (Long) -> Unit,
) {
    var chatId by rememberSaveable { mutableStateOf(0L) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (chatId == 0L) runCatching { telegram.savedChatId() }.onSuccess { chatId = it }.onFailure { failed = true }
    }
    if (chatId == 0L) {
        SectionColumn(insets, loading = true) {
            item { BigHeadline(tr(R.string.i_tuoi_appunti)) }
            item { SavedNotice(if (failed) tr(R.string.non_e_stato_possibile_caricare_2) else tr(R.string.caricamento_dei_messaggi_salvati)) }
        }
        return
    }
    // La stessa conversazione delle chat: i box si aggiornano da soli e i più vecchi si caricano scorrendo.
    val conversation = remember(chatId) { telegram.openChat(chatId) }
    DisposableEffect(conversation) { onDispose { conversation.close() } }
    SavedBoxes(telegram, conversation, insets, forwardChats, onForward, onLink, onOpenAsChat)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SavedBoxes(
    telegram: TelegramEngine,
    conversation: Conversation,
    insets: PaddingValues,
    forwardChats: List<ChatSummary>,
    onForward: (fromChatId: Long, messageIds: List<Long>, toChatId: Long) -> Unit,
    onLink: (TextLink) -> Unit,
    onOpenAsChat: (Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by conversation.state.collectAsState()
    val files by LocalFiles.current
    val onDownload = LocalDownload.current
    val boxes = remember(state.messages) { savedBoxes(state.messages) }
    val loading = boxes.isEmpty() && !state.openReady

    // Quanti sono in tutto: Telegram lo dice senza caricarli. Si richiede dopo un salvataggio o un'eliminazione.
    var refresh by remember { mutableIntStateOf(0) }
    var total by rememberSaveable { mutableStateOf<Int?>(null) }
    val newest = state.messages.firstOrNull()?.id
    LaunchedEffect(newest, refresh) {
        runCatching { telegram.messageCount(conversation.chatId) }.onSuccess { if (it >= 0) total = it }
    }
    val count = if (state.reachedStart) state.messages.size else total?.let { maxOf(it, state.messages.size) }

    var writing by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    // I box per cui si aspetta la conferma di eliminazione.
    var confirm by remember { mutableStateOf<List<SavedBox>?>(null) }
    var openKey by remember { mutableStateOf<Long?>(null) }
    var forwarding by remember { mutableStateOf<List<Long>?>(null) }
    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }

    val listState = if (loading) remember { LazyListState() } else rememberLazyListState()
    val nearEnd by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 10
        }
    }
    LaunchedEffect(nearEnd, state.messages.size, state.openReady) {
        if (nearEnd && state.openReady && !state.reachedStart) conversation.loadOlder()
    }
    // Un appunto appena salvato si vede in cima.
    LaunchedEffect(newest) {
        if (state.messages.firstOrNull()?.sendState == SendState.Sending) listState.animateScrollToItem(0)
    }

    SectionColumn(insets, loading, listState) {
        item {
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.weight(1f)) {
                    when {
                        count == null || loading -> BigHeadline(tr(R.string.i_tuoi_appunti))
                        count == 0 -> BigHeadline(tr(R.string.nessun_messaggio_salvato))
                        count == 1 -> BigHeadline(tr(R.string.hai), tr(R.string.n1_messaggio), tr(R.string.salvato))
                        else -> BigHeadline(tr(R.string.hai), tr(R.string.messaggi, count), tr(R.string.salvati))
                    }
                }
                Box(
                    Modifier
                        .padding(end = 4.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(NtnTheme.colors.raised)
                        .clickable(role = Role.Button) { onOpenAsChat(conversation.chatId) }
                        .named(tr(R.string.apri_come_chat)),
                    contentAlignment = Alignment.Center,
                ) { ChatIcon() }
            }
        }
        if (loading) item { SavedNotice(tr(R.string.caricamento_dei_messaggi_salvati)) }
        if (selected.isEmpty()) {
            item {
                NtnButton(tr(R.string.scrivi_un_appunto), { writing = true }, Modifier.padding(top = 24.dp, bottom = 8.dp))
            }
        } else {
            stickyHeader {
                SelectionBar(
                    // Ferma in alto, resta sotto la barra di stato.
                    top = insets.calculateTopPadding() + 16.dp,
                    count = selected.size,
                    onDelete = { confirm = boxes.filter { it.key in selected } },
                    onCancel = { selected = emptySet() },
                )
            }
        }
        state.error?.let { error ->
            item { NtnText(error, NtnTheme.type.bodySmall, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = NtnTheme.colors.danger) }
        }
        if (boxes.isNotEmpty()) item { SectionLabel(tr(R.string.recenti)) }
        items(boxes, key = { it.key }) { box ->
            SavedCard(
                box,
                files,
                onDownload,
                Modifier.padding(bottom = 8.dp),
                selecting = selected.isNotEmpty(),
                selected = box.key in selected,
                onClick = {
                    if (selected.isNotEmpty()) {
                        selected = if (box.key in selected) selected - box.key else selected + box.key
                    } else {
                        openKey = box.key
                    }
                },
                onLongClick = { selected = selected + box.key },
                onSwipeDelete = { confirm = listOf(box) },
            )
        }
    }

    if (writing) {
        NoteDialog(
            onDismiss = { writing = false },
            onSave = { note ->
                writing = false
                val app = context.applicationContext as NtnGramApp
                // Fuori dalla pagina: preparare un video richiede un po', e intanto si può cambiare sezione.
                if (note.files.isEmpty()) MainScope().launch { sendNote(app, conversation, note) }
                else app.transfers.send { sendNote(app, conversation, note) }
            },
        )
    }

    // Se il messaggio non c'è più (eliminato da un altro dispositivo) il riquadro si chiude da solo.
    openKey?.let { key ->
        val box = boxes.firstOrNull { it.key == key }
        if (box == null) {
            LaunchedEffect(key) { openKey = null }
        } else {
            SavedBoxDialog(
                box,
                conversation,
                files,
                onDownload,
                onLink = onLink,
                onForward = { forwarding = box.ids },
                onDelete = { confirm = listOf(box) },
                onDismiss = { openKey = null },
            )
        }
    }

    forwarding?.let { ids ->
        val top by (context.applicationContext as NtnGramApp).forwarding.top.collectAsState()
        ForwardDialog(
            chats = forwardChats,
            top = top,
            topChatIds = telegram::topChatIds,
            onPick = { toChatId ->
                forwarding = null
                onForward(conversation.chatId, ids, toChatId)
            },
            onDismiss = { forwarding = null },
        )
    }

    confirm?.let { chosen ->
        val album = chosen.singleOrNull()?.album
        NtnDialog(
            title = when {
                album != null -> tr(R.string.eliminare_l_album, album.members.size)
                chosen.size == 1 -> tr(R.string.eliminare_l_appunto)
                else -> tr(R.string.eliminare_appunti, chosen.size)
            },
            text = tr(R.string.verranno_eliminati_dai_messaggi_salvati),
            buttons = listOf(
                DialogButton(tr(R.string.elimina), destructive = true) {
                    selected = emptySet()
                    scope.launch {
                        runCatching { telegram.deleteNotes(conversation.chatId, chosen.flatMap { it.ids }) }
                            .onFailure { Toast.makeText(context, it.message.orEmpty(), Toast.LENGTH_LONG).show() }
                        refresh++
                    }
                },
                DialogButton(tr(R.string.annulla)) {},
            ),
            onDismiss = { confirm = null },
        )
    }
}

@Composable
private fun SavedNotice(text: String) =
    NtnText(text, NtnTheme.type.body, Modifier.padding(start = 16.dp, top = 32.dp), color = NtnTheme.colors.textSecondary)

// La barra che compare, ferma in alto, quando si sono scelti degli appunti.
@Composable
private fun SelectionBar(top: Dp, count: Int, onDelete: () -> Unit, onCancel: () -> Unit) {
    val colors = NtnTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.background)
            .padding(top = top, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NtnText(
            if (count == 1) tr(R.string.n1_scelto) else tr(R.string.scelti, count),
            NtnTheme.type.body,
            Modifier
                .weight(1f)
                .padding(start = 16.dp),
        )
        Box(
            Modifier
                .clip(RoundedCornerShape(28.dp))
                .background(colors.surface)
                .clickable(role = Role.Button, onClick = onCancel)
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) { NtnText(tr(R.string.annulla), NtnTheme.type.body) }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(28.dp))
                .background(NothingRed)
                .clickable(role = Role.Button, onClick = onDelete)
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) { NtnText(tr(R.string.elimina), NtnTheme.type.body, color = Color.White) }
    }
}

// Un box: si trascina a sinistra per eliminarlo (con conferma), si tiene premuto per sceglierne più d'uno.
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SavedCard(
    box: SavedBox,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    modifier: Modifier,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSwipeDelete: () -> Unit,
) {
    val colors = NtnTheme.colors
    val shape = RoundedCornerShape(16.dp)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var width by remember { mutableIntStateOf(1) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val deleteSwipe by rememberUpdatedState(onSwipeDelete)
    val past = dragX / width < -0.4f
    LaunchedEffect(past) {
        if (past) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    fun settle() {
        scope.launch {
            animate(dragX, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = Spring.StiffnessLow)) { value, _ -> dragX = value }
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .clip(shape),
    ) {
        if (dragX < -0.5f) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(if (past) NothingRed else colors.raised)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                NtnText(tr(R.string.elimina), NtnTheme.type.body, color = if (past) Color.White else colors.text)
            }
        }
        Column(
            Modifier
                .offset { IntOffset(dragX.roundToInt(), 0) }
                .fillMaxWidth()
                .clip(shape)
                .background(if (selected) colors.raised else colors.surface)
                .then(if (selected) Modifier.border(1.5.dp, colors.text, shape) else Modifier)
                .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                })
                .then(
                    if (selecting) {
                        Modifier
                    } else {
                        Modifier.pointerInput(box.key) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    val delete = dragX / width < -0.4f
                                    settle()
                                    if (delete) deleteSwipe()
                                },
                                onDragCancel = { settle() },
                            ) { change, amount ->
                                change.consume()
                                dragX = (dragX + amount).coerceIn(-width.toFloat(), 0f)
                            }
                        }
                    },
                ),
        ) { CardContent(box, files, onDownload) }
    }
}

// Cosa si vede nel box chiuso: l'anteprima di foto e video, un riquadro per vocali e file, poi testo formattato,
// anteprima del link e ora.
@Composable
private fun CardContent(box: SavedBox, files: Map<Int, LocalFileState>, onDownload: (Int, Int) -> Unit) {
    val colors = NtnTheme.colors
    val message = box.message
    val media = message.media
    val visual = media != null && message.kind in Visual
    if (visual) {
        // Un album mostra le prime tre foto, con quante ne restano.
        Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val shown = box.members.take(3)
            shown.forEachIndexed { index, item ->
                val hidden = if (index == 2) box.members.size - shown.size else 0
                AlbumCell(item, files, onDownload, hidden, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        val tile: (@Composable () -> Unit)? = when {
            media == null || visual -> null
            message.kind == ContentKind.Voice -> {
                { CardTile { DotPlay(colors.text) } }
            }
            message.kind == ContentKind.Sticker -> {
                { StickerView(media, files, onDownload, Modifier.size(64.dp), moving = false) }
            }
            else -> {
                {
                    CardTile {
                        val extension = media.fileName.substringAfterLast('.', "").take(4).uppercase().ifEmpty { "FILE" }
                        NtnText(extension, NtnTheme.type.label.copy(fontSize = 11.sp, letterSpacing = 0.sp), maxLines = 1)
                    }
                }
            }
        }
        if (tile != null) {
            tile()
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            val text = when {
                visual -> boxText("", message)
                message.kind == ContentKind.Voice && media != null ->
                    boxText("${tr(R.string.messaggio_vocale)} · ${formatDuration(media.duration)}", message, "\n")
                message.kind == ContentKind.File && media != null ->
                    media.fileName.ifEmpty { "File" }.let { if (message.text == media.fileName) StyledText(it) else boxText(it, message, "\n") }
                else -> boxText(message.kind.label().orEmpty(), message, " · ").let { if (it.text.isBlank()) StyledText(tr(R.string.messaggio)) else it }
            }
            if (text.text.isNotBlank()) {
                BasicText(
                    remember(text, colors.text) {
                        styledText(text.text, emptyList(), text.styles, colors.text, emptySet(), {}, {}, interactive = false)
                    },
                    style = NtnTheme.type.body.copy(color = colors.text),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    inlineContent = customEmojiContent(text.styles, colors.text, NtnTheme.type.body.fontSize),
                )
                Spacer(Modifier.height(6.dp))
            }
            boxPreview(message)?.let { preview ->
                BoxLinkPreview(preview, files, onDownload, Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(6.dp))
            }
            val failed = box.members.any { it.sendState == SendState.Failed }
            val sending = box.members.any { it.sendState == SendState.Sending }
            NtnText(
                when {
                    failed -> tr(R.string.non_inviato)
                    sending -> tr(R.string.salvataggio)
                    else -> formatListTime(message.date)
                },
                NtnTheme.type.bodySmall.copy(fontSize = 12.sp),
                color = if (failed) colors.danger else colors.textSecondary,
            )
        }
    }
}

// Il testo del box chiuso con la sua formattazione, dopo un'eventuale etichetta ("Messaggio vocale · 0:48").
// I link sono solo sottolineati: il tocco apre il box, non il sito.
internal fun boxText(label: String, message: MessageItem, separator: String = ""): StyledText {
    if (message.text.isBlank()) return StyledText(label)
    val before = if (label.isEmpty()) "" else label + separator
    val links = message.links.filterNot { it.underSpoiler(message.styles) }.map { TextStyleSpan(it.start, it.end, StyleKind.Underline) }
    return StyledText(
        before + message.text,
        (message.styles + links).map { it.copy(start = it.start + before.length, end = it.end + before.length) },
    )
}

// L'anteprima da mostrare nel box chiuso. Se il link è sotto uno spoiler resta nascosta: direbbe cosa c'è sotto.
internal fun boxPreview(message: MessageItem): LinkPreviewInfo? = message.preview?.takeIf { preview ->
    (preview.title.isNotBlank() || preview.description.isNotBlank() || preview.photo != null) &&
        message.links.none { it.kind == LinkKind.Url && it.underSpoiler(message.styles) }
}

private fun TextLink.underSpoiler(styles: List<TextStyleSpan>): Boolean =
    styles.any { it.kind == StyleKind.Spoiler && it.start < end && it.end > start }

// Il nome del sito, oppure il suo indirizzo se Telegram non lo manda.
internal fun siteLabel(preview: LinkPreviewInfo): String =
    preview.siteName.ifBlank { webUri(preview.url).substringAfter("://").substringBefore('/').removePrefix("www.") }

// L'anteprima compatta di un link: foto piccola di lato, sito e titolo. Non si tocca da sola: apre il box.
@Composable
private fun BoxLinkPreview(preview: LinkPreviewInfo, files: Map<Int, LocalFileState>, onDownload: (Int, Int) -> Unit, modifier: Modifier) {
    val colors = NtnTheme.colors
    val photo = preview.photo
    Row(
        modifier
            .fillMaxWidth()
            .background(colors.quote, RoundedCornerShape(12.dp))
            .padding(horizontal = if (photo != null) 8.dp else 12.dp, vertical = if (photo != null) 8.dp else 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (photo != null) {
            val image = rememberImage(previewPath(ContentKind.Photo, photo, files, false, onDownload), photo.miniThumbnail, 256)
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(colors.raised)) {
                if (image != null) Image(image, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            NtnText(siteLabel(preview).uppercase(), NtnTheme.type.label.copy(fontSize = 11.sp), maxLines = 1)
            val title = preview.title.ifBlank { preview.description }
            if (title.isNotBlank()) NtnText(title, NtnTheme.type.body.copy(fontSize = 15.sp, lineHeight = 20.sp), maxLines = 2)
        }
    }
}

@Composable
private fun CardTile(content: @Composable () -> Unit) {
    Box(
        Modifier.size(48.dp).background(NtnTheme.colors.raised, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) { content() }
}

// Il messaggio aperto da solo, in un riquadro sopra la pagina: tutto il contenuto e, sotto, cosa se ne può fare.
@Composable
private fun SavedBoxDialog(
    box: SavedBox,
    conversation: Conversation,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    onLink: (TextLink) -> Unit,
    onForward: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    val scope = rememberCoroutineScope()
    val message = box.message
    val media = message.media
    val sent = box.members.all { it.sendState == SendState.Sent }
    // Foto, video e GIF: quelli che si salvano nella Galleria.
    val pictures = box.members.filter { it.media != null && it.kind in Visual }

    var viewing by remember { mutableStateOf<OpenedMedia?>(null) }
    var openAlbum by remember { mutableStateOf<Int?>(null) }
    // Chiesti mentre il file non era ancora sul telefono: partono appena è pronto.
    var openWhenReady by remember { mutableStateOf(false) }
    var saveWhenReady by remember { mutableStateOf(false) }

    val canForward by produceState(true, box.key, sent) {
        if (sent) value = runCatching { conversation.actions(message.id, box.ids).canForward }.getOrDefault(true)
    }
    val canSave by produceState(true, box.key, sent) {
        if (sent) value = runCatching { box.ids.all { conversation.canSave(it) } }.getOrDefault(true)
    }

    val shown = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(100)) }
    // Prima il riquadro svanisce, poi parte l'azione scelta.
    fun close(then: () -> Unit = {}) {
        if (closing) return
        closing = true
        scope.launch {
            shown.animateTo(0f, tween(90))
            onDismiss()
            then()
        }
    }

    fun openElsewhere(path: String) {
        if (!openFile(context, path, media?.mimeType.orEmpty())) {
            Toast.makeText(context, tr(R.string.nessuna_app_apre), Toast.LENGTH_LONG).show()
        }
    }
    var reading by rememberSaveable(message.id) { mutableStateOf(false) }
    fun open() {
        if (media == null) return
        val viewer = viewerFor(message.kind, media)
        val path = files[media.fileId]?.path
        when {
            viewer != null -> viewing = OpenedMedia(message.id, message.kind, media, viewer)
            path != null -> openElsewhere(path)
            else -> {
                onDownload(media.fileId, USER_DOWNLOAD)
                openWhenReady = true
            }
        }
    }
    LaunchedEffect(files, openWhenReady) {
        val path = media?.let { files[it.fileId]?.path }
        if (openWhenReady && path != null) {
            openWhenReady = false
            openElsewhere(path)
        }
    }

    val saver = (context.applicationContext as NtnGramApp).mediaSaver
    val saves by saver.states.collectAsState()
    val fileSaver = (context.applicationContext as NtnGramApp).fileSaver
    val savingFiles by fileSaver.saving.collectAsState()
    val paths = pictures.map { files[it.media!!.fileId]?.path }
    LaunchedEffect(paths, saveWhenReady) {
        if (saveWhenReady && paths.none { it == null }) {
            saveWhenReady = false
            pictures.forEachIndexed { index, item -> saver.save(paths[index]!!, item.kind, item.media!!) }
        }
    }
    val saveStates = paths.map { saves[it] }
    val saveLabel = when {
        saveWhenReady || saveStates.any { it is SaveState.Working } -> tr(R.string.salvataggio)
        saveStates.any { it == SaveState.Failed } -> tr(R.string.riprova)
        saveStates.isNotEmpty() && saveStates.all { it == SaveState.Done } -> tr(R.string.salvato_2)
        else -> tr(R.string.salva)
    }

    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .graphicsLayer { alpha = shown.value }
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 16.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(colors.menu)
                .padding(16.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                NtnText("${formatDayTitle(message.date)} · ${formatHour(message.date)}", type.label, Modifier.weight(1f), color = colors.textSecondary, maxLines = 1)
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { close() }.named(tr(R.string.chiudi)),
                    contentAlignment = Alignment.Center,
                ) { CloseIcon() }
            }
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().clip(RoundedCornerShape(20.dp)).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (message.forwarded) {
                    NtnText(
                        message.forwardedFrom?.let { tr(R.string.inoltrato_da, it) } ?: tr(R.string.inoltrato),
                        type.bodySmall,
                        Modifier.padding(horizontal = 8.dp),
                        color = colors.textSecondary,
                    )
                }
                val label = message.kind.label().takeIf { message.article == null }
                when {
                    box.album != null -> AlbumGrid(box.members, files, onDownload, onOpen = { openAlbum = it }, edge = false, modifier = Modifier.fillMaxWidth())
                    media != null && message.kind == ContentKind.Voice -> BoxPanel {
                        val player = LocalVoicePlayer.current
                        VoiceBubble(
                            media,
                            files,
                            player,
                            mine = false,
                            onPlay = { path ->
                                val about = VoiceInfo(conversation.chatId, message.id, tr(R.string.messaggi_salvati), null, queue = false)
                                if (!player.toggle(media.fileId, path, about)) {
                                    Toast.makeText(context, tr(R.string.il_telefono_non_riesce_a), Toast.LENGTH_LONG).show()
                                }
                            },
                            onDownload = onDownload,
                        )
                    }
                    message.videoNote != null ->
                        Box(Modifier.align(Alignment.CenterHorizontally)) { NoteBubble(message.videoNote!!, files, onDownload, onStarted = {}) }
                    media != null && message.kind == ContentKind.Sticker ->
                        StickerView(media, files, onDownload, Modifier.size(168.dp).align(Alignment.CenterHorizontally), moving = true)
                    media != null && message.kind in Visual ->
                        MediaPreview(message.kind, media, files, onDownload, onClick = ::open, downloadButton = true, fill = true)
                    media != null -> {
                        BoxPanel { FileRow(media, files, mine = false, onDownload = onDownload, onClick = ::open) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BoxAction(tr(R.string.apri), onClick = ::open)
                            if (canSave && sent && goesToDownloads(message.kind, media)) {
                                BoxAction(tr(if (fileSaver.key(media) in savingFiles) R.string.salvataggio else R.string.salva)) { fileSaver.save(media) }
                            }
                        }
                    }
                    label != null -> NtnText(label.uppercase(), type.label, Modifier.padding(horizontal = 8.dp), color = colors.textSecondary)
                }
                // Il nome del file è già nella sua riga, e il testo di uno sticker è la sua emoji.
                val article = message.article?.takeIf { !it.short }
                if (article != null) {
                    ArticleCard(article, colors.text, colors.textSecondary, colors.dialogButton, files, onDownload, Modifier.padding(horizontal = 8.dp)) { reading = true }
                }
                val body = if (article != null || message.kind == ContentKind.Sticker || message.kind == ContentKind.File && message.text == media?.fileName) "" else message.text
                if (body.isNotBlank()) {
                    var revealed by remember(message.id) { mutableStateOf(emptySet<Int>()) }
                    BasicText(
                        styledText(body, message.links, message.styles, colors.text, revealed, { revealed = revealed + it }, { link -> close { onLink(link) } }),
                        Modifier.padding(horizontal = 8.dp),
                        style = type.body.copy(fontSize = 17.sp, lineHeight = 25.sp, color = colors.text),
                        inlineContent = customEmojiContent(message.styles, colors.text, 17.sp, moving = true),
                    )
                }
                message.preview?.let { preview ->
                    LinkPreviewCard(preview, mine = false, files, onDownload, onOpen = { close { onLink(TextLink(0, 0, LinkKind.Url, preview.url)) } })
                }
            }
            Spacer(Modifier.height(20.dp))
            val retry = box.members.filter { it.canRetry }.map { it.id }
            if (retry.isNotEmpty()) {
                Row(Modifier.padding(bottom = 8.dp)) { BoxAction(tr(R.string.riprova)) { close { conversation.resend(retry) } } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pictures.isNotEmpty()) {
                    if (canSave && sent) {
                        BoxAction(saveLabel) {
                            pictures.forEachIndexed { index, item -> if (paths[index] == null) onDownload(item.media!!.fileId, USER_DOWNLOAD) }
                            saveWhenReady = true
                        }
                    }
                } else if (message.text.isNotBlank() && message.kind == ContentKind.Text) {
                    BoxAction(tr(R.string.copia)) {
                        val clip = ClipData.newPlainText(tr(R.string.messaggio), message.text)
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
                        close()
                    }
                }
                if (canForward && sent) BoxAction(tr(R.string.inoltra)) { close(onForward) }
                BoxAction(tr(R.string.elimina), color = colors.danger) { close(onDelete) }
            }
        }
    }

    val opened = message.article
    if (reading && opened != null) {
        ArticleDialog(onClose = { reading = false }) {
            ArticlePage(
                message.id, opened, tr(R.string.messaggi_salvati), message.date, files, onDownload,
                load = { conversation.fullArticle(message.id) },
                canSave = conversation::canSave,
                onLink = { link ->
                    if (link.staysOnPage()) onLink(link) else {
                        reading = false
                        close { onLink(link) }
                    }
                },
                onBack = { reading = false },
            )
        }
    }
    openAlbum?.let { start ->
        AlbumViewer(
            box.members.toShared(), start, files, onDownload,
            canSave = conversation::canSave,
            onClose = { openAlbum = null },
        )
    }
    viewing?.let { MediaViewer(it, files, onDownload, canSave = conversation::canSave, onClose = { viewing = null }) }
}

// Il riquadro interno di vocali e file.
@Composable
private fun BoxPanel(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().background(NtnTheme.colors.dialogButton, RoundedCornerShape(24.dp)).padding(16.dp)) { content() }
}

@Composable
private fun RowScope.BoxAction(label: String, color: Color = NtnTheme.colors.text, onClick: () -> Unit) {
    Box(
        Modifier
            .weight(1f)
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(NtnTheme.colors.dialogButton)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) { NtnText(label, NtnTheme.type.body, color = color, maxLines = 1) }
}

// Le didascalie di Telegram arrivano a 1024 caratteri: un testo più lungo parte come messaggio a sé.
private const val CAPTION_MAX = 1024

// Salva un appunto con i suoi allegati. Falso se qualche file non si è potuto leggere.
private suspend fun sendNote(context: Context, conversation: Conversation, note: NewNote): Boolean {
    val attached = note.files.isNotEmpty() || note.voice != null
    val apart = attached && note.text.text.length > CAPTION_MAX
    val caption = if (apart) StyledText("") else note.text
    var complete = true
    var captionSent = !apart
    when {
        note.voice != null -> note.voice.let { conversation.sendVoiceNote(it.path, it.duration, it.waveform, caption = caption) }
        note.files.isNotEmpty() -> {
            val count = sendFiles(context, conversation, note.files, caption, asAlbum = true, original = false)
            complete = count == note.files.size
            // Nessun file leggibile: il testo non va perso.
            if (count == 0) captionSent = false
        }
        else -> captionSent = false
    }
    if (!captionSent && note.text.text.isNotBlank()) conversation.send(note.text)
    return complete
}
