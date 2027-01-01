package it.ntngram.app

import androidx.compose.runtime.mutableStateMapOf
import it.ntngram.app.designsystem.ClockIcon
import it.ntngram.app.tdlib.SecretState
import it.ntngram.app.designsystem.PinIcon
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import it.ntngram.app.designsystem.bounce
import androidx.activity.compose.BackHandler
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.TransferableContent
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.rotate
import it.ntngram.app.tdlib.BotButton
import it.ntngram.app.tdlib.BotButtonKind
import it.ntngram.app.tdlib.BotKeyboard
import it.ntngram.app.designsystem.KeyboardIcon
import it.ntngram.app.designsystem.ChevronIcon
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.CheckIcon
import it.ntngram.app.designsystem.CloseIcon
import it.ntngram.app.designsystem.DialogButton
import it.ntngram.app.designsystem.DownIcon
import it.ntngram.app.designsystem.LockIcon
import it.ntngram.app.designsystem.MenuItem
import it.ntngram.app.designsystem.FilmIcon
import it.ntngram.app.designsystem.MicIcon
import it.ntngram.app.designsystem.MoreIcon
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import it.ntngram.app.designsystem.DarkColors
import it.ntngram.app.designsystem.named
import it.ntngram.app.designsystem.NothingRed
import it.ntngram.app.designsystem.NtnDialog
import it.ntngram.app.designsystem.NtnMenu
import it.ntngram.app.designsystem.NtnReactionBar
import it.ntngram.app.designsystem.emojiInColor
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.PlusIcon
import it.ntngram.app.designsystem.ReplyIcon
import it.ntngram.app.designsystem.SendIcon
import it.ntngram.app.tdlib.Ad
import it.ntngram.app.tdlib.AdRef
import it.ntngram.app.tdlib.ChatKind
import it.ntngram.app.tdlib.ChatSummary
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.Conversation
import it.ntngram.app.tdlib.ConversationState
import it.ntngram.app.tdlib.Diag
import it.ntngram.app.tdlib.LinkKind
import it.ntngram.app.tdlib.LinkPreviewInfo
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.Media
import it.ntngram.app.tdlib.MentionCandidate
import it.ntngram.app.tdlib.MessageActions
import it.ntngram.app.tdlib.MessageItem
import it.ntngram.app.tdlib.Presence
import it.ntngram.app.tdlib.ReactionItem
import it.ntngram.app.tdlib.ReadInfo
import it.ntngram.app.tdlib.SEND_NORMAL
import it.ntngram.app.tdlib.SEND_ONCE
import it.ntngram.app.tdlib.SendState
import it.ntngram.app.tdlib.TelegramException
import it.ntngram.app.tdlib.TextLink
import it.ntngram.app.tdlib.StickerItem
import it.ntngram.app.tdlib.StyledText
import it.ntngram.app.tdlib.TypingAction
import it.ntngram.app.tdlib.Viewer
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Di questi si può cambiare il testo o la didascalia; di foto e video anche il file.
private val Editable = setOf(
    ContentKind.Text, ContentKind.Photo, ContentKind.Video, ContentKind.Gif,
    ContentKind.File, ContentKind.Audio, ContentKind.Voice,
)

private val Big = 18.dp
private val Small = 4.dp

// Quanto si tiene premuto il pulsante prima che parta la registrazione: sotto, è un tocco.
private const val HOLD_MS = 220L

// Cosa fa la barra di scrittura: nuovo messaggio, risposta o modifica.
private sealed interface ComposerMode {
    data object New : ComposerMode
    data class Reply(val message: MessageItem) : ComposerMode
    data class Edit(val message: MessageItem) : ComposerMode
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConversationScreen(
    conversation: Conversation,
    files: Map<Int, LocalFileState>,
    onDownload: (fileId: Int, priority: Int) -> Unit,
    muted: Boolean,
    inTopic: Boolean,
    onMute: (Int) -> Unit,
    onOpenProfile: () -> Unit,
    // Nome o foto toccati in un gruppo: chi ha scritto e il messaggio a cui tornare, 0 se si era già in fondo.
    onOpenSender: (senderKey: Long, backTo: Long) -> Unit,
    onSearch: () -> Unit,
    onLink: (TextLink) -> Unit,
    // Per «Inoltra»: le chat tra cui scegliere, quelle più usate secondo Telegram, e cosa fare alla scelta.
    forwardChats: List<ChatSummary>,
    forwardTopChats: suspend () -> List<Long>,
    onForward: (messageIds: List<Long>, toChatId: Long) -> Unit,
    onBack: () -> Unit,
) {
    val state by conversation.state.collectAsState()
    val pinned by conversation.pinned.state.collectAsState()
    var showPinned by rememberSaveable { mutableStateOf(false) }
    // Il messaggio con l'articolo aperto a tutto schermo, 0 se non ce n'è.
    var articleId by rememberSaveable { mutableStateOf(0L) }
    // Il messaggio che si sta per fissare: finché c'è, la finestra è aperta.
    var pinning by remember { mutableStateOf<Long?>(null) }
    CommitPin(conversation.pinned, pinned.waiting)
    val colors = NtnTheme.colors
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    // Rientrando nella chat si ritrova il testo scritto e non inviato.
    val drafts = (context.applicationContext as NtnGramApp).drafts
    val field = remember { MessageField(drafts.get(conversation.chatId, conversation.topicId)) }
    var text by field
    var mode by remember { mutableStateOf<ComposerMode>(ComposerMode.New) }
    // Mentre si modifica un messaggio la bozza resta quella di prima, e torna quando si finisce.
    fun saveDraft() {
        if (mode !is ComposerMode.Edit) drafts.set(conversation.chatId, conversation.topicId, field.styled)
    }
    // La foto o il video da mettere al posto di quello di un messaggio che si sta modificando.
    var replacement by remember { mutableStateOf<Pair<Long, Uri>?>(null) }
    var replacing by remember { mutableStateOf(0L) }
    val pickReplacement = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) replacement = replacing to uri
    }
    fun leaveEdit() {
        replacement = null
        if (mode is ComposerMode.Edit) field.styled = drafts.get(conversation.chatId, conversation.topicId)
        mode = ComposerMode.New
    }
    fun replyTo(message: MessageItem) {
        leaveEdit()
        mode = ComposerMode.Reply(message)
    }
    LaunchedEffect(field.styled, mode) {
        if (text.isNotEmpty()) delay(400)
        saveDraft()
    }
    DisposableEffect(Unit) { onDispose { saveDraft() } }
    var menu by remember { mutableStateOf<Pair<MessageItem, MessageActions>?>(null) }
    var deleting by remember { mutableStateOf<Pair<MessageItem, MessageActions>?>(null) }
    // I messaggi scelti per inoltrarli, copiarli o eliminarli insieme: finché ce n'è uno si sta selezionando.
    var selected by remember(conversation) { mutableStateOf(emptyMap<Long, MessageItem>()) }
    val selecting = selected.isNotEmpty()
    // Cosa Telegram permette di fare con ognuno.
    val properties = remember(conversation) { mutableStateMapOf<Long, MessageActions>() }
    var deletingSelection by remember { mutableStateOf<Pair<List<Long>, SelectionActions>?>(null) }
    // Il messaggio per cui si sceglie una reazione, con le emoji permesse.
    var reacting by remember { mutableStateOf<Pair<MessageItem, List<String>>?>(null) }
    // La foto, il video o la GIF aperti a tutto schermo.
    var viewing by remember { mutableStateOf<OpenedMedia?>(null) }
    // La foto o il video che si autodistrugge aperto adesso.
    var viewingSecret by remember { mutableStateOf<MessageItem?>(null) }
    // Il pacchetto dello sticker toccato.
    var openPack by remember { mutableStateOf<Long?>(null) }
    // I messaggi che si stanno inoltrando: finché ci sono, la finestra "Inoltra a…" è aperta.
    var forwarding by remember { mutableStateOf<List<Long>?>(null) }
    // La galleria aperta a schermo intero: l'album e la foto da cui si parte.
    var openAlbum by remember { mutableStateOf<Pair<AlbumGroup, Int>?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    // Chi ha letto un mio messaggio: titolo e testo della finestra.
    var readInfo by remember { mutableStateOf<Pair<String, String>?>(null) }
    // Documenti chiesti mentre non erano ancora scaricati: si aprono appena pronti.
    var pendingOpen by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }

    // Il lettore è dell'app, non della chat: uscendo il vocale continua e resta la barra in alto.
    val player = LocalVoicePlayer.current
    val recorder = remember { VoiceRecorder(context) }
    val notes = remember { NoteRecorder(context) }
    val recording = recorder.recording || notes.recording
    // Il pulsante registra un videomessaggio invece di un vocale: si cambia con un tocco.
    var filming by rememberSaveable { mutableStateOf(false) }
    // Il vocale o il videomessaggio che si sta registrando si aprirà una volta sola: solo con una persona, non con i bot.
    val canExpire = state.kind == ChatKind.Private && state.bot == null && state.secret == null
    var once by remember { mutableStateOf(false) }
    // Un avviso breve sul pulsante di registrazione, che sparisce da solo.
    var hint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(hint) {
        if (hint != null) {
            delay(2500)
            hint = null
        }
    }
    KeepScreenOn(recording)
    SecureScreen(state.protectedContent)
    DisposableEffect(Unit) {
        onDispose {
            recorder.stop(cancel = true)
            notes.stop(cancel = true) {}
        }
    }
    LaunchedEffect(recording) {
        while (recording) {
            recorder.sample()
            notes.sample()
            delay(100)
        }
        once = false
    }
    // In secondo piano Android toglie la fotocamera: il videomessaggio si ferma e aspetta che si scelga cosa farne.
    val owner = remember(context) { context.lifecycleOwner() }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) notes.halt() }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    val askMicrophone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notice = if (granted) {
            tr(R.string.ora_tieni_premuto_il_microfono)
        } else {
            tr(R.string.senza_il_permesso_del_microfono)
        }
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        notice = tr(if (granted.values.all { it }) R.string.ora_tieni_premuto_la_videocamera else R.string.senza_il_permesso_della_fotocamera)
    }

    fun startFilming(): Boolean {
        val wanted = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            .filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) {
            askCamera.launch(wanted.toTypedArray())
            return false
        }
        player.stop()
        notice = null
        val started = notes.start { notice = tr(R.string.fotocamera_non_disponibile) }
        if (started) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        return started
    }

    fun startRecording(): Boolean {
        hint = null
        if (filming) return startFilming()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            askMicrophone.launch(Manifest.permission.RECORD_AUDIO)
            return false
        }
        player.stop()
        notice = null
        val started = recorder.start()
        if (started) haptics.performHapticFeedback(HapticFeedbackType.LongPress) else notice = tr(R.string.non_riesco_ad_avviare_la)
        return started
    }

    fun stopRecording(cancel: Boolean) {
        val timer = if (once && canExpire) SEND_ONCE else SEND_NORMAL
        val replyId = (mode as? ComposerMode.Reply)?.message?.id
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (notes.recording) {
            notes.stop(cancel) { note ->
                if (note != null) {
                    conversation.sendVideoNote(note.path, note.side, note.duration, note.thumbnail, note.thumbnailSide, replyId, timer)
                    mode = ComposerMode.New
                } else if (!cancel) {
                    notice = tr(R.string.registrazione_troppo_breve)
                }
            }
            return
        }
        val voice = recorder.stop(cancel)
        if (voice != null) {
            conversation.sendVoiceNote(voice.path, voice.duration, voice.waveform, replyId, timer = timer)
            mode = ComposerMode.New
        } else if (!cancel) {
            notice = tr(R.string.tieni_premuto_il_microfono_per)
        }
    }

    fun open(path: String, mimeType: String) {
        if (!openFile(context, path, mimeType)) notice = tr(R.string.nessuna_app_apre)
    }

    fun openMedia(message: MessageItem, media: Media) {
        if (message.kind == ContentKind.Sticker) {
            if (media.stickerSetId != 0L) openPack = media.stickerSetId
            return
        }
        viewerFor(message.kind, media)?.let {
            viewing = OpenedMedia(message.id, message.kind, media, it)
            return
        }
        val path = files[media.fileId]?.path
        if (path != null) {
            open(path, media.mimeType)
        } else {
            onDownload(media.fileId, USER_DOWNLOAD)
            pendingOpen = pendingOpen + (media.fileId to media.mimeType)
        }
    }

    LaunchedEffect(files, pendingOpen) {
        val ready = pendingOpen.filterKeys { files[it]?.path != null }
        if (ready.isNotEmpty()) {
            pendingOpen = pendingOpen - ready.keys
            ready.forEach { (id, mime) -> open(files.getValue(id).path!!, mime) }
        }
    }

    // I file scelti che aspettano nell'anteprima di invio (foto e video, oppure documenti), fino a 10.
    val outgoing = remember { mutableStateListOf<OutgoingFile>() }
    fun addOutgoing(uris: List<Uri>, document: Boolean) {
        val room = ALBUM_MAX - outgoing.size
        uris.take(room.coerceAtLeast(0)).forEach { uri -> if (outgoing.none { it.uri == uri }) outgoing.add(OutgoingFile(uri, document)) }
        if (uris.size > room) notice = tr(R.string.massimo_10)
    }
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(ALBUM_MAX)) { uris ->
        addOutgoing(uris, document = false)
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        addOutgoing(uris, document = true)
    }
    // Invia ciò che sta nell'anteprima (vedi sendFiles).
    fun sendOutgoing(items: List<OutgoingFile>, caption: StyledText, asAlbum: Boolean, original: Boolean, timer: Int = SEND_NORMAL) {
        val replyId = (mode as? ComposerMode.Reply)?.message?.id
        text = ""
        mode = ComposerMode.New
        val app = context.applicationContext as NtnGramApp
        app.transfers.send { sendFiles(app, conversation, items, caption, asAlbum, original, replyId, timer) == items.size }
    }
    var pickingGif by remember { mutableStateOf(false) }
    var pickingSticker by remember { mutableStateOf(false) }
    // Un'immagine incollata che aspetta di essere inviata, con l'eventuale didascalia scritta sotto.
    var pendingImage by remember { mutableStateOf<Uri?>(null) }
    // Testo o immagine condivisi da un'altra app con questa chat come destinazione: arrivano nella barra di scrittura.
    if (outgoing.isNotEmpty()) {
        SendPreview(
            items = outgoing,
            initialCaption = field.styled,
            // Foto e video a tempo: solo con una persona, non con i bot.
            canTime = canExpire,
            onClose = { outgoing.clear() },
            onAdd = {
                if (outgoing.first().document) pickFile.launch(arrayOf("*/*"))
                else pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
            onSend = { items, caption, asAlbum, original, timer ->
                outgoing.clear()
                sendOutgoing(items, caption, asAlbum, original, timer)
            },
        )
    }
    val share by ShareRequest.payload.collectAsState()
    val shareTarget by ShareRequest.target.collectAsState()
    LaunchedEffect(share, shareTarget) {
        val payload = share ?: return@LaunchedEffect
        if (shareTarget != conversation.chatId) return@LaunchedEffect
        ShareRequest.clear()
        payload.text?.takeIf { it.isNotBlank() }?.let { shared -> if (text.isBlank()) text = shared else field.replaceEnd(0, "\n" + shared) }
        payload.image?.let { uri -> pendingImage = withContext(Dispatchers.IO) { copyPastedImage(context, uri) } }
    }
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    val clipboardHasImage = clipboard?.hasPrimaryClip() == true && clipboard.primaryClipDescription?.hasMimeType("image/*") == true
    val attachItems = listOfNotNull(
        MenuItem(tr(R.string.foto_o_video)) {
            pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        },
        MenuItem("GIF") { pickingGif = true },
        MenuItem("Sticker") {
            focus.clearFocus()
            pickingSticker = true
        },
        MenuItem(tr(R.string.file)) { pickFile.launch(arrayOf("*/*")) },
        if (clipboardHasImage) {
            MenuItem(tr(R.string.incolla_immagine)) {
                clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri?.let { uri ->
                    scope.launch { pendingImage = withContext(Dispatchers.IO) { copyPastedImage(context, uri) } }
                }
            }
        } else {
            null
        },
    )

    // Un album si elimina e si inoltra tutto insieme, non solo la foto con la didascalia.
    fun withAlbum(message: MessageItem): List<MessageItem> =
        groupAlbums(state.messages)[message.id]?.members ?: listOf(message)

    fun selectable(message: MessageItem) = withAlbum(message).filter { it.sendState == SendState.Sent }

    fun endSelection() {
        selected = emptyMap()
        notice = null
    }

    fun toggleSelection(message: MessageItem) {
        val next = selected.toggled(selectable(message))
        if (next == null) {
            notice = tr(R.string.massimo_messaggi, SELECTION_MAX)
        } else {
            selected = next
            notice = null
        }
    }

    fun openMenu(message: MessageItem) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            try {
                menu = message to conversation.actions(message.id, withAlbum(message).map { it.id })
            } catch (e: TelegramException) {
                // Messaggio non ancora inviato o appena eliminato: niente menu.
            }
        }
    }

    fun menuItems(message: MessageItem, actions: MessageActions) = buildList {
        if (actions.canReply) add(MenuItem(tr(R.string.rispondi)) { replyTo(message) })
        if (message.sendState == SendState.Sent && state.kind != ChatKind.Saved && state.secret == null) {
            add(MenuItem(tr(R.string.reagisci)) {
                Diag.log("Reazioni: toccata la voce Reagisci su un messaggio di ${conversation.chatId}")
                scope.launch {
                    val emojis = try {
                        conversation.availableReactions(message.id)
                    } catch (e: Exception) {
                        Diag.log("Reazioni: errore ${e.javaClass.simpleName}")
                        emptyList()
                    }
                    // Se Telegram non risponde si offrono le reazioni più usate.
                    reacting = message to emojis.ifEmpty { listOf("👍", "❤", "😂", "😮", "😢", "🙏", "👀") }
                    Diag.log("Reazioni: pannello con ${reacting?.second?.size ?: 0} emoji")
                }
            })
        }
        if (actions.canCopy && message.text.isNotBlank() && message.kind != ContentKind.Sticker) add(MenuItem(tr(R.string.copia)) { copyToClipboard(context, message.text) })
        val url = message.links.firstOrNull { it.kind == LinkKind.Url }?.target ?: message.preview?.url
        if (actions.canCopy && url != null) add(MenuItem(tr(R.string.copia_link)) { copyToClipboard(context, url) })
        // canCopy è falso dove Telegram vieta di salvare e nelle chat segrete.
        if (actions.canCopy && message.sendState == SendState.Sent && goesToDownloads(message.kind, message.media)) {
            add(MenuItem(tr(R.string.salva)) { (context.applicationContext as NtnGramApp).fileSaver.save(message.media!!) })
        }
        if (actions.canForward && message.sendState == SendState.Sent) {
            add(MenuItem(tr(R.string.inoltra)) { forwarding = selectable(message).map { it.id } })
        }
        val choosable = actions.canForward || actions.canCopy || actions.canDeleteForSelf || actions.canDeleteForAll
        if (!recording && choosable && message.sendState == SendState.Sent) {
            add(MenuItem(tr(R.string.seleziona)) {
                reacting = null
                pickingSticker = false
                focus.clearFocus()
                toggleSelection(message)
            })
        }
        if (actions.canPin && message.sendState == SendState.Sent) {
            val members = withAlbum(message).map { it.id }
            val fixed = pinned.items.filter { it.id in members }
            if (fixed.isNotEmpty()) {
                add(MenuItem(tr(R.string.togli_dai_fissati)) { fixed.forEach { conversation.pinned.unpin(it.id) } })
            } else {
                // Con sé stessi e nei canali non c'è niente da scegliere: nei canali Telegram non avvisa mai.
                add(MenuItem(tr(R.string.fissa)) {
                    if (state.kind == ChatKind.Group || state.kind == ChatKind.Private) pinning = message.id
                    else conversation.pinned.pin(message.id, notify = false, onlyForSelf = false)
                })
            }
        }
        if (actions.canEdit && message.secret == null && message.article == null && message.kind in Editable && message.sendState == SendState.Sent) {
            add(MenuItem(tr(R.string.modifica)) {
                saveDraft()
                pickingSticker = false
                replacement = null
                mode = ComposerMode.Edit(message)
                field.styled = conversation.editableText(message.id)
                    ?: StyledText(if (message.kind == ContentKind.Text) message.text else message.caption)
            })
        }
        // Sui propri messaggi la voce c'è sempre: se Telegram non dà l'informazione, lo dice con il motivo.
        val ownSent = message.outgoing && message.sendState == SendState.Sent &&
            state.kind != ChatKind.Saved && state.kind != ChatKind.Channel
        // In una chat segreta Telegram non dice quando: bastano le spunte.
        if (state.secret == null && (actions.canGetReadDate || actions.canGetViewers || ownSent)) {
            val voice = message.outgoing && message.kind == ContentKind.Voice
            val videoNote = message.outgoing && message.kind == ContentKind.VideoNote
            val menuLabel = when {
                voice && state.kind == ChatKind.Group -> tr(R.string.chi_l_ha_ascoltato)
                voice -> tr(R.string.letto_e_ascoltato)
                videoNote && state.kind == ChatKind.Group -> tr(R.string.chi_l_ha_visto)
                videoNote -> tr(R.string.letto_e_visto)
                else -> tr(R.string.chi_l_ha_letto)
            }
            add(MenuItem(menuLabel) {
                scope.launch {
                    readInfo = try {
                        // Per vocali e videomessaggi, nei gruppi Telegram elenca solo chi li ha aperti.
                        if ((voice || videoNote) && !actions.canGetReadDate && actions.canGetViewers) {
                            openersInfo(conversation.viewers(message.id), videoNote)
                        } else {
                            val read = when {
                                actions.canGetReadDate -> readDateInfo(conversation.readInfo(message.id), state.title)
                                actions.canGetViewers -> viewersInfo(conversation.viewers(message.id))
                                state.kind == ChatKind.Group ->
                                    tr(R.string.letto_da) to tr(R.string.telegram_da_l_elenco_solo)
                                else -> tr(R.string.letto) to tr(R.string.telegram_non_da_l_orario, state.title)
                            }
                            if (voice || videoNote) {
                                val opened = conversation.opened(message.id)
                                val line = when {
                                    videoNote && opened -> tr(R.string.visto_si)
                                    videoNote -> tr(R.string.visto_no)
                                    opened -> tr(R.string.ascoltato_si)
                                    else -> tr(R.string.ascoltato_no)
                                }
                                read.first to "${read.second}\n$line"
                            } else {
                                read
                            }
                        }
                    } catch (e: TelegramException) {
                        tr(R.string.lettura) to tr(R.string.telegram_non_da_questa_informazione)
                    }
                }
            })
        }
        if (actions.canDeleteForSelf || actions.canDeleteForAll) {
            add(MenuItem(tr(R.string.elimina), destructive = true) { deleting = message to actions })
        }
    }

    // Scrivendo @ in un gruppo compare l'elenco delle persone da menzionare.
    val mentionQuery = mentionQueryOf(text).takeIf { state.kind == ChatKind.Group && mode !is ComposerMode.Edit }
    var candidates by remember { mutableStateOf<List<MentionCandidate>>(emptyList()) }
    // Chi è stato scelto senza nome utente: serve per segnare la menzione nel messaggio.
    val pickedMentions = remember { mutableStateListOf<Pair<String, Long>>() }
    LaunchedEffect(mentionQuery) {
        if (mentionQuery == null) {
            candidates = emptyList()
            return@LaunchedEffect
        }
        delay(150)
        candidates = try {
            conversation.searchMentions(mentionQuery)
        } catch (e: Exception) {
            emptyList()
        }
    }

    // I bot: pulsanti sotto i messaggi, risposte pronte, comandi e "Avvia".
    val botActions = rememberBotActions(conversation, onLink)
    val botStart = state.bot?.start
    val commands = matchingCommands(state.bot?.commands.orEmpty(), commandQueryOf(text).takeIf { mode !is ComposerMode.Edit })
    val keyboard = state.keyboard?.takeIf { it.rows.isNotEmpty() && state.canSend }
    val keyboardOpen = keyboard != null && !WindowInsets.isImeVisible && !HiddenKeyboards.has(conversation.chatId, keyboard)
    val softKeyboard = LocalSoftwareKeyboardController.current
    // Quando arrivano risposte pronte nuove, prendono il posto della tastiera del telefono, se non si sta scrivendo.
    var knownKeyboard by remember(conversation) { mutableStateOf<Long?>(null) }
    LaunchedEffect(keyboard?.messageId, state.openReady) {
        if (!state.openReady) return@LaunchedEffect
        val id = keyboard?.messageId ?: 0L
        if (knownKeyboard != null && id != 0L && id != knownKeyboard && text.isEmpty()) {
            softKeyboard?.hide()
            focus.clearFocus()
        }
        knownKeyboard = id
    }
    // Il bot chiede di rispondere a un suo messaggio: la risposta è già pronta, e si può annullare.
    val asked = state.keyboard?.takeIf { it.rows.isEmpty() && state.canSend }
    val askedMessage = asked?.let { a -> state.messages.firstOrNull { it.id == a.messageId } }
    var answering by remember(conversation) { mutableStateOf<BotKeyboard?>(null) }
    LaunchedEffect(asked, askedMessage != null) {
        if (askedMessage != null && mode == ComposerMode.New) {
            mode = ComposerMode.Reply(askedMessage)
            answering = asked
        }
    }
    LaunchedEffect(mode) {
        if (mode == ComposerMode.New) {
            answering?.let(conversation::keyboardUsed)
            answering = null
        }
    }

    // Un messaggio eliminato nel frattempo esce dalla selezione.
    LaunchedEffect(state.messages) { selected = selected.stillThere(state.messages, state.reachedStart, state.reachedEnd) }
    LaunchedEffect(selected.keys) {
        if (selected.isEmpty()) {
            properties.clear()
            return@LaunchedEffect
        }
        selected.keys.filter { it !in properties }.forEach { id ->
            try {
                properties[id] = conversation.actions(id)
            } catch (e: TelegramException) {
                selected = selected - id
            }
        }
    }
    BackHandler(enabled = selecting) { endSelection() }

    forwarding?.let { ids ->
        val forwardSetting = (context.applicationContext as NtnGramApp).forwarding
        val forwardTop by forwardSetting.top.collectAsState()
        ForwardDialog(
            chats = forwardChats,
            top = forwardTop,
            topChatIds = forwardTopChats,
            onPick = { toChatId ->
                forwarding = null
                endSelection()
                onForward(ids, toChatId)
            },
            onDismiss = { forwarding = null },
        )
    }

    if (pickingGif) {
        GifPicker(
            load = { query -> if (query.isBlank()) conversation.savedGifs() else conversation.searchGifs(query) },
            files = files,
            onDownload = onDownload,
            onRemove = conversation::removeSavedGifs,
            onPick = { gif ->
                conversation.sendGif(gif, (mode as? ComposerMode.Reply)?.message?.id)
                mode = ComposerMode.New
                pickingGif = false
            },
            onDismiss = { pickingGif = false },
        )
    }

    fun sendSticker(item: StickerItem) {
        conversation.sendSticker(item, (mode as? ComposerMode.Reply)?.message?.id)
        if (mode is ComposerMode.Reply) mode = ComposerMode.New
    }

    fun submit() {
        val image = pendingImage
        if (image != null && mode !is ComposerMode.Edit) {
            pendingImage = null
            sendOutgoing(listOf(OutgoingFile(image, document = false)), field.styled, asAlbum = false, original = false)
            return
        }
        val body = field.styled.trimmed()
        val edited = (mode as? ComposerMode.Edit)?.message
        // Una didascalia si può anche togliere; un messaggio di testo non può restare vuoto.
        if (edited != null && edited.kind != ContentKind.Text) {
            val swap = replacement
            if (swap != null) {
                val (target, uri) = swap
                val caption = body.takeIf { target == edited.id }
                val app = context.applicationContext as NtnGramApp
                app.transfers.send { replaceMedia(app, conversation, target, uri, caption) }
                notice = tr(R.string.sto_caricando_il_nuovo_file)
            }
            val before = conversation.editableText(edited.id)?.trimmed() ?: StyledText(edited.caption.trim())
            if (body != before && swap?.first != edited.id) conversation.editCaption(edited.id, body)
            leaveEdit()
            return
        }
        if (body.text.isEmpty()) return
        val mentions = pickedMentions.filter { it.first in body.text }
        when (val m = mode) {
            ComposerMode.New -> conversation.send(body, mentions = mentions)
            is ComposerMode.Reply -> conversation.send(body, replyToId = m.message.id, mentions = mentions)
            is ComposerMode.Edit -> {
                conversation.edit(m.message.id, body)
                leaveEdit()
                return
            }
        }
        pickedMentions.clear()
        mode = ComposerMode.New
        text = ""
    }

    // Gli annunci di Telegram: nei canali stanno nella lista tra un messaggio e l'altro, senza farne parte; nelle
    // chat con un bot in una barra in alto. L'ultimo annuncio della lista sta sotto l'ultimo messaggio.
    val ads by conversation.ads.collectAsState()
    val telegram = (context.applicationContext as NtnGramApp).telegram
    val adActions = rememberAdActions(onLink, conversation::removeAd)
    val albums = remember(state.messages) { groupAlbums(state.messages) }
    val adPlaces = remember(conversation) { HashMap<AdRef, Long>() }
    // Compaiono quando i messaggi sono già sullo schermo: così la chat si apre sempre sull'ultimo messaggio
    // (o sul primo non letto) e l'annuncio si trova scendendo oltre.
    var adsAllowed by remember { mutableStateOf(false) }
    val placedAds = remember(state.messages, state.reachedEnd, ads) {
        val posts = state.messages.mapNotNull { m -> m.id.takeIf { albums[m.id]?.let { g -> g.newest.id == m.id } != false } }
        val inList = state.kind == ChatKind.Channel && state.reachedEnd
        val places = if (inList) placeAds(posts, ads.items.map { it.ref }, ads.between, adPlaces) else emptyMap()
        adPlaces.putAll(places)
        ads.items.mapNotNull { ad -> places[ad.ref]?.let { it to ad } }.toMap()
    }
    placedAds.values.forEach { ad -> key(ad.ref) { PrepareAd(ad, files, onDownload) } }
    // L'annuncio sotto ogni messaggio che ne ha uno, e quante righe della lista vengono prima di un messaggio.
    var releasedAds by remember(conversation) { mutableStateOf(emptySet<AdRef>()) }
    val shownAds = if (adsAllowed) placedAds.filterValues { it.ref in releasedAds && adReady(it, files) } else emptyMap()
    val adIndexes = remember(state.messages, shownAds) { state.messages.indices.filter { state.messages[it].id in shownAds } }
    fun rowOf(index: Int): Int = index + adIndexes.count { it <= index }
    // La riga dell'ultimo messaggio: 1 se sotto c'è un annuncio.
    val bottomRow = if (adIndexes.firstOrNull() == 0) 1 else 0
    var watchingAd by remember { mutableStateOf<Ad?>(null) }
    val adsActive = articleId == 0L && viewing == null && viewingSecret == null && openAlbum == null && watchingAd == null && !adActions.busy && !botActions.busy

    // La lista è capovolta: l'ultimo elemento visibile è il messaggio più vecchio.
    val nearStart by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 10
        }
    }
    LaunchedEffect(nearStart) { if (nearStart) conversation.loadOlder() }

    // All'apertura la chat riparte dal primo messaggio non letto, in alto sullo schermo.
    var opened by remember { mutableStateOf(false) }
    // L'ultimo messaggio evidenziato a cui si è già scrollato (dalla ricerca o toccando una risposta).
    var handledFocus by remember { mutableStateOf(0L) }
    LaunchedEffect(state.openReady) {
        if (!state.openReady) return@LaunchedEffect
        // Dalla ricerca si parte dal messaggio trovato, altrimenti dal primo non letto.
        val target = if (state.focusId != 0L) state.focusId else state.firstUnreadId
        val index = state.messages.indexOfFirst { it.id == target }
        Diag.log("Apertura chat ${conversation.chatId}: da leggere ${state.unreadAtOpen}, primo non letto ${state.firstUnreadId}, " +
                "trovato ${state.focusId}, posizione $index su ${state.messages.size}",
        )
        if (!opened && target != 0L && index > 0) showAtTop(listState, rowOf(index))
        if (state.focusId != 0L) handledFocus = state.focusId
        opened = true
        // Solo dopo il salto: i messaggi sullo schermo diventano letti, quelli sotto restano da leggere.
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long } }
            .collect { conversation.viewed(it) }
    }

    // Toccando un messaggio di risposta si va al messaggio citato, appena è tra quelli caricati.
    LaunchedEffect(state.focusId, state.messages, opened) {
        if (state.focusId == 0L) {
            handledFocus = 0L
            return@LaunchedEffect
        }
        if (!opened || state.focusId == handledFocus) return@LaunchedEffect
        val index = state.messages.indexOfFirst { it.id == state.focusId }
        if (index >= 0) {
            handledFocus = state.focusId
            showAtTop(listState, rowOf(index))
        }
    }

    // Il messaggio trovato resta evidenziato due secondi pieni, contati da quando la lista ci è arrivata.
    LaunchedEffect(handledFocus) {
        if (handledFocus != 0L) {
            delay(2000)
            conversation.clearFocus()
        }
    }

    // Le menzioni comparse sullo schermo non vanno più cercate col pulsante @.
    LaunchedEffect(state.mentionIds) {
        if (state.mentionIds.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long } }
            .collect { visible ->
                val seen = visible.filter { it in state.mentionIds }
                if (seen.isNotEmpty()) conversation.mentionsSeen(seen)
            }
    }
    LaunchedEffect(opened, state.messages.isEmpty()) {
        adsAllowed = opened && state.messages.isNotEmpty()
        if (!adsAllowed) releasedAds = emptySet()
    }
    // Un annuncio non entra tra due messaggi che si stanno leggendo, perché li sposterebbe: aspetta che escano
    // dallo schermo. Sotto il messaggio più in basso invece non sposta niente.
    val waitingAds = if (adsAllowed) placedAds.filterValues { it.ref !in releasedAds && adReady(it, files) } else emptyMap()
    LaunchedEffect(waitingAds) {
        if (waitingAds.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long } }.collect { visible ->
            val free = waitingAds.filterKeys { visible.isNotEmpty() && it !in visible.drop(1) }.values.map { it.ref }
            if (free.isNotEmpty()) releasedAds = releasedAds + free
        }
    }
    // Chi è fermo sull'ultimo messaggio ci resta quando sotto compare l'annuncio: lo trova scendendo.
    val bottomBefore = remember { intArrayOf(0) }
    SideEffect {
        if (bottomRow > bottomBefore[0] && listState.firstVisibleItemIndex == 0) {
            listState.requestScrollToItem(1, listState.firstVisibleItemScrollOffset)
        }
        bottomBefore[0] = bottomRow
    }
    val awayFromBottom by remember(bottomRow) { derivedStateOf { listState.firstVisibleItemIndex > 2 + bottomRow } }
    // A lista ferma la freccia se ne va dopo due secondi, così non copre l'ora dei messaggi: torna appena
    // si scorre. Resta se sotto ci sono messaggi da leggere.
    var resting by remember { mutableStateOf(false) }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            resting = false
        } else {
            delay(2000)
            resting = true
        }
    }

    // Aperta dall'ultimo letto, scendendo si caricano i messaggi più recenti.
    val nearEnd by remember { derivedStateOf { listState.firstVisibleItemIndex <= 20 } }
    LaunchedEffect(nearEnd, state.reachedEnd, state.messages.size) {
        if (nearEnd && !state.reachedEnd && state.openReady) conversation.loadNewer()
    }

    // Quando arriva un messaggio nuovo e si è in fondo, la lista resta in fondo. Se l'ho inviato io ci torna sempre.
    val newest = state.messages.firstOrNull()?.id
    LaunchedEffect(newest) {
        val sending = state.messages.firstOrNull()?.sendState == SendState.Sending
        when {
            !state.reachedEnd -> Unit
            sending && listState.firstVisibleItemIndex > 30 -> listState.scrollToItem(bottomRow)
            // Chi sta guardando l'annuncio in fondo ci resta: il messaggio nuovo compare sopra.
            !sending && listState.firstVisibleItemIndex < bottomRow -> Unit
            sending || listState.firstVisibleItemIndex <= 1 + bottomRow -> listState.animateScrollToItem(bottomRow)
        }
    }

    fun openPinnedList() {
        focus.clearFocus()
        showPinned = true
    }
    // Di un album la puntina sta sul fumetto, che è uno solo.
    val pinnedIds = remember(pinned.items, albums) {
        pinned.items.flatMap { listOfNotNull(it.id, albums[it.id]?.main?.id) }.toSet()
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding()
            // Sotto l'elenco dei fissati la chat non va letta da TalkBack.
            .then(if (showPinned) Modifier.clearAndSetSemantics {} else Modifier),
    ) {
        var secretAsk by remember { mutableStateOf(false) }
        if (secretAsk) SecretStartDialog(conversation.chatId, state.title, onDismiss = { secretAsk = false })
        if (selecting) {
            MessageSelectionHeader(selected.size, onClose = ::endSelection)
        } else {
            Header(
                state, muted, inTopic, onMute, onOpenProfile, onSearch, ::openPinnedList,
                onSecret = { state.secretChatId?.let { OpenChatRequest.request(it) } ?: run { secretAsk = true } },
                onBack,
            )
        }
        PinnedBar(pinned.items, onJump = { conversation.focusOn(it) }, onOpenList = ::openPinnedList)
        if (state.kind == ChatKind.Private) {
            ads.items.firstOrNull()?.let { ad -> AdBar(ad, files, onDownload, adActions, adsActive, onShown = { conversation.adViewed(ad) }) }
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            CompositionLocalProvider(LocalPinnedIds provides pinnedIds) { LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                reverseLayout = true,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                // Una riga è un messaggio (la sua posizione) oppure l'annuncio sotto quel messaggio.
                val rows = state.messages.flatMapIndexed { i, m -> listOfNotNull(shownAds[m.id]?.let { i to it }, i to null) }
                items(
                    rows,
                    // Le chiavi dei messaggi sono numeri, quelle degli annunci testi: chi segna i letti guarda solo i numeri.
                    key = { (i, ad) -> if (ad == null) state.messages[i].id else "annuncio ${ad.ref}" },
                    contentType = { (_, ad) -> ad != null },
                ) { (index, ad) ->
                    if (ad != null) {
                        AdCard(
                            ad, files, onDownload, adActions, adsActive,
                            onShown = { conversation.adViewed(ad) },
                            onWatch = { watchingAd = ad },
                            modifier = Modifier.padding(top = 14.dp, bottom = if (index == 0) 0.dp else 14.dp),
                        )
                        return@items
                    }
                    val raw = state.messages[index]
                    // Foto e video dello stesso album stanno in un solo fumetto, al posto del messaggio più vecchio;
                    // gli altri messaggi dell'album restano in lista senza altezza, così le posizioni non cambiano.
                    val group = albums[raw.id]
                    if (group != null && raw.id != group.oldest.id) {
                        Spacer(Modifier.height(0.dp))
                        return@items
                    }
                    val message = group?.main ?: raw
                    val newerIndex = index - (group?.members?.size ?: 1)
                    // Con un annuncio in mezzo i due messaggi non sono attaccati.
                    val newer = state.messages.getOrNull(newerIndex)?.takeIf { state.messages[newerIndex + 1].id !in shownAds }
                    val older = state.messages.getOrNull(index + 1)
                    val open = menu?.takeIf { it.first.id == message.id }
                    val groupIds = group?.members?.map { it.id }.orEmpty()
                    val shownState = if (group != null && (state.firstUnreadId in groupIds || state.focusId in groupIds)) {
                        state.copy(
                            firstUnreadId = if (state.firstUnreadId in groupIds) message.id else state.firstUnreadId,
                            focusId = if (state.focusId in groupIds) message.id else state.focusId,
                        )
                    } else {
                        state
                    }
                    MessageBlock(
                        message,
                        newer,
                        older,
                        shownState,
                        album = group,
                        onOpenAlbum = { g, i -> openAlbum = g to i },
                        onLongPress = { openMenu(message) },
                        selection = if (selecting) {
                            val ids = selectable(message)
                            MessageSelectionMark(
                                checked = ids.any { it.id in selected },
                                description = listOfNotNull(
                                    if (message.outgoing) tr(R.string.tu) else message.senderName,
                                    describe(message.kind, message.text, LocalVoiceText.current, message.outgoing),
                                    formatHour(message.date),
                                ).joinToString(", "),
                                onToggle = if (ids.isEmpty()) null else { { toggleSelection(message) } },
                            )
                        } else {
                            null
                        },
                        onSwipeReply = if (state.canSend && !selecting) {
                            { replyTo(message) }
                        } else {
                            null
                        },
                        menuItems = open?.let { (m, actions) -> menuItems(m, actions) },
                        onDismissMenu = { menu = null },
                        reactionEmojis = reacting?.takeIf { it.first.id == message.id }?.second,
                        onDismissReactions = { reacting = null },
                        onPickReaction = { emoji ->
                            val chosen = message.reactions.any { it.emoji == emoji && it.chosen }
                            conversation.react(message.id, emoji, add = !chosen)
                        },
                        onReact = { reaction ->
                            if (reaction.canToggle) conversation.react(message.id, reaction.emoji, add = !reaction.chosen)
                        },
                        files = files,
                        onDownload = onDownload,
                        onOpenMedia = { media -> openMedia(message, media) },
                        onOpenArticle = {
                            focus.clearFocus()
                            articleId = message.id
                        },
                        onOpenSecret = { viewingSecret = message },
                        onPlayNote = { if (!message.outgoing) conversation.markOpened(message.id) },
                        player = player,
                        onLink = onLink,
                        onOpenSender = { onOpenSender(message.senderKey, if (awayFromBottom || !state.reachedEnd) message.id else 0L) },
                        onReplyTap = { id -> conversation.focusOn(id) },
                        onRetry = { ids -> conversation.resend(ids) },
                        waits = { botActions.waits(message.id, it) },
                        onBotButton = { botActions.press(message.id, it, message.senderName ?: state.title) },
                        onPlayVoice = { media, path ->
                            val about = VoiceInfo(
                                conversation.chatId,
                                message.id,
                                // Il vocale compare anche nei comandi a schermo bloccato: di una chat segreta non si dice con chi è.
                                if (state.secret != null) tr(R.string.chat_segreta) else state.title,
                                if (message.outgoing) tr(R.string.tu) else message.senderName.takeIf { state.secret == null },
                                conversation.topicId ?: 0,
                                queue = state.secret == null,
                            )
                            if (!player.toggle(media.fileId, path, about)) {
                                notice = tr(R.string.il_telefono_non_riesce_a)
                            } else if (!message.outgoing) {
                                conversation.markOpened(message.id)
                            }
                        },
                    )
                }
                // La lista è capovolta: l'ultima riga sta sopra il primo messaggio.
                if (state.secret != null && state.openReady) {
                    item(key = "chat segreta") {
                        Box(Modifier.fillMaxWidth().padding(bottom = 16.dp), contentAlignment = Alignment.Center) { SecretInfoCard(state.title) }
                    }
                }
            } }
            val description = state.bot?.description.orEmpty()
            if (botStart != null && state.messages.isEmpty() && description.isNotBlank()) {
                BotDescription(description, Modifier.align(Alignment.Center))
            }
            OfflinePill(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
            if (notes.recording) NoteCapture(notes)
            val pill = if (recording && once) tr(if (notes.recording) R.string.si_vede_una_volta else R.string.si_ascolta_una_volta) else hint
            if (pill != null) HintPill(pill, Modifier.align(Alignment.BottomCenter).zIndex(3f).padding(bottom = 8.dp))
            BotNotice(botActions, Modifier.align(Alignment.BottomCenter).zIndex(1f))
            PinUndo(pinned.waiting, conversation.pinned::undo, Modifier.align(Alignment.BottomCenter).zIndex(1f).padding(bottom = if (LocalOffline.current) 56.dp else 12.dp))
            // In basso a destra: @ porta alla menzione più vecchia non vista, la freccia all'ultimo messaggio
            // con il numero di quelli ancora da leggere.
            Column(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FloatingButton(visible = state.mentionIds.isNotEmpty(), count = state.mentionIds.size, onClick = {
                    val id = state.mentionIds.first()
                    val index = state.messages.indexOfFirst { it.id == id }
                    conversation.mentionsSeen(listOf(id))
                    if (index >= 0) scope.launch { showAtTop(listState, rowOf(index)) }
                }) {
                    NtnText("@", NtnTheme.type.body.copy(fontSize = 20.sp), Modifier.named(tr(R.string.vai_alla_menzione)), color = colors.text)
                }
                FloatingButton(visible = (awayFromBottom || !state.reachedEnd) && (!resting || state.unread > 0), count = state.unread, onClick = {
                    conversation.jumpToLatest()
                    scope.launch {
                        if (listState.firstVisibleItemIndex > 30) listState.scrollToItem(bottomRow) else listState.animateScrollToItem(bottomRow)
                    }
                }) {
                    DownIcon()
                }
            }
        }
        (notice ?: state.error ?: pinned.error)?.let {
            NtnText(it, NtnTheme.type.bodySmall, Modifier.padding(horizontal = 28.dp, vertical = 4.dp), color = NtnTheme.colors.danger)
        }
        if (selecting) {
            val current = selectionActions(selected.values, properties)
            // Mentre si chiede a Telegram del messaggio appena scelto, i pulsanti restano quelli di prima, fermi.
            var last by remember { mutableStateOf<SelectionActions?>(null) }
            if (current != null) last = current
            MessageSelectionBar(
                shown = current ?: last,
                ready = current != null,
                onForward = { forwarding = selected.keys.sorted() },
                onCopy = {
                    copyToClipboard(context, copiedText(selected.values))
                    endSelection()
                },
                onDelete = { current?.let { deletingSelection = selected.keys.sorted() to it } },
            )
        } else {
            if (state.canSend && mentionQuery != null && candidates.isNotEmpty()) {
                MentionList(candidates) { person ->
                    val label = if (person.username != null) "@${person.username}" else "@${person.name}"
                    field.replaceEnd(mentionQuery.length + 1, "$label ")
                    if (person.username == null) pickedMentions.add(label to person.userId)
                    candidates = emptyList()
                }
            }
            if (botStart == null && state.canSend && !pickingSticker && commands.isNotEmpty()) {
                BotCommandList(commands) { command ->
                    conversation.send(StyledText("/${command.command}"), (mode as? ComposerMode.Reply)?.message?.id)
                    mode = ComposerMode.New
                    text = ""
                }
            }
            pendingImage?.let { image -> PendingImageStrip(image) { pendingImage = null } }
            // Le foto e i video del messaggio che si modifica: toccandone uno se ne sceglie un altro.
            val editing = (mode as? ComposerMode.Edit)?.message
            if (editing != null && (editing.kind == ContentKind.Photo || editing.kind == ContentKind.Video)) {
                ReplaceMediaStrip(withAlbum(editing), files, onDownload, replacement) { id ->
                    replacing = id
                    pickReplacement.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                }
            }
            if (botStart != null) {
                BotStartButton(onStart = conversation::startBot)
            } else if (state.canSend && pickingSticker) {
                StickerPanel(
                    stickers = conversation.stickers,
                    chatId = conversation.chatId,
                    files = files,
                    onDownload = onDownload,
                    onPick = ::sendSticker,
                    onDismiss = { pickingSticker = false },
                )
            } else if (state.canSend) {
                Composer(
                    field = field,
                    // Modificando una foto o un file si può inviare anche con la didascalia vuota.
                    hasAttachment = pendingImage != null || editing?.let { it.kind != ContentKind.Text } == true,
                    onPasteImage = { uri -> pendingImage = copyPastedImage(context, uri) },
                    onTextChange = {
                        if (it.isNotBlank() && mode !is ComposerMode.Edit) conversation.typing()
                        notice = null
                    },
                    attachItems = if (mode is ComposerMode.Edit) emptyList() else attachItems,
                    canRecord = mode !is ComposerMode.Edit,
                    recording = recording,
                    recordSeconds = if (notes.recording) notes.seconds else recorder.seconds,
                    levels = if (notes.recording) notes.levels else recorder.levels,
                    filming = filming,
                    onToggleFilming = {
                        filming = !filming
                        hint = tr(if (filming) R.string.tieni_premuto_per_un_video else R.string.tieni_premuto_per_un_vocale)
                    },
                    recordFull = notes.full,
                    once = once,
                    onToggleOnce = if (canExpire) {
                        { once = !once }
                    } else {
                        null
                    },
                    onRecordStart = ::startRecording,
                    onRecordEnd = ::stopRecording,
                    mode = mode,
                    onCancelMode = ::leaveEdit,
                    onSend = ::submit,
                    placeholder = state.keyboard?.placeholder.orEmpty(),
                    keyboardOpen = if (keyboard != null) keyboardOpen else null,
                    onToggleKeyboard = {
                        if (keyboard != null) {
                            HiddenKeyboards.set(conversation.chatId, keyboard, hide = keyboardOpen)
                            // Le risposte pronte stanno al posto della tastiera del telefono, che si chiude.
                            if (!keyboardOpen) {
                                softKeyboard?.hide()
                                focus.clearFocus()
                            }
                        }
                    },
                )
                if (keyboard != null && keyboardOpen) {
                    BotKeyboardPanel(keyboard) { button ->
                        if (button.kind == BotButtonKind.Reply) conversation.sendReply(keyboard, button) else botActions.unsupported()
                    }
                }
            } else {
                NtnText(
                    when {
                        state.secret == SecretState.Waiting -> tr(R.string.segreta_in_attesa, state.title)
                        state.secret == SecretState.Closed -> tr(R.string.segreta_chiusa_testo)
                        state.kind == ChatKind.Channel -> tr(R.string.in_questo_canale_scrivono_solo)
                        state.topicClosed -> tr(R.string.argomento_chiuso_non_si_scrive)
                        else -> tr(R.string.in_questo_gruppo_non_puoi)
                    },
                    NtnTheme.type.bodySmall,
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    color = colors.textSecondary,
                )
            }
        }
    }

    pinning?.let { id ->
        PinDialog(
            person = state.title.takeIf { state.kind == ChatKind.Private },
            onPin = { notify, onlyForSelf -> conversation.pinned.pin(id, notify, onlyForSelf) },
            onDismiss = { pinning = null },
        )
    }
    AnimatedVisibility(
        showPinned,
        enter = fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.94f),
        exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.94f),
        label = "fissati",
    ) {
        BackHandler { showPinned = false }
        PinnedPage(
            pinned,
            private = state.kind == ChatKind.Private || state.kind == ChatKind.Saved,
            onOpen = {
                showPinned = false
                conversation.focusOn(it.id)
            },
            onUnpin = conversation.pinned::unpin,
            onUnpinAll = conversation.pinned::unpinAll,
            onUndo = conversation.pinned::undo,
            onBack = { showPinned = false },
        )
    }
    val reading = state.messages.firstOrNull { it.id == articleId && it.article != null }
    // Resta mentre la pagina si chiude.
    var lastRead by remember { mutableStateOf<MessageItem?>(null) }
    if (reading != null && reading != lastRead) lastRead = reading
    AnimatedVisibility(
        reading != null,
        enter = fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.94f),
        exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.94f),
        label = "articolo",
    ) {
        lastRead?.let { item ->
            ArticlePage(
                item.id, item.article!!, state.title, item.date, files, onDownload,
                load = { conversation.fullArticle(item.id) },
                canSave = conversation::canSave,
                onLink = { link ->
                    // Un sito si apre sopra l'articolo; una chat o una ricerca prendono il suo posto.
                    if (link.staysOnPage()) onLink(link) else {
                        articleId = 0L
                        onLink(link)
                    }
                },
                onBack = { articleId = 0L },
            )
        }
    }
    openAlbum?.let { (group, start) ->
        AlbumViewer(
            group.members.toShared(), start, files, onDownload,
            canSave = conversation::canSave,
            onClose = { openAlbum = null },
        ) { item, playing, bottom, close ->
            VideoAdLayer({ telegram.videoAds(conversation.chatId, item.messageId) }, playing, bottom, onLink, onClose = close)
        }
    }
    viewing?.let { item ->
        MediaViewer(item, files, onDownload, canSave = conversation::canSave, onClose = { viewing = null }) { playing, bottom ->
            VideoAdLayer({ telegram.videoAds(conversation.chatId, item.messageId) }, playing, bottom, onLink, onClose = { viewing = null })
        }
    }
    viewingSecret?.let { opened ->
        SecretViewer(
            opened.kind, opened.secret!!, files, onDownload,
            // Aggiornato dalla chat: dice quando sparisce e se è già sparito.
            now = state.messages.firstOrNull { it.id == opened.id },
            onShown = { conversation.markOpened(opened.id) },
            onClose = { viewingSecret = null },
        )
    }
    watchingAd?.let { ad ->
        MediaViewer(OpenedMedia(0L, ad.kind, ad.media!!, ContentKind.Video), files, onDownload, canSave = { false }, onClose = { watchingAd = null }) { _, bottom ->
            AdVideoButton(ad, adActions, bottom, onClose = { watchingAd = null })
        }
    }
    AdDialogs(adActions)
    BotDialogs(botActions)
    openPack?.let { setId ->
        StickerPackSheet(
            stickers = conversation.stickers,
            setId = setId,
            files = files,
            onDownload = onDownload,
            onPick = if (state.canSend) {
                { item ->
                    openPack = null
                    sendSticker(item)
                }
            } else {
                null
            },
            onDismiss = { openPack = null },
        )
    }

    readInfo?.let { (title, body) ->
        NtnDialog(title = title, text = body, buttons = listOf(DialogButton(tr(R.string.chiudi)) {}), onDismiss = { readInfo = null })
    }

    deleting?.let { (message, actions) ->
        val ids = withAlbum(message).map { it.id }
        val album = ids.size > 1
        NtnDialog(
            title = if (album) tr(R.string.eliminare_l_album, ids.size) else tr(R.string.eliminare_il_messaggio),
            text = when {
                // Nei supergruppi e nei canali Telegram elimina solo per tutti.
                actions.canDeleteForAll && !actions.canDeleteForSelf ->
                    tr(if (album) R.string.l_album_sparira_per_tutti else R.string.il_messaggio_sparira_per_tutti)
                album && actions.canDeleteForAll -> tr(R.string.puoi_eliminare_l_album)
                album -> tr(R.string.l_album_sparira)
                actions.canDeleteForAll -> tr(R.string.puoi_eliminarlo_solo_per_te)
                else -> tr(R.string.il_messaggio_sparira_da_questa)
            },
            buttons = deleteButtons(state, actions.canDeleteForSelf, actions.canDeleteForAll) { forAll -> conversation.delete(ids, forAll) },
            onDismiss = { deleting = null },
        )
    }

    deletingSelection?.let { (ids, actions) ->
        val one = ids.size == 1
        NtnDialog(
            title = if (one) tr(R.string.eliminare_il_messaggio) else tr(R.string.eliminare_messaggi, ids.size),
            text = when {
                actions.canDeleteForAll && !actions.canDeleteForSelf ->
                    tr(if (one) R.string.il_messaggio_sparira_per_tutti else R.string.i_messaggi_spariranno_per_tutti)
                actions.canDeleteForAll -> tr(if (one) R.string.puoi_eliminarlo_solo_per_te else R.string.puoi_eliminare_i_messaggi)
                else -> tr(if (one) R.string.il_messaggio_sparira_da_questa else R.string.i_messaggi_spariranno)
            },
            buttons = deleteButtons(state, actions.canDeleteForSelf, actions.canDeleteForAll) { forAll ->
                conversation.delete(ids, forAll)
                endSelection()
            },
            onDismiss = { deletingSelection = null },
        )
    }
}

private fun deleteButtons(
    state: ConversationState,
    canDeleteForSelf: Boolean,
    canDeleteForAll: Boolean,
    onDelete: (forAll: Boolean) -> Unit,
) = buildList {
    if (canDeleteForAll) {
        val label = if (state.kind == ChatKind.Private) tr(R.string.elimina_anche_per, state.title) else tr(R.string.elimina_per_tutti)
        add(DialogButton(label, destructive = true) { onDelete(true) })
    }
    if (canDeleteForSelf) {
        val label = if (canDeleteForAll) tr(R.string.elimina_solo_per_me) else tr(R.string.elimina)
        add(DialogButton(label, destructive = true) { onDelete(false) })
    }
    add(DialogButton(tr(R.string.annulla)) {})
}

internal fun copyToClipboard(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)
        ?.setPrimaryClip(ClipData.newPlainText(tr(R.string.messaggio), text))
}

@Composable
private fun Header(
    state: ConversationState,
    muted: Boolean,
    inTopic: Boolean,
    onMute: (Int) -> Unit,
    onOpenProfile: () -> Unit,
    onSearch: () -> Unit,
    onOpenPinned: () -> Unit,
    // Apre la chat segreta con questa persona, o chiede se avviarla.
    onSecret: () -> Unit,
    onBack: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var muteAsk by remember { mutableStateOf(false) }
    if (muteAsk) MuteDialog(state.title, state.kind.takeUnless { inTopic }, muted, onMute, onDismiss = { muteAsk = false })
    val colors = NtnTheme.colors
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
        // Toccando il nome si apre la scheda della chat.
        Column(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClick = onOpenProfile)
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NtnText(state.title, NtnTheme.type.title.copy(fontSize = 22.sp, lineHeight = 28.sp), Modifier.weight(1f, fill = false), maxLines = 1)
                if (state.secret != null) LockIcon(modifier = Modifier.padding(start = 6.dp).size(18.dp))
            }
            val subtitle = state.subtitle()
            if (subtitle.isNotEmpty()) {
                NtnText(subtitle, NtnTheme.type.bodySmall.copy(fontSize = 12.sp), color = colors.textSecondary, maxLines = 1)
            }
        }
        // Altre opzioni.
        Box {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { menuOpen = true },
                contentAlignment = Alignment.Center,
            ) {
                MoreIcon()
            }
            if (menuOpen) {
                NtnMenu(
                    buildList {
                        // Nelle chat segrete Telegram non cerca e non fissa messaggi.
                        if (state.secret == null) {
                            add(MenuItem(tr(R.string.cerca_nella_chat), onClick = onSearch))
                            add(MenuItem(tr(R.string.messaggi_fissati), onClick = onOpenPinned))
                        }
                        add(MenuItem(tr(R.string.scheda_della_chat), onClick = onOpenProfile))
                        if (state.canStartSecret) {
                            add(MenuItem(tr(if (state.secretChatId != null) R.string.segreta_apri else R.string.segreta_avvia), onClick = onSecret))
                        }
                        if (state.kind != ChatKind.Saved) {
                            add(MenuItem(muteLabel(muted)) { muteAsk = true })
                        }
                    },
                    onDismiss = { menuOpen = false },
                    alignEnd = true,
                )
            }
        }
    }
}

// Porta il messaggio in alto sullo schermo: nella lista capovolta scrollToItem lo mette in fondo.
private suspend fun showAtTop(listState: LazyListState, index: Int) {
    listState.scrollToItem(index)
    val info = listState.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val room = info.viewportEndOffset - info.viewportStartOffset - item.size - info.afterContentPadding - 48
    if (room > 0) listState.scrollBy(-room.toFloat())
}

// Pulsante tondo sopra i messaggi, con il numero di quelli da vedere.
@Composable
private fun FloatingButton(visible: Boolean, count: Int, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val colors = NtnTheme.colors
    AnimatedVisibility(visible, enter = fadeIn() + scaleIn(initialScale = 0.8f), exit = fadeOut() + scaleOut(targetScale = 0.8f)) {
        Box {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .clickable(role = Role.Button, onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                icon()
            }
            if (count > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = (-4).dp)
                        .sizeIn(minWidth = 20.dp, minHeight = 20.dp)
                        .clip(CircleShape)
                        .background(colors.inverse)
                        .padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    NtnText(count.toString(), NtnTheme.type.bodySmall.copy(fontSize = 11.sp), color = colors.onInverse)
                }
            }
        }
    }
}

private fun readDateInfo(info: ReadInfo, who: String): Pair<String, String> = when (info) {
    is ReadInfo.Read -> tr(R.string.letto) to tr(R.string.arrivato_a_letto_alle, who, formatDayTitle(info.date).lowercase(), formatHour(info.date))
    ReadInfo.Unread -> tr(R.string.non_ancora_letto) to tr(R.string.arrivato_a_ma_non_ancora, who)
    ReadInfo.Hidden -> tr(R.string.lettura) to tr(R.string.l_orario_non_e_disponibile, who)
}

private fun openersInfo(viewers: List<Viewer>, video: Boolean): Pair<String, String> =
    if (viewers.isEmpty()) {
        if (video) {
            tr(R.string.visto_no) to tr(R.string.nessuno_l_ha_ancora_visto)
        } else {
            tr(R.string.ascoltato_no) to tr(R.string.nessuno_ascoltato)
        }
    } else {
        tr(if (video) R.string.visto_da else R.string.ascoltato_da, viewers.size) to viewers.joinToString("\n") { "${it.name} · ${formatDayTitle(it.date).lowercase()} ${formatHour(it.date)}" }
    }

private fun viewersInfo(viewers: List<Viewer>): Pair<String, String> =
    if (viewers.isEmpty()) {
        tr(R.string.non_ancora_letto) to tr(R.string.nessuno_l_ha_ancora_visto)
    } else {
        tr(R.string.letto_da_2, viewers.size) to viewers.joinToString("\n") { "${it.name} · ${formatDayTitle(it.date).lowercase()} ${formatHour(it.date)}" }
    }

private fun ConversationState.subtitle(): String = typingLabel() ?: parentTitle ?: if (secret != null) {
    listOf(tr(R.string.chat_segreta_minuscolo), if (secret == SecretState.Ready) presence.label() else "").filter { it.isNotEmpty() }.joinToString(" · ")
} else when (kind) {
    ChatKind.Group -> tr(R.string.gruppo_2)
    ChatKind.Channel -> tr(R.string.canale_2)
    ChatKind.Saved -> ""
    ChatKind.Private -> presence.label()
}

// "sta scrivendo…", "Marco sta registrando un vocale…", "2 persone stanno scrivendo…".
private fun ConversationState.typingLabel(): String? {
    val first = typing.firstOrNull() ?: return null
    if (typing.size > 1) return tr(R.string.persone_stanno_scrivendo, typing.size)
    val action = when (first.action) {
        TypingAction.Typing, TypingAction.Other -> tr(R.string.sta_scrivendo)
        TypingAction.Voice -> tr(R.string.sta_registrando_un_vocale)
        TypingAction.Video -> tr(R.string.sta_inviando_un_video)
        TypingAction.Photo -> tr(R.string.sta_inviando_una_foto)
        TypingAction.File -> tr(R.string.sta_inviando_un_file)
        TypingAction.Sticker -> tr(R.string.sta_scegliendo_uno_sticker)
    }
    return if (first.name == null) action else "${first.name} $action"
}

private fun sameRun(a: MessageItem?, b: MessageItem?): Boolean =
    a != null && b != null && a.outgoing == b.outgoing && a.senderKey == b.senderKey &&
        a.kind != ContentKind.Service && b.kind != ContentKind.Service &&
        zoned(a.date).toLocalDate() == zoned(b.date).toLocalDate()

@Composable
private fun ServiceLine(text: String) {
    NtnText(
        text,
        NtnTheme.type.bodySmall.copy(fontSize = 12.sp, textAlign = TextAlign.Center),
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
        color = NtnTheme.colors.textSecondary,
    )
}

// Un messaggio con, se serve, il separatore del giorno e il nome di chi scrive.
// Nei gruppi di fumetti consecutivi lo spazio è 2dp e gli angoli verso il lato
// di chi scrive sono stretti.
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBlock(
    message: MessageItem,
    newer: MessageItem?,
    older: MessageItem?,
    state: ConversationState,
    onLongPress: () -> Unit,
    // null dove non si può scrivere, per esempio nei canali.
    onSwipeReply: (() -> Unit)?,
    menuItems: List<MenuItem>?,
    onDismissMenu: () -> Unit,
    reactionEmojis: List<String>?,
    onDismissReactions: () -> Unit,
    onPickReaction: (String) -> Unit,
    onReact: (ReactionItem) -> Unit,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    onOpenMedia: (Media) -> Unit,
    onOpenArticle: () -> Unit,
    onOpenSecret: () -> Unit,
    onPlayNote: () -> Unit,
    player: VoicePlayer,
    onLink: (TextLink) -> Unit,
    onOpenSender: () -> Unit,
    onReplyTap: (Long) -> Unit,
    onRetry: (List<Long>) -> Unit,
    // I pulsanti dei bot: quali aspettano una risposta e cosa fare al tocco.
    waits: (BotButton) -> Boolean,
    onBotButton: (BotButton) -> Unit,
    onPlayVoice: (Media, String) -> Unit,
    // Se il messaggio è l'album intero (foto e video inviati insieme): la galleria prende il posto della foto.
    album: AlbumGroup? = null,
    onOpenAlbum: (AlbumGroup, Int) -> Unit = { _, _ -> },
    // Mentre si scelgono più messaggi: la casella e il tocco su tutta la riga.
    selection: MessageSelectionMark? = null,
) {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    val firstOfDay = older == null || zoned(older.date).toLocalDate() != zoned(message.date).toLocalDate()
    val firstInRun = !sameRun(message, older)
    val lastInRun = !sameRun(message, newer)
    val mine = message.outgoing
    val haptics = LocalHapticFeedback.current
    val swipeScope = rememberCoroutineScope()
    var swipeX by remember { mutableFloatStateOf(0f) }
    val replyThreshold = with(LocalDensity.current) { 64.dp.toPx() }

    Column(Modifier.fillMaxWidth()) {
        if (firstOfDay) {
            NtnText(
                formatDayTitle(message.date),
                type.label.copy(textAlign = TextAlign.Center),
                Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp, bottom = 14.dp),
                color = colors.textSecondary,
            )
        }
        // Da qui in giù i messaggi arrivati dopo l'ultima lettura.
        if (message.id == state.firstUnreadId) {
            NtnText(
                tr(R.string.non_letti),
                type.label.copy(textAlign = TextAlign.Center),
                Modifier
                    .fillMaxWidth()
                    .padding(top = if (firstOfDay) 0.dp else 20.dp, bottom = 14.dp),
                color = colors.text,
            )
        } else if (!firstOfDay) {
            Spacer(Modifier.padding(top = if (firstInRun) 14.dp else 2.dp))
        }
        // "Ti sei unito al canale" sta tra i messaggi di prima e quelli di dopo l'ingresso.
        val joined = state.joinedDate
        if (joined != 0 && message.date >= joined && (if (older != null) older.date < joined else state.reachedStart)) {
            ServiceLine(tr(R.string.avviso_ti_sei_unito_canale))
        }
        val joinedAfter = joined != 0 && state.reachedEnd && message.date < joined &&
            newer == null && message.date >= state.messages.first().date
        // Gli avvisi di servizio: una riga al centro, senza fumetto né gesti.
        if (message.kind == ContentKind.Service) {
            ServiceLine(message.text)
            if (joinedAfter) ServiceLine(tr(R.string.avviso_ti_sei_unito_canale))
            return@Column
        }
        if (firstInRun && message.senderName != null) {
            // Toccando nome o foto si apre la scheda di chi ha scritto.
            Row(
                Modifier
                    .padding(start = 4.dp, bottom = 2.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = selection == null, role = Role.Button, onClickLabel = tr(R.string.apri_la_scheda), onClick = onOpenSender)
                    .padding(start = 6.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PhotoAvatar(message.senderName!!.initial(), message.senderPhoto, size = 20.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    val nameStyle = type.bodySmall.copy(fontSize = 12.sp)
                    NtnText(message.senderName!!, nameStyle, Modifier.weight(1f, fill = false), color = colors.textSecondary, maxLines = 1)
                    // Fuori dal nome, così un nome lungo si accorcia ma "- Bot" si legge sempre.
                    if (message.senderBot) NtnText(tr(R.string.bot_accanto_al_nome), nameStyle, color = colors.textSecondary, maxLines = 1)
                }
            }
        }

        val top = if (firstInRun) Big else Small
        val bottom = if (lastInRun) Big else Small
        val shape = if (mine) {
            RoundedCornerShape(topStart = Big, topEnd = top, bottomEnd = bottom, bottomStart = Big)
        } else {
            RoundedCornerShape(topStart = top, topEnd = Big, bottomEnd = Big, bottomStart = bottom)
        }
        // Uno sticker e un videomessaggio stanno direttamente sullo sfondo della chat, senza fumetto.
        val roundVideo = message.kind == ContentKind.VideoNote && (message.videoNote != null || message.secret != null)
        val bare = message.kind == ContentKind.Sticker && message.media != null || roundVideo
        val dark = mine && !bare
        val background = if (bare) Color.Transparent else if (mine) colors.inverse else colors.surface
        val foreground = if (dark) colors.onInverse else colors.text
        val secondary = if (dark) colors.onInverseSecondary else colors.textSecondary

        // Trascinando il fumetto verso sinistra compare la freccia: oltre 64dp, al
        // rilascio, si risponde a quel messaggio. Il fumetto torna con la stessa
        // molla delle righe della lista.
        Box(Modifier.fillMaxWidth()) {
            if (swipeX < -1f) {
                ReplyIcon(
                    colors.textSecondary,
                    Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 8.dp)
                        .graphicsLayer { alpha = (-swipeX / replyThreshold).coerceIn(0f, 1f) },
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    // La riga scelta si legge dalla casella, con la sua descrizione: qui sotto TalkBack non entra.
                    .then(if (selection != null) Modifier.padding(start = 36.dp).clearAndSetSemantics {} else Modifier)
                    .offset { IntOffset(swipeX.roundToInt(), 0) }
                    .then(
                        if (onSwipeReply == null) {
                            Modifier
                        } else {
                            Modifier.pointerInput(message.id) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        if (swipeX <= -replyThreshold) onSwipeReply()
                                        swipeScope.launch {
                                            animate(swipeX, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = Spring.StiffnessLow)) { v, _ -> swipeX = v }
                                        }
                                    },
                                    onDragCancel = {
                                        swipeScope.launch {
                                            animate(swipeX, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = Spring.StiffnessLow)) { v, _ -> swipeX = v }
                                        }
                                    },
                                ) { change, amount ->
                                    change.consume()
                                    val before = swipeX
                                    swipeX = (swipeX + amount).coerceIn(-replyThreshold * 1.4f, 0f)
                                    if (before > -replyThreshold && swipeX <= -replyThreshold) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            }
                        },
                    ),
                horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
            ) {
                BubbleColumn(
                    Modifier
                        .widthIn(max = 364.dp)
                        .clip(shape)
                        .background(background)
                        .then(
                            when {
                                message.id == state.focusId -> Modifier.border(1.5.dp, colors.text, shape)
                                message.attention -> Modifier.border(1.dp, colors.textSecondary, shape)
                                else -> Modifier
                            },
                        )
                        .combinedClickable(onClick = {}, onLongClick = onLongPress)
                        .longPressOnContent(onLongPress)
                        .padding(BUBBLE_PADDING),
                ) {
                    if (menuItems != null && menuItems.isNotEmpty()) {
                        NtnMenu(menuItems, onDismissMenu, alignEnd = mine)
                    }
                    // La barra delle reazioni è un elemento a parte dal menu: così non si riusa mai
                    // il menu che si sta chiudendo (era la causa del blocco di "Reagisci").
                    if (reactionEmojis != null) {
                        NtnReactionBar(
                            reactionEmojis,
                            message.reactions.filter { it.chosen }.map { it.emoji }.toSet(),
                            onPickReaction,
                            onDismissReactions,
                            alignEnd = mine,
                        )
                    }
                    message.reply?.let { reply ->
                        Column(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (dark) colors.onInverseSecondary.copy(alpha = 0.25f) else if (bare) colors.surface else colors.quote)
                                .then(if (reply.messageId != 0L) Modifier.clickable { onReplyTap(reply.messageId) } else Modifier)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            if (reply.senderName.isNotEmpty()) {
                                NtnText(reply.senderName.uppercase(), type.label.copy(fontSize = 11.sp), color = foreground, maxLines = 1)
                            }
                            NtnText(describe(reply.kind, reply.text, LocalVoiceText.current), type.bodySmall.copy(fontSize = 13.sp), color = secondary, maxLines = 1)
                        }
                    }
                    val media = message.media
                    // Tra un blocco e l'altro (risposta, allegato, testo, anteprima, reazioni, ora)
                    // c'è sempre lo stesso spazio, e il fumetto ha lo stesso margine su tutti i lati.
                    val article = message.article?.takeIf { !it.short }
                    val label = if (media == null && article == null) message.kind.label() else null
                    // Il nome del file è già nella riga del documento: qui va solo la didascalia.
                    // Il testo di uno sticker è la sua emoji: con il disegno davanti non serve.
                    // Il testo di un vocale nascosto dalle impostazioni si apre con il suo pulsante.
                    val hidden = hidesVoiceText(message.kind, message.text, LocalVoiceText.current, message.outgoing)
                    var opened by rememberSaveable(message.id) { mutableStateOf(false) }
                    val body = if (bare || article != null || hidden && !opened || message.kind == ContentKind.File && message.text == media?.fileName) "" else message.text
                    val textButton: (@Composable () -> Unit)? = if (hidden) {
                        { VoicePill(tr(if (opened) R.string.nascondi_il_testo else R.string.mostra_il_testo), foreground, secondary) { opened = !opened } }
                    } else {
                        null
                    }
                    val hasAttachment = media != null || article != null || label != null
                    val hasReply = message.reply != null
                    val hasBody = body.isNotBlank()
                    val hasPreview = message.preview != null
                    // Le reazioni da mostrare, comprese quelle appena tolte che si stanno ritirando.
                    val reactionPills = rememberReactionPills(message.id, message.reactions)
                    val pills = remember(reactionPills, message.reactions, reactionPills.removed) { reactionPills.update(message.reactions) }
                    // Foto, video e GIF da bordo a bordo: l'immagine tocca i bordi del fumetto e ne prende gli angoli. Senza didascalia
                    // né altro sotto, l'ora sta sulla foto in una pillola scura invece che in una riga a parte.
                    val edge = (album != null || (media != null && message.kind in listOf(ContentKind.Photo, ContentKind.Video, ContentKind.Gif))) && message.reply == null
                    val pill = (edge || bare) && !hasBody && !hasPreview && pills.isEmpty() && !message.forwarded && message.buttons.isEmpty()
                    val gap = Modifier.padding(top = if (edge) BUBBLE_PADDING else BUBBLE_GAP)
                    // Foto, video e gallerie riempiono il fumetto: larghezza minima 272 dp (verticali 248 dp
                    // dentro il margine), 364 dp per le orizzontali e le gallerie a bordo.
                    val fills = album != null || (media != null && message.kind in listOf(ContentKind.Photo, ContentKind.Video, ContentKind.Gif))
                    val fillMin = when {
                        !fills -> 0.dp
                        !edge -> 272.dp
                        album != null || (media != null && mediaRatio(media) >= 1f) -> 1000.dp
                        else -> 248.dp
                    }
                    // L'ora sulla foto, in una pillola scura, quando sotto non c'è altro.
                    val timePill: (@Composable BoxScope.() -> Unit)? = if (pill) {
                        {
                            Box(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                MessageTime(message, state, mine, Color.White, DarkColors.danger)
                            }
                        }
                    } else {
                        null
                    }
                    if (hasAttachment) {
                        Box((if (fills) Modifier.fillBubble(fillMin) else Modifier).then(if (hasReply) gap else Modifier)) {
                            when {
                                album != null -> {
                                    val bleedModifier = if (edge) Modifier.bleed(BUBBLE_PADDING, BUBBLE_PADDING, if (pill) BUBBLE_PADDING else 0.dp) else Modifier
                                    Box(bleedModifier) {
                                        AlbumGrid(album.members, files, onDownload, onOpen = { onOpenAlbum(album, it) }, edge = edge, modifier = Modifier.fillMaxWidth())
                                        timePill?.invoke(this)
                                    }
                                }
                                article != null -> ArticleCard(
                                    article, foreground, secondary,
                                    button = if (dark) colors.onInverseSecondary.copy(alpha = 0.25f) else colors.raised,
                                    files, onDownload,
                                    Modifier.fillBubble(1000.dp),
                                    onOpen = onOpenArticle,
                                )
                                message.videoNote != null -> NoteBubble(message.videoNote!!, files, onDownload, onPlayNote, timePill)
                                roundVideo -> SecretNoteTile(message, onOpenSecret, timePill)
                                message.secret != null -> SecretTile(message, onOpenSecret)
                                media != null && message.kind == ContentKind.Voice ->
                                    VoiceBubble(media, files, player, mine, onPlay = { path -> onPlayVoice(media, path) }, onDownload = onDownload, listenOnce = message.listenOnce, canTranscribe = state.secret == null, besides = textButton)
                                media != null && bare -> {
                                    val name = "Sticker " + message.text
                                    Box {
                                        StickerView(
                                            media, files, onDownload,
                                            Modifier
                                                .stickerSize(media)
                                                .clip(RoundedCornerShape(16.dp))
                                                .clickable(role = Role.Button) { onOpenMedia(media) }
                                                .semantics { contentDescription = name },
                                            moving = true,
                                        )
                                        timePill?.invoke(this)
                                    }
                                }
                                media != null && message.kind == ContentKind.File ->
                                    FileRow(media, files, mine, onDownload = onDownload, onClick = { onOpenMedia(media) })
                                media != null && edge ->
                                    Box(Modifier.bleed(BUBBLE_PADDING, BUBBLE_PADDING, if (pill) BUBBLE_PADDING else 0.dp)) {
                                        MediaPreview(
                                            message.kind, media, files, onDownload,
                                            onClick = { onOpenMedia(media) },
                                            edge = true,
                                            downloadButton = true,
                                            fill = true,
                                            overlay = timePill,
                                        )
                                    }
                                media != null ->
                                    MediaPreview(message.kind, media, files, onDownload, onClick = { onOpenMedia(media) }, downloadButton = true, fill = fills)
                                label != null ->
                                    NtnText(label.uppercase(), type.label.copy(fontSize = 11.sp), color = secondary)
                            }
                        }
                    }
                    if (hasBody) {
                        Box(if (hasReply || hasAttachment) gap else Modifier) {
                            if (message.links.isEmpty() && message.styles.isEmpty()) {
                                NtnText(body, type.body.copy(lineHeight = 21.sp), color = foreground)
                            } else {
                                var revealed by remember(message.id) { mutableStateOf(emptySet<Int>()) }
                                BasicText(
                                    styledText(body, message.links, message.styles, foreground, revealed, { revealed = revealed + it }, onLink),
                                    style = type.body.copy(lineHeight = 21.sp, color = foreground),
                                    inlineContent = customEmojiContent(message.styles, foreground, type.body.fontSize, moving = true),
                                )
                            }
                        }
                    }
                    message.preview?.let { preview ->
                        Box(if (hasReply || hasAttachment || hasBody) gap else Modifier) {
                            LinkPreviewCard(preview, mine, files, onDownload, onOpen = {
                                onLink(TextLink(0, 0, LinkKind.Url, preview.url))
                            })
                        }
                    }
                    if (pills.isNotEmpty()) {
                        Box(if (hasReply || hasAttachment || hasBody || hasPreview) gap else Modifier) {
                            Reactions(pills, dark, onReact, onGone = { reactionPills.remove(it) })
                        }
                    }
                    if (message.buttons.isNotEmpty()) {
                        Box(Modifier.fillBubble(276.dp).padding(top = 12.dp, bottom = 4.dp)) {
                            BotButtons(message.buttons, dark, waits, onBotButton)
                        }
                    }
                    // L'ultima riga del fumetto: «Inoltrato» a sinistra, ora e spunte a destra.
                    // Se l'ora sta già sulla foto, la riga non serve.
                    if (!pill) {
                        Row(
                            Modifier.padding(top = BUBBLE_GAP),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            if (message.forwarded) {
                                val from = message.forwardedFrom
                                NtnText(
                                    if (from != null) tr(R.string.inoltrato_da, from) else tr(R.string.inoltrato),
                                    type.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
                                    Modifier.widthIn(max = 200.dp).padding(end = 12.dp),
                                    color = secondary,
                                    maxLines = 1,
                                )
                            } else {
                                Spacer(Modifier)
                            }
                            MessageTime(message, state, mine, secondary, if (dark) colors.onInverseDanger else colors.danger)
                        }
                    }
                }
            }
            if (selection != null) MessageSelectionOverlay(selection, Modifier.matchParentSize())
        }
        val failed = (album?.members ?: listOf(message)).filter { it.sendState == SendState.Failed }
        if (failed.isNotEmpty()) NotSentRow(failed, onRetry)
    }
}

// Uno sticker in chat: 168 dp sul lato più lungo, con le sue proporzioni.
private fun Modifier.stickerSize(media: Media): Modifier {
    val ratio = if (media.width > 0 && media.height > 0) (media.width.toFloat() / media.height).coerceIn(0.4f, 2.5f) else 1f
    return if (ratio >= 1f) size(168.dp, 168.dp / ratio) else size(168.dp * ratio, 168.dp)
}

// Tenendo premuto su una parte del fumetto che ha un tocco suo (foto, video, file, link, risposta) si apre
// il menu del messaggio, come sul testo. Al rilascio quella parte non riceve il tocco, così non si apre.
@Composable
private fun Modifier.longPressOnContent(onLongPress: () -> Unit): Modifier {
    val latest by rememberUpdatedState(onLongPress)
    return pointerInput(Unit) {
        awaitEachGesture {
            // Se la lista sta scorrendo, il tocco serve solo a fermarla.
            val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Initial)
            awaitPointerEvent(PointerEventPass.Main)
            // Nessuna parte ha preso il tocco: ci pensa il fumetto.
            if (!down.isConsumed) return@awaitEachGesture
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed) break
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                }
                true
            }
            if (ended != null) return@awaitEachGesture
            latest()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}

// Sotto un messaggio non partito: lo dice a parole e permette di riprovare.
@Composable
private fun NotSentRow(failed: List<MessageItem>, onRetry: (List<Long>) -> Unit) {
    val retry = failed.filter { it.canRetry }.map { it.id }
    Row(
        Modifier.fillMaxWidth().padding(end = 10.dp, top = if (retry.isEmpty()) 4.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        NtnText(tr(R.string.non_inviato), NtnTheme.type.bodySmall, color = NtnTheme.colors.danger)
        if (retry.isNotEmpty()) {
            Box(
                Modifier
                    .padding(start = 4.dp)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(role = Role.Button) { onRetry(retry) }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                NtnText(tr(R.string.riprova), NtnTheme.type.bodySmall.copy(textDecoration = TextDecoration.Underline), color = NtnTheme.colors.text)
            }
        }
    }
}

// Ora del messaggio (con «modificato») e, sui propri, l'invio o le spunte di lettura.
@Composable
private fun MessageTime(message: MessageItem, state: ConversationState, mine: Boolean, color: Color, danger: Color) {
    val type = NtnTheme.type
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (message.id in LocalPinnedIds.current) PinIcon(color, Modifier.named(tr(R.string.messaggio_fissato)), size = 12.dp)
        if (message.timer > 0) ClockIcon(color, Modifier.size(12.dp).named(tr(R.string.messaggi_a_tempo)))
        val time = (if (message.timer > 0) secretTimerLabel(message.timer) + " · " else "") +
            (if (message.edited) tr(R.string.modificato) else "") + formatHour(message.date)
        NtnText(time, type.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp), color = color)
        if (mine && state.kind != ChatKind.Saved) {
            when (message.sendState) {
                SendState.Sending -> NtnText("…", type.bodySmall.copy(fontSize = 11.sp), color = color)
                SendState.Failed -> NtnText("!", type.bodySmall.copy(fontSize = 11.sp), Modifier.named(tr(R.string.non_inviato)), color = danger)
                SendState.Sent -> CheckIcon(read = message.id <= state.lastReadOutboxId, color = color)
            }
        }
    }
}

// Fa uscire il contenuto dal margine interno del fumetto: la foto arriva ai bordi. Il margine che
// si toglie in alto o in basso non conta nell'altezza, quindi il fumetto non si allarga.
private fun Modifier.bleed(side: Dp, top: Dp, bottom: Dp): Modifier = layout { measurable, constraints ->
    val s = side.roundToPx()
    val t = top.roundToPx()
    val b = bottom.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + 2 * s))
    layout((placeable.width - 2 * s).coerceAtLeast(0), (placeable.height - t - b).coerceAtLeast(0)) {
        placeable.place(-s, -t)
    }
}

// L'immagine incollata, sopra la barra di scrittura: si può togliere o inviare con una didascalia.
@Composable
private fun PendingImageStrip(uri: Uri, onRemove: () -> Unit) {
    val colors = NtnTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val image by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val options = BitmapFactory.Options().apply { inSampleSize = 4 }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }?.asImageBitmap()
            }.getOrNull()
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .background(colors.surface, RoundedCornerShape(16.dp))
            .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.raised),
        ) {
            image?.let { Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            NtnText(tr(R.string.immagine_da_inviare), NtnTheme.type.label.copy(fontSize = 11.sp), maxLines = 1)
            NtnText(tr(R.string.didascalia_se_vuoi), NtnTheme.type.bodySmall, color = colors.textSecondary, maxLines = 1)
        }
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            CloseIcon()
        }
    }
}

// Striscia sopra la barra mentre si modifica una foto o un video: una miniatura per ogni elemento.
// Quello scelto al posto di un altro si vede subito, bordato; parte solo con Invia.
@Composable
private fun ReplaceMediaStrip(
    members: List<MessageItem>,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    replacement: Pair<Long, Uri>?,
    onPick: (Long) -> Unit,
) {
    val colors = NtnTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val uri = replacement?.second
    val preview by produceState<ImageBitmap?>(null, uri) {
        value = uri?.let {
            withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.loadThumbnail(it, android.util.Size(256, 256), null).asImageBitmap() }.getOrNull()
            }
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp)
            .background(colors.surface, RoundedCornerShape(16.dp))
            .padding(10.dp),
    ) {
        NtnText(tr(R.string.tocca_per_sostituire), NtnTheme.type.label.copy(fontSize = 11.sp), maxLines = 2)
        Row(
            Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            members.forEach { item ->
                val swapped = replacement?.first == item.id
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.raised)
                        .then(if (swapped) Modifier.border(2.dp, colors.text, RoundedCornerShape(10.dp)) else Modifier)
                        .clickable(role = Role.Button) { onPick(item.id) },
                ) {
                    val new = preview.takeIf { swapped }
                    if (new != null) {
                        Image(new, contentDescription = item.kind.label(), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        AlbumCell(item, files, onDownload, hidden = 0, Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

// La parte di testo dopo l'ultima @ che si sta scrivendo (senza la @), o null se non si sta menzionando.
private fun mentionQueryOf(text: String): String? {
    val word = text.substringAfterLast(' ').substringAfterLast('\n')
    return if (word.startsWith("@") && word.indexOf('@', 1) < 0) word.drop(1) else null
}

// Le persone suggerite mentre si scrive @, sopra la barra di scrittura.
@Composable
private fun MentionList(people: List<MentionCandidate>, onPick: (MentionCandidate) -> Unit) {
    val colors = NtnTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.raised),
    ) {
        people.forEach { person ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { onPick(person) }
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NtnText(person.name.ifBlank { tr(R.string.utente) }, NtnTheme.type.body, Modifier.weight(1f, fill = false), maxLines = 1)
                person.username?.let {
                    NtnText("@$it", NtnTheme.type.bodySmall, color = colors.textSecondary, maxLines = 1)
                }
            }
        }
    }
}

// Segna un figlio di BubbleColumn che riempie la larghezza del fumetto (foto, gallerie): il fumetto è largo
// quanto il più largo tra testo e `min`, e il figlio si adatta. Così le foto non lasciano bande ai lati.
private class FillWidth(val min: Dp)

private fun Modifier.fillBubble(min: Dp): Modifier = layoutId(FillWidth(min))

// Come una Column, ma l'ultimo figlio (la riga con l'ora) è largo quanto il resto del fumetto,
// così «Inoltrato» sta a sinistra e l'ora a destra senza allargare il fumetto.
@Composable
private fun BubbleColumn(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val free = constraints.copy(minWidth = 0, minHeight = 0)
        val last = measurables.lastOrNull()
        val footer = last?.takeIf { it.layoutId !is FillWidth }
        val body = if (footer != null) measurables.dropLast(1) else measurables
        val placed = arrayOfNulls<androidx.compose.ui.layout.Placeable>(body.size)
        body.forEachIndexed { i, m -> if (m.layoutId !is FillWidth) placed[i] = m.measure(free) }
        var inner = (placed.maxOfOrNull { it?.width ?: 0 } ?: 0).coerceIn(constraints.minWidth, constraints.maxWidth)
        if (body.any { it.layoutId is FillWidth }) {
            val wanted = body.maxOf { (it.layoutId as? FillWidth)?.min?.roundToPx() ?: 0 }
            val footWidth = footer?.maxIntrinsicWidth(Int.MAX_VALUE) ?: 0
            val target = maxOf(inner, wanted, footWidth).coerceIn(constraints.minWidth, constraints.maxWidth)
            body.forEachIndexed { i, m -> if (m.layoutId is FillWidth) placed[i] = m.measure(free.copy(maxWidth = target)) }
            inner = maxOf(inner, placed.maxOf { it?.width ?: 0 }).coerceIn(constraints.minWidth, constraints.maxWidth)
        }
        val foot = footer?.measure(free.copy(minWidth = inner))
        val width = maxOf(inner, foot?.width ?: 0).coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = (placed.sumOf { it?.height ?: 0 } + (foot?.height ?: 0)).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            var y = 0
            placed.forEach {
                it?.placeRelative(0, y)
                y += it?.height ?: 0
            }
            foot?.placeRelative(0, y)
        }
    }
}

// Il margine interno del fumetto, uguale su tutti i lati, e lo spazio tra un blocco e l'altro.
private val BUBBLE_PADDING = 12.dp
private val BUBBLE_GAP = 6.dp

// Le reazioni sotto il testo: una pillola per emoji con il numero; la propria è evidenziata.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Reactions(pills: List<ReactionPill>, mine: Boolean, onReact: (ReactionItem) -> Unit, onGone: (key: String) -> Unit) {
    val colors = NtnTheme.colors
    FlowRow(
        Modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        pills.forEach { pill -> key(pill.reaction.key) {
            val reaction = pill.reaction
            val scale = remember { Animatable(if (pill.fresh) PILL_SMALL else 1f) }
            LaunchedEffect(pill.leaving) {
                if (pill.leaving) {
                    scale.animateTo(PILL_SMALL, tween(PILL_LEAVE_MS, easing = FastOutLinearInEasing))
                    onGone(reaction.key)
                } else {
                    scale.animateTo(1f, bounce())
                }
            }
            // Sul fumetto scuro le pillole sono chiare, e viceversa; la propria ha un contorno.
            val fill = if (mine) colors.onInverseSecondary.copy(alpha = 0.25f) else colors.quote
            val ink = if (mine) colors.onInverse else colors.text
            Row(
                Modifier
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        if (pill.leaving) alpha = ((scale.value - PILL_SMALL) / (1f - PILL_SMALL)).coerceIn(0f, 1f)
                    }
                    .heightIn(min = 28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(fill)
                    .then(if (reaction.chosen) Modifier.border(1.5.dp, ink, RoundedCornerShape(14.dp)) else Modifier)
                    .clickable(enabled = reaction.canToggle && !pill.leaving, role = Role.Button) { onReact(reaction) }
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (reaction.customId != 0L) {
                    val source = LocalCustomEmojis.current
                    LaunchedEffect(source, reaction.customId) { source?.request(listOf(reaction.customId)) }
                    CustomEmojiView(reaction.customId, reaction.emoji, ink, 14.sp, Modifier.size(18.dp))
                } else {
                    NtnText(emojiInColor(reaction.emoji), NtnTheme.type.bodySmall.copy(fontSize = 14.sp), color = ink)
                }
                NtnText(reaction.count.toString(), NtnTheme.type.bodySmall.copy(fontSize = 12.sp), color = ink)
            }
        } }
    }
}

// Il riquadro dell'anteprima di un link: sito in maiuscolo, titolo, descrizione e foto.
@Composable
internal fun LinkPreviewCard(
    preview: LinkPreviewInfo,
    mine: Boolean,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    onOpen: () -> Unit,
) {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    val foreground = if (mine) colors.onInverse else colors.text
    val secondary = if (mine) colors.onInverseSecondary else colors.textSecondary
    Column(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (mine) colors.onInverseSecondary.copy(alpha = 0.25f) else colors.quote)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (preview.siteName.isNotBlank()) {
            NtnText(preview.siteName.uppercase(), type.label.copy(fontSize = 11.sp), color = foreground, maxLines = 1)
        }
        if (preview.title.isNotBlank()) {
            NtnText(preview.title, type.body.copy(fontSize = 15.sp, lineHeight = 20.sp), color = foreground, maxLines = 2)
        }
        if (preview.description.isNotBlank()) {
            NtnText(preview.description, type.bodySmall.copy(fontSize = 13.sp), color = secondary, maxLines = 3)
        }
        preview.photo?.let { photo ->
            Spacer(Modifier.height(6.dp))
            MediaPreview(ContentKind.Photo, photo, files, onDownload, onClick = onOpen)
        }
    }
}

// Striscia sopra la barra: a quale messaggio si risponde, o quale si modifica.
@Composable
private fun ModeStrip(mode: ComposerMode, onCancel: () -> Unit) {
    val (label, message) = when (mode) {
        ComposerMode.New -> return
        is ComposerMode.Reply -> {
            val who = if (mode.message.outgoing) tr(R.string.te) else mode.message.senderName ?: tr(R.string.messaggio_2)
            tr(R.string.risposta_a, who) to mode.message
        }
        is ComposerMode.Edit -> tr(R.string.modifica) to mode.message
    }
    val colors = NtnTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .background(colors.surface, RoundedCornerShape(16.dp))
            .padding(start = 20.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            NtnText(label.uppercase(), NtnTheme.type.label.copy(fontSize = 11.sp), maxLines = 1)
            NtnText(
                describe(message.kind, message.text, LocalVoiceText.current, message.outgoing),
                NtnTheme.type.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
            )
        }
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) {
            CloseIcon()
        }
    }
}

// Barra di scrittura: pillola da 56dp con il + per allegare, e pulsante invertito
// a destra: freccia per inviare il testo, microfono quando la barra è vuota.
// Un tocco sul microfono lo cambia in videocamera e viceversa; tenendo premuto si registra. Si annulla
// scorrendo a sinistra, si blocca scorrendo in su (poi si invia o si annulla senza tenere il dito).
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Composer(
    field: MessageField,
    hasAttachment: Boolean,
    onPasteImage: (Uri) -> Unit,
    // Solo quando scrive l'utente, non quando il testo lo mette l'app.
    onTextChange: (String) -> Unit,
    attachItems: List<MenuItem>,
    canRecord: Boolean,
    recording: Boolean,
    recordSeconds: Int,
    levels: SoundLevels,
    // Si registra un videomessaggio invece di un vocale.
    filming: Boolean,
    onToggleFilming: () -> Unit,
    // Il videomessaggio è arrivato a un minuto: la registrazione è ferma e si sceglie cosa farne.
    recordFull: Boolean,
    // Si aprirà una volta sola; onToggleOnce è null dove Telegram non lo permette.
    once: Boolean,
    onToggleOnce: (() -> Unit)?,
    onRecordStart: () -> Boolean,
    onRecordEnd: (cancel: Boolean) -> Unit,
    mode: ComposerMode,
    onCancelMode: () -> Unit,
    onSend: () -> Unit,
    // Il testo grigio scelto dal bot, al posto di "Messaggio".
    placeholder: String = "",
    // Se le risposte pronte del bot sono in vista; null se non ce ne sono.
    keyboardOpen: Boolean? = null,
    onToggleKeyboard: () -> Unit = {},
) {
    val colors = NtnTheme.colors
    val text by field
    val canSend = text.isNotBlank() || hasAttachment
    // Premendo Invia il pulsante si stringe in un quadrato stondato, poi torna tondo con la molla. Vale anche per il
    // microfono, che dopo l'invio prende subito il suo posto: così il ritorno non si interrompe.
    val sendTouches = remember { MutableInteractionSource() }
    val sendPressed = heldPress(sendTouches)
    val squeeze = animateFloatAsState(if (sendPressed) 1f else 0f, bounce(), label = "pulsante di invio")
    // Il campo è quello nuovo di Compose (con TextFieldState): è l'unico che dice ad Android di
    // accettare immagini dalla tastiera.
    val latestChange by rememberUpdatedState(onTextChange)
    LaunchedEffect(field) {
        snapshotFlow { field.state.text.toString() }.collect { if (it != field.placed) latestChange(it) }
    }
    var attachOpen by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    // Registrazione bloccata: si è scorso verso l'alto, il dito si può staccare.
    var locked by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val cancelDistance = with(density) { 120.dp.toPx() }
    val lockDistance = with(density) { 80.dp.toPx() }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(recording) {
        if (!recording) {
            locked = false
            dragX = 0f
            dragY = 0f
        }
    }
    LaunchedEffect(recordFull) { if (recordFull) locked = true }
    val latestToggle by rememberUpdatedState(onToggleFilming)
    val latestStart by rememberUpdatedState(onRecordStart)
    val latestEnd by rememberUpdatedState(onRecordEnd)
    // Scegliendo "Modifica" o "Rispondi" si può scrivere subito: si apre la tastiera.
    val fieldFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(mode) {
        if (mode == ComposerMode.New || recording) return@LaunchedEffect
        // Il menu si sta ancora chiudendo: la tastiera si apre solo quando la chat torna in primo piano.
        delay(150)
        if (runCatching { fieldFocus.requestFocus() }.isSuccess) keyboard?.show()
    }
    if (mode != ComposerMode.New) {
        Spacer(Modifier.height(8.dp))
        ModeStrip(mode, onCancelMode)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (recording) {
            val cancelling = dragX < -cancelDistance
            Row(
                Modifier
                    .weight(1f)
                    .height(56.dp)
                    .background(colors.raised, RoundedCornerShape(28.dp))
                    .padding(start = 20.dp, end = if (locked) 4.dp else 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Il punto rosso segnala che il microfono è acceso.
                Box(
                    Modifier
                        .size(10.dp)
                        .background(if (recordFull) colors.textSecondary else NothingRed, CircleShape),
                )
                Spacer(Modifier.width(10.dp))
                NtnText(formatDuration(recordSeconds), NtnTheme.type.body.copy(fontFamily = NtnTheme.type.number.fontFamily))
                LiveWaveform(levels, moving = !recordFull, on = colors.text, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                if (locked) {
                    // Registrazione bloccata: si annulla qui, o si invia col pulsante a destra.
                    NtnText(
                        tr(R.string.annulla),
                        NtnTheme.type.body,
                        Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(role = Role.Button) { onRecordEnd(true) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        color = colors.danger,
                        maxLines = 1,
                    )
                    if (onToggleOnce != null) OnceButton(once, onToggleOnce) else Spacer(Modifier.width(8.dp))
                } else {
                    NtnText(
                        if (cancelling) tr(R.string.rilascia_per_annullare) else tr(R.string.scorri_per_annullare),
                        NtnTheme.type.bodySmall,
                        color = if (cancelling) colors.danger else colors.textSecondary,
                    )
                }
            }
        } else FormatMenu(field.state, Modifier.weight(1f)) { menu -> BasicTextField(
            state = field.state,
            // Le immagini che arrivano dalla tastiera o dal menu "Incolla" del campo di testo.
            modifier = menu.focusRequester(fieldFocus).contentReceiver(
                object : ReceiveContentListener {
                    override fun onReceive(transferableContent: TransferableContent): TransferableContent? {
                        if (!transferableContent.hasMediaType(MediaType.Image)) return transferableContent
                        return transferableContent.consume { item ->
                            val uri = item.uri
                            if (uri != null) onPasteImage(uri)
                            uri != null
                        }
                    }
                },
            ),
            textStyle = NtnTheme.type.body.copy(color = colors.text),
            cursorBrush = SolidColor(colors.text),
            inputTransformation = ReplacedFormat,
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            decorator = TextFieldDecorator { inner ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .background(colors.raised, RoundedCornerShape(28.dp))
                        .padding(start = if (attachItems.isEmpty()) 24.dp else 4.dp, end = if (keyboardOpen == null) 24.dp else 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (attachItems.isNotEmpty()) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { attachOpen = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            PlusIcon()
                            if (attachOpen) NtnMenu(attachItems, onDismiss = { attachOpen = false })
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    Box(Modifier.weight(1f).padding(vertical = 16.dp), contentAlignment = Alignment.CenterStart) {
                        if (text.isEmpty()) NtnText(placeholder.ifBlank { tr(R.string.messaggio) }, NtnTheme.type.body, color = colors.textSecondary, maxLines = 1)
                        inner()
                    }
                    if (keyboardOpen != null) {
                        val label = tr(if (keyboardOpen) R.string.bot_nascondi_risposte else R.string.bot_mostra_risposte)
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onToggleKeyboard)
                                .named(label),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (keyboardOpen) ChevronIcon(colors.text, Modifier.rotate(90f)) else KeyboardIcon()
                        }
                    }
                }
            },
        ) }
        if (locked) {
            Box(
                Modifier
                    .size(56.dp)
                    .squeezed(squeeze)
                    .background(colors.inverse)
                    .clickable(sendTouches, LocalIndication.current, role = Role.Button) { onRecordEnd(false) },
                contentAlignment = Alignment.Center,
            ) {
                SendIcon(colors.onInverse)
            }
        } else if (canSend || !canRecord) {
            Box(
                Modifier
                    .size(56.dp)
                    .squeezed(squeeze)
                    .background(if (canSend) colors.inverse else colors.raised)
                    .clickable(sendTouches, LocalIndication.current, enabled = canSend, role = Role.Button, onClick = onSend),
                contentAlignment = Alignment.Center,
            ) {
                SendIcon(if (canSend) colors.onInverse else colors.idle)
            }
        } else {
            val switchLabel = tr(if (filming) R.string.passa_ai_vocali else R.string.passa_ai_videomessaggi)
            Box(Modifier.size(56.dp)) {
                // Mentre si tiene premuto: il lucchetto sopra il microfono, da raggiungere scorrendo in su.
                if (recording) {
                    val reach = (-dragY / lockDistance).coerceIn(0f, 1f)
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = (-88).dp)
                            .graphicsLayer { translationY = dragY * 0.5f }
                            .size(width = 44.dp, height = 68.dp)
                            .background(colors.raised, RoundedCornerShape(22.dp)),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        LockIcon(if (reach >= 1f) colors.text else colors.textSecondary, Modifier.padding(top = 10.dp))
                    }
                }
                Box(
                    Modifier
                        .size(56.dp)
                        .squeezed(squeeze)
                        .background(if (recording) NothingRed else colors.inverse)
                        // Con il lettore di schermo non si può tenere premuto: un tocco avvia la registrazione già bloccata.
                        .semantics {
                            role = Role.Button
                            onClick {
                                if (latestStart()) locked = true
                                true
                            }
                            customActions = listOf(
                                CustomAccessibilityAction(switchLabel) {
                                    latestToggle()
                                    true
                                },
                            )
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                down.consume()
                                // Rilasciato subito: è un tocco, e cambia tra vocale e videomessaggio.
                                val tapped = withTimeoutOrNull(HOLD_MS) {
                                    var released: Boolean? = null
                                    while (released == null) {
                                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                        released = when {
                                            change == null || (!change.pressed && change.isConsumed) -> false
                                            !change.pressed -> true
                                            else -> null
                                        }
                                        change?.consume()
                                    }
                                    released
                                }
                                if (tapped != null) {
                                    if (tapped) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        latestToggle()
                                    }
                                    return@awaitEachGesture
                                }
                                if (!latestStart()) return@awaitEachGesture
                                dragX = 0f
                                dragY = 0f
                                // Android può interrompere il gesto (per esempio con il gesto Home): arriva come un
                                // rilascio già consumato. Non è una scelta di chi registra, quindi non si invia.
                                var interrupted = false
                                while (true) {
                                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                    if (change == null || (!change.pressed && change.isConsumed)) {
                                        interrupted = true
                                        break
                                    }
                                    dragX = (change.position.x - down.position.x).coerceAtMost(0f)
                                    dragY = (change.position.y - down.position.y).coerceAtMost(0f)
                                    change.consume()
                                    // Scorso in su senza andare verso sinistra: la registrazione resta accesa.
                                    if (dragY < -lockDistance && dragX > -cancelDistance) {
                                        locked = true
                                        dragX = 0f
                                        dragY = 0f
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        return@awaitEachGesture
                                    }
                                    if (!change.pressed) break
                                }
                                if (interrupted && dragX >= -cancelDistance) {
                                    // La registrazione resta accesa e bloccata: si decide se inviarla o annullarla.
                                    locked = true
                                } else {
                                    latestEnd(dragX < -cancelDistance)
                                }
                                dragX = 0f
                                dragY = 0f
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val tint = if (recording) Color.White else colors.onInverse
                    if (filming) FilmIcon(tint) else MicIcon(tint)
                }
            }
        }
    }
}
