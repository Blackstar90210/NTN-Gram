package it.ntngram.app

import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.key
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.GroupedRows
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.tdlib.Authorization
import it.ntngram.app.tdlib.ChatAction
import it.ntngram.app.tdlib.ChatKind
import it.ntngram.app.tdlib.Connection
import it.ntngram.app.tdlib.Diag
import it.ntngram.app.tdlib.LinkKind
import it.ntngram.app.tdlib.ManagedKind
import it.ntngram.app.tdlib.LinkTarget
import it.ntngram.app.tdlib.TelegramStatus
import it.ntngram.app.tdlib.TextLink
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import it.ntngram.app.designsystem.DialogButton
import it.ntngram.app.designsystem.NtnDialog

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.fixKeyboardInsets()
        val app = application as NtnGramApp
        setContent {
            val dark = appInDarkTheme(app)
            val saver by app.saver.on.collectAsState()
            // Il telefono può comunque decidere un'altra frequenza. 0 = sceglie lui.
            LaunchedEffect(saver) {
                window.attributes = window.attributes.apply { preferredRefreshRate = if (saver) 60f else 0f }
            }
            // Le icone della barra di stato seguono il tema scelto, non solo quello del telefono.
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            NtnTheme(dark = dark) {
                Root(app)
            }
        }
        if (savedInstanceState == null) openRequestedChat(intent)
    }

    // Un aggiornamento chiesto e rimasto a metà riprende qui.
    override fun onStart() {
        super.onStart()
        (application as NtnGramApp).updates.resume()
    }

    // Una notifica toccata con l'app già aperta arriva qui.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequestedChat(intent)
    }

    private fun openRequestedChat(intent: Intent) {
        when (intent.action) {
            // Un link di Telegram toccato in un'altra app.
            Intent.ACTION_VIEW -> intent.data?.toString()?.let(LinkRequest::request)
            // "Condividi con NTN-Gram": testo o immagine.
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                val image = if (intent.type?.startsWith("image/") == true) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
                } else {
                    null
                }
                if (text != null || image != null) ShareRequest.start(ShareRequest.Payload(text, image))
            }
        }
        // La scorciatoia "Chat da leggere" dell'icona.
        if (intent.getBooleanExtra(EXTRA_SHOW_UNREAD, false)) ListRequest.showToRead()
        val chatId = intent.getLongExtra(EXTRA_CHAT_ID, 0L)
        val accounts = (application as NtnGramApp).accounts
        // Una chat senza account è del primo: le notifiche di quando ce n'era uno solo non lo dicevano.
        val slot = when (val number = intent.getIntExtra(EXTRA_ACCOUNT, if (chatId != 0L) 0 else -1)) {
            -1 -> null
            EXTRA_FIRST_ACCOUNT -> accounts.first
            else -> accounts.byNumber(number)
        } ?: return
        if (chatId != 0L) {
            OpenChatRequest.request(chatId, intent.getIntExtra(EXTRA_TOPIC_ID, 0), intent.getLongExtra(EXTRA_FOCUS_MESSAGE, 0L), slot.number)
        }
        accounts.switchTo(slot)
    }
}

// Sceglie la pagina in base allo stato dell'accesso di TDLib.
@Composable
private fun Root(app: NtnGramApp) {
    val slot by app.accounts.active.collectAsState()
    // Cambiando account si riparte dalla sua lista delle chat: niente di quello che era aperto passa all'altro.
    key(slot.number) { AccountRoot(app, slot) }
    // La risposta a "Cerca aggiornamenti".
    UpdateDialog()
}

private const val INSIDE = "dentro"

@Composable
private fun AccountRoot(app: NtnGramApp, slot: AccountSlot) {
    val telegram = slot.telegram
    val status by telegram.status.collectAsState()
    val auth = status.authorization
    // Accendendo o spegnendo le chat segrete TDLib si riavvia: dopo si ritrova la pagina che era aperta.
    val inside = rememberSaveableStateHolder()
    LaunchedEffect(auth) {
        if (auth == Authorization.LoggingOut || auth == Authorization.WaitPhoneNumber) inside.removeState(INSIDE)
    }
    val cancelAdding: (() -> Unit)? = if (app.accounts.isPending(slot)) app.accounts::cancelAdding else null
    BackHandler(enabled = cancelAdding != null) { cancelAdding?.invoke() }
    CompositionLocalProvider(LocalCancelAdding provides cancelAdding) { AccountPages(app, slot, status, inside) }
}

@Composable
private fun AccountPages(app: NtnGramApp, slot: AccountSlot, status: TelegramStatus, inside: SaveableStateHolder) {
    val telegram = slot.telegram
    val auth = status.authorization
    // "Cambia numero" riporta alla pagina del numero finché TDLib non cambia stato.
    var changingNumber by remember(auth) { mutableStateOf(false) }
    val showPhone = { changingNumber = true }

    when {
        auth == Authorization.WaitPhoneNumber || changingNumber ->
            PhoneScreen(telegram, onSubmitted = { changingNumber = false })
        auth is Authorization.WaitCode -> CodeScreen(telegram, auth, onChangeNumber = showPhone)
        auth is Authorization.WaitPassword -> PasswordScreen(telegram, auth)
        auth == Authorization.Ready -> inside.SaveableStateProvider(INSIDE) { SignedIn(app, slot, status) }
        auth == Authorization.WaitEmail || auth == Authorization.WaitRegistration ||
            auth == Authorization.WaitOtherDevice || auth == Authorization.Other ->
            UnsupportedScreen(auth, onChangeNumber = showPhone)
        else -> StatusScreen(status)
    }
}

// Dopo l'accesso: la lista chat, e le impostazioni dal pulsante del profilo.
@Composable
private fun SignedIn(app: NtnGramApp, slot: AccountSlot, status: TelegramStatus) {
    val offline = rememberOffline(status.connection)
    val telegram = slot.telegram
    val scope = rememberCoroutineScope()
    val chatActions = rememberChatListActions(
        { chatId, action, readUpTo ->
            // Di una chat segreta chiusa non resta nemmeno la bozza.
            if (action == ChatAction.Delete && telegram.isSecret(chatId)) slot.drafts.forget(chatId)
            telegram.chatAction(chatId, action, readUpTo)
        },
        telegram::lastMessageId,
        telegram::reorderPinned,
        mute = { chatId, seconds -> scope.launch { runCatching { telegram.setChatMute(chatId, seconds) } } },
    )
    CommitWaitingAction(chatActions)
    // Le liste con lo swipe che si può ancora annullare già applicato.
    val liveChats = telegram.chats.collectAsState()
    val liveArchived = telegram.archivedChats.collectAsState()
    val lists = remember {
        derivedStateOf {
            val (main, archive) = chatActions.settling.applyTo(liveChats.value, liveArchived.value)
            chatActions.waiting.applyTo(main, archive)
        }
    }
    val chats by remember { derivedStateOf { lists.value.first } }
    val archived by remember { derivedStateOf { lists.value.second } }
    var showArchive by rememberSaveable { mutableStateOf(false) }
    // La creazione di un gruppo o di un canale, da "Gestiti".
    var newChat by rememberSaveable { mutableStateOf<ManagedKind?>(null) }
    // La gestione aperta da "Gestiti": la chat di un gruppo o di un canale, oppure l'utente di un bot.
    var managedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var managedIsBot by rememberSaveable { mutableStateOf(false) }
    val files by telegram.files.collectAsState()
    val filesState = telegram.files.collectAsState()
    val showPhotos by app.avatars.photos.collectAsState()
    var showAccount by rememberSaveable { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    // Se non è 0 la ricerca è dentro quella chat sola (dal menu della chat).
    var searchChatId by rememberSaveable { mutableStateOf(0L) }
    // L'argomento da cui si è aperta quella ricerca, per tornarci.
    var searchTopicId by rememberSaveable { mutableStateOf<Int?>(null) }
    var openChatId by rememberSaveable { mutableStateOf<Long?>(null) }
    var profileChatId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Gruppo diviso in argomenti aperto sulla lista degli argomenti, e argomento aperto.
    var topicsChatId by rememberSaveable { mutableStateOf<Long?>(null) }
    var openTopicId by rememberSaveable { mutableStateOf<Int?>(null) }
    // Gli argomenti aperti dalla ricerca stanno sopra di lei; altrimenti è la ricerca a stare sopra.
    var topicsOverSearch by rememberSaveable { mutableStateOf(false) }
    // Le schede da cui si è aperta un'altra scheda o una chat, dalla prima all'ultima (vedi ReturnPlaces.kt).
    var returnPlaces by rememberSaveable(stateSaver = ReturnPlacesSaver) { mutableStateOf(emptyList<ReturnPlace>()) }
    // Il messaggio da mostrare aprendo la chat dalla ricerca, 0 se si apre normalmente.
    var openFocusId by rememberSaveable { mutableStateOf(0L) }
    var section by rememberSaveable { mutableStateOf(HomeSection.Chats) }
    val chatId = openChatId

    val context = LocalContext.current

    fun forgetReturn() {
        returnPlaces = emptyList()
    }

    // Apre una chat; un gruppo con argomenti si apre sulla lista degli argomenti. I Messaggi salvati
    // si aprono come chat solo da qui: showChat porta invece alla pagina dei box.
    fun openAsChat(id: Long, messageId: Long = 0L) {
        forgetReturn()
        openTopicId = null
        openFocusId = messageId
        if (telegram.isForum(id)) {
            topicsChatId = id
            topicsOverSearch = showSearch
            openChatId = null
        } else {
            openChatId = id
        }
    }

    fun showChat(id: Long, messageId: Long = 0L) {
        // Un messaggio preciso (ricerca, barra del vocale) si mostra al suo posto nella chat.
        if (messageId != 0L || (chats + archived).none { it.id == id && it.kind == ChatKind.Saved }) {
            openAsChat(id, messageId)
            return
        }
        forgetReturn()
        openChatId = null
        openTopicId = null
        openFocusId = 0L
        topicsChatId = null
        profileChatId = null
        showSearch = false
        showAccount = false
        showArchive = false
        newChat = null
        managedId = null
        section = HomeSection.Saved
    }

    // Apre una scheda sopra quello che c'è: da un'altra scheda, "indietro" riporta a quella.
    fun openProfile(id: Long) {
        // La propria "scheda" sono i Messaggi salvati.
        if ((chats + archived).any { it.id == id && it.kind == ChatKind.Saved }) {
            showChat(id)
            return
        }
        val from = profileChatId
        if (from != null && from != id) returnPlaces = returnPlaces + ReturnPlace(from, openChatId, openTopicId, openFocusId, openedChat = false)
        profileChatId = id
    }
    fun closeProfile() {
        val back = returnPlaces.behindProfile()
        if (back != null) returnPlaces = returnPlaces.dropLast(1)
        profileChatId = back?.profile
    }
    // Chiude tutte le schede aperte sopra la chat (o la lista) che c'è sotto.
    fun closeProfiles() {
        returnPlaces = returnPlaces.dropLastWhile { !it.openedChat }
        profileChatId = null
    }
    // Il cerchio "Messaggi" di una scheda: i messaggi con quella persona o di quel gruppo.
    fun openMessages(id: Long) {
        // La chat è già qui sotto: basta chiudere la scheda.
        if (id == openChatId || id == topicsChatId && openChatId == null) {
            closeProfiles()
            return
        }
        val places = returnPlaces + ReturnPlace(id, openChatId, openTopicId, openFocusId, openedChat = true)
        profileChatId = null
        showChat(id)
        if (openChatId == id) returnPlaces = places
    }

    // "Vai al messaggio" dalla scheda: la chat (o l'argomento) si apre su quel messaggio; indietro riporta alla scheda.
    fun openOrigin(id: Long, messageId: Long, topicId: Int) {
        scope.launch {
            val topicReady = topicId != 0 && telegram.isForum(id) &&
                withTimeoutOrNull(3_000) { telegram.prepareTopic(id, topicId) } == true
            // Nel frattempo si può essere usciti dalla scheda.
            if (profileChatId != id) return@launch
            returnPlaces = returnPlaces + ReturnPlace(id, openChatId, openTopicId, openFocusId, openedChat = true)
            openTopicId = if (topicReady) topicId else null
            openFocusId = messageId
            openChatId = id
            profileChatId = null
        }
    }

    // Se l'inoltro riesce si va alla chat scelta.
    fun forward(from: Long, messageIds: List<Long>, to: Long) {
        scope.launch {
            val error = telegram.forwardMessages(from, messageIds, to)
            if (error == null) {
                if (to != from) showChat(to)
            } else {
                android.widget.Toast.makeText(context, tr(R.string.inoltro_non_riuscito, error), android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    // Una chat chiesta da una notifica si apre sopra tutto il resto.
    val requestedChat by OpenChatRequest.request.collectAsState()
    LaunchedEffect(requestedChat) {
        // Quella di un altro account la apre la sua pagina, che sta per comparire.
        requestedChat?.takeIf { it.account == null || it.account == slot.number }?.let { request ->
            OpenChatRequest.consume()
            // In "scope" e non qui: consumare la richiesta fa ripartire questo effetto, che annullerebbe
            // l'attesa dell'argomento. Se Telegram non risponde in 3 secondi si apre la lista degli argomenti.
            scope.launch {
                val topicReady = request.topicId != 0 && telegram.isForum(request.chatId) &&
                    withTimeoutOrNull(3_000) { telegram.prepareTopic(request.chatId, request.topicId) } == true
                profileChatId = null
                showSearch = false
                showAccount = false
                showArchive = false
                newChat = null
                managedId = null
                topicsChatId = null
                forgetReturn()
                // Una notifica di un argomento apre l'argomento; indietro si torna alla lista degli argomenti.
                if (topicReady) {
                    openFocusId = request.messageId
                    topicsChatId = request.chatId
                    openTopicId = request.topicId
                    openChatId = request.chatId
                } else {
                    showChat(request.chatId, request.messageId)
                }
            }
        }
    }

    // Un link toccato in un messaggio: le chat Telegram si aprono qui, il resto con le app del telefono.
    fun openChatOf(load: suspend () -> Long, fallback: String?) {
        scope.launch {
            runCatching { load() }
                .onSuccess {
                    profileChatId = null
                    showChat(it)
                }
                .onFailure { fallback?.let { openExternal(context, it) } }
        }
    }
    // Il bot ufficiale di Telegram che crea gli altri bot; "indietro" riporta a "Gestiti".
    fun openBotFather() {
        scope.launch {
            runCatching { telegram.publicChat("BotFather") }
                .onSuccess { showChat(it) }
                .onFailure { longToast(context, tr(R.string.botfather_non_trovato)) }
        }
    }
    // Il canale di NTN-Gram, da Informazioni; "indietro" riporta lì.
    fun openChannel() {
        scope.launch {
            runCatching { telegram.publicChat(CHANNEL) }
                .onSuccess { showChat(it) }
                .onFailure { longToast(context, tr(R.string.canale_telegram_non_trovato)) }
        }
    }
    // Un risultato della ricerca: nei gruppi con argomenti si apre l'argomento del messaggio, non la lista.
    fun openFound(chat: Long, message: Long, topic: Int) {
        scope.launch {
            if (topic != 0 && telegram.isForum(chat) && telegram.prepareTopic(chat, topic)) {
                // La lista degli argomenti non si apre sotto: indietro si torna alla ricerca.
                forgetReturn()
                openFocusId = message
                openTopicId = topic
                openChatId = chat
            } else {
                showChat(chat, message)
            }
        }
    }

    // Un invito in attesa di conferma: si entra solo se chi usa l'app lo dice.
    var invite by remember { mutableStateOf<LinkTarget.Invite?>(null) }
    // Apre un link di Telegram dentro l'app. openOutside: se NTN-Gram non lo sa aprire lo passa al telefono
    // (non si fa per i link arrivati da fuori, altrimenti tornerebbero qui all'infinito).
    fun openTelegramLink(url: String, openOutside: Boolean) {
        scope.launch {
            when (val target = runCatching { telegram.resolveLink(url) }.getOrNull()) {
                is LinkTarget.Chat -> {
                    profileChatId = null
                    showSearch = false
                    showAccount = false
                    showArchive = false
                    newChat = null
                    managedId = null
                    // Un link arrivato da fuori riparte da capo; uno toccato in un argomento ci ritorna.
                    if (!openOutside) topicsChatId = null
                    if (target.topicId != 0 && telegram.isForum(target.chatId)) {
                        OpenChatRequest.request(target.chatId, target.topicId)
                    } else {
                        showChat(target.chatId, target.messageId)
                    }
                }
                is LinkTarget.Invite -> invite = target
                else -> {
                    if (openOutside) {
                        openExternal(context, url)
                    } else {
                        android.widget.Toast.makeText(context, tr(R.string.ntn_gram_non_sa_ancora), android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }
    // Link toccati fuori dall'app, anche con l'app chiusa: aspettano che l'accesso sia pronto.
    val requestedLink by LinkRequest.url.collectAsState()
    LaunchedEffect(requestedLink) {
        requestedLink?.let { url ->
            LinkRequest.consume()
            openTelegramLink(url, openOutside = false)
        }
    }
    // Quello che un'altra app ha condiviso: prima si sceglie la chat.
    val sharePayload by ShareRequest.payload.collectAsState()
    val shareTarget by ShareRequest.target.collectAsState()
    LaunchedEffect(shareTarget) {
        shareTarget?.let {
            profileChatId = null
            showSearch = false
            showAccount = false
            showArchive = false
            newChat = null
            managedId = null
            topicsChatId = null
            openAsChat(it)
        }
    }

    val onLink: (TextLink) -> Unit = { link ->
        when (link.kind) {
            LinkKind.Mention -> if (link.userId != 0L) {
                openChatOf({ telegram.privateChat(link.userId) }, null)
            } else {
                openChatOf({ telegram.publicChat(link.target) }, "https://t.me/${link.target.removePrefix("@")}")
            }
            LinkKind.Hashtag -> {
                searchQuery = link.target
                searchChatId = 0L
                searchTopicId = null
                openChatId = null
                profileChatId = null
                forgetReturn()
                topicsOverSearch = false
                showSearch = true
            }
            LinkKind.Url -> {
                if (isTelegramLink(link.target)) {
                    openTelegramLink(webUri(link.target), openOutside = true)
                } else {
                    openExternal(context, webUri(link.target))
                }
            }
            LinkKind.Email -> openExternal(context, "mailto:${link.target}")
            LinkKind.Phone -> openExternal(context, "tel:${link.target}")
        }
    }

    invite?.let { pending ->
        NtnDialog(
            title = tr(R.string.unirsi_a, pending.title),
            text = if (pending.members == 1) tr(R.string.n1_membro_entrando) else if (pending.members > 1) tr(R.string.membri_entrando_il_gruppo_vedra, pending.members) else tr(R.string.entrando_il_gruppo_vedra_il),
            buttons = listOf(
                DialogButton(tr(R.string.unisciti)) {
                    scope.launch {
                        runCatching { telegram.joinInvite(pending.link) }
                            .onSuccess {
                                if (it != 0L) {
                                    showChat(it)
                                } else {
                                    android.widget.Toast.makeText(context, tr(R.string.richiesta_di_ingresso_inviata), android.widget.Toast.LENGTH_LONG).show()
                                }
                            }
                            .onFailure {
                                android.widget.Toast.makeText(context, tr(R.string.non_e_stato_possibile_entrare), android.widget.Toast.LENGTH_LONG).show()
                            }
                    }
                },
                DialogButton(tr(R.string.annulla)) {},
            ),
            onDismiss = { invite = null },
        )
    }

    // Con le notifiche attive, la prima volta Android chiede il permesso di mostrarle.
    val notificationsOn by app.notificationsSetting.enabled.collectAsState()
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(notificationsOn) {
        if (!notificationsOn) return@LaunchedEffect
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Una volta sola, dopo l'accesso: il testo dei messaggi a schermo bloccato lo decide l'utente.
    val askedLock by app.notificationsSetting.askedLock.collectAsState()
    if (!askedLock) {
        NtnDialog(
            title = tr(R.string.testo_a_schermo_bloccato),
            text = tr(R.string.le_notifiche_possono_mostrare_il),
            buttons = listOf(
                DialogButton(tr(R.string.mostra_testo)) { app.notificationsSetting.setHideOnLock(false) },
                DialogButton(tr(R.string.nascondi_testo)) { app.notificationsSetting.setHideOnLock(true) },
            ),
            onDismiss = { app.notificationsSetting.markAsked() },
        )
    }

    // "Chat da leggere" dall'icona: torna alla lista, sezione Chat (il filtro lo accende la lista).
    val wantsToRead by ListRequest.toRead.collectAsState()
    LaunchedEffect(wantsToRead) {
        if (!wantsToRead) return@LaunchedEffect
        profileChatId = null
        showSearch = false
        showAccount = false
        showArchive = false
        newChat = null
        managedId = null
        openChatId = null
        topicsChatId = null
        forgetReturn()
        section = HomeSection.Chats
    }
    val profileId = profileChatId
    val topicsId = topicsChatId
    val managed = managedId
    val screen = when {
        sharePayload != null && shareTarget == null -> Screen.Share
        profileId != null -> Screen.Profile(profileId, returnPlaces.size)
        chatId != null -> Screen.Chat(chatId, openTopicId, openFocusId, returnPlaces.size)
        showSearch && !(topicsId != null && topicsOverSearch) -> Screen.Search
        topicsId != null -> Screen.Topics(topicsId)
        newChat != null -> Screen.NewChat
        managed != null -> Screen.Managed(managed, managedIsBot)
        showAccount -> Screen.Settings
        showArchive -> Screen.Archive
        else -> Screen.Home
    }

    // La guida alle funzioni: a quale passo è, -1 se è chiusa. Aspetta la lista delle chat e la domanda sul testo a
    // schermo bloccato; chiusa senza finirla, torna alla prossima apertura dell'app.
    var guideStep by rememberSaveable { mutableStateOf(if (app.guide.on.value) 0 else -1) }
    val guideOn by app.guide.on.collectAsState()
    val guideAgain by app.guide.restart.collectAsState()
    LaunchedEffect(guideAgain) {
        if (!guideAgain) return@LaunchedEffect
        app.guide.started()
        showAccount = false
        guideStep = 0
    }
    val guideOpen = guideStep >= 0 && askedLock && screen == Screen.Home
    LaunchedEffect(guideOpen) { if (guideOpen) section = HomeSection.Chats }
    val guideSpots = remember { mutableStateMapOf<GuideSpot, Rect>() }

    // Le liste ricordano a che punto erano mentre sopra è aperta una chat; chiudendo la pagina si riparte da capo.
    val pages = rememberSaveableStateHolder()
    LaunchedEffect(showSearch) { if (!showSearch) pages.removeState(KEEP_SEARCH) }
    LaunchedEffect(showArchive) { if (!showArchive) pages.removeState(KEEP_ARCHIVE) }
    LaunchedEffect(topicsId) { if (topicsId == null) pages.removeState(KEEP_TOPICS) }
    LaunchedEffect(showAccount) { if (!showAccount) pages.removeState(KEEP_SETTINGS) }
    // Aprendo la chat dalla gestione, "indietro" ritrova la pagina com'era; chiusa la gestione si dimentica.
    var keptManaged by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(managed) {
        val key = managed?.let(::managedKey)
        keptManaged?.takeIf { it != key }?.let(pages::removeState)
        keptManaged = key
    }
    // Una scheda si ricorda (pagina, punto, elenchi) finché ci si può tornare.
    val sharedLists = remember { HashMap<String, SharedLists>() }
    var keptProfiles by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    val profileKeys = returnPlaces.profileKeys(profileId)
    LaunchedEffect(profileKeys) {
        keptProfiles.filter { it !in profileKeys }.forEach {
            pages.removeState(it)
            sharedLists.remove(it)
        }
        keptProfiles = ArrayList(profileKeys)
    }

    // Per il registro diagnostico: da quale pagina a quale si passa (solo id, mai nomi).
    LaunchedEffect(screen) {
        Diag.log(
            "Pagina: " + when (val s = screen) {
                is Screen.Chat -> "chat ${s.id}" + (s.topicId?.let { tr(R.string.argomento, it) } ?: "")
                is Screen.Topics -> "argomenti di ${s.id}"
                is Screen.Profile -> "scheda di ${s.id}"
                else -> s::class.simpleName.orEmpty()
            },
        )
    }

    val voicePlayer = app.voicePlayer
    // Senza la notifica niente potrebbe fermare un vocale dopo aver chiuso l'app.
    val activity = LocalActivity.current
    DisposableEffect(voicePlayer) {
        onDispose { if (activity?.isFinishing != false && !app.voices.notification.value) voicePlayer.stop() }
    }
    KeepScreenOn(voicePlayer.playing)
    ApkInstallDialog()
    // La barra del vocale scende dall'alto in dissolvenza e le pagine scorrono giù con lei: le pagine
    // hanno già lo spazio della barra di stato, quindi salgono di quanto quello spazio vale.
    val density = LocalDensity.current
    val topInset = WindowInsets.safeDrawing.getTop(density)
    val barHeight = topInset + with(density) { 72.dp.roundToPx() }
    val voiceBar = voicePlayer.fileId != null
    val barShown by animateFloatAsState(if (voiceBar) 1f else 0f, tween(280, easing = PageEasing), label = "barra vocale")
    val voiceText by app.voices.text.collectAsState()
    CompositionLocalProvider(
        LocalFiles provides filesState,
        LocalDownload provides app.transfers::download,
        LocalCustomEmojis provides telegram.customEmojis,
        LocalCancelDownload provides app.transfers::cancel,
        LocalShowPhotos provides showPhotos,
        LocalVoicePlayer provides voicePlayer,
        LocalOffline provides offline,
        LocalTranscriber provides app.transcriber,
        LocalVoiceText provides voiceText,
        LocalGuideSpots provides if (guideOpen) guideSpots else null,
    ) {
        Box(Modifier.fillMaxSize().background(NtnTheme.colors.background)) {
            Box(
                Modifier
                    .fillMaxSize()
                    // Con la guida aperta il lettore di schermo legge solo lei.
                    .then(if (guideOpen) Modifier.clearAndSetSemantics {} else Modifier)
                    .layout { measurable, constraints ->
                        val top = (barHeight * barShown).roundToInt() - (topInset * barShown).roundToInt()
                        val height = (constraints.maxHeight - top).coerceAtLeast(0)
                        val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, top) }
                    },
            ) {
                AnimatedContent(
                    screen,
                    transitionSpec = { pageTransition(forward = targetState.depth > initialState.depth) },
                    label = "pagine",
                ) { target ->
                    val keep = target.keep
                    val show: @Composable (@Composable () -> Unit) -> Unit = { content ->
                        if (keep != null) pages.SaveableStateProvider(keep, content) else content()
                    }
                    show { when (target) {
                        // Una chat aperta dalla ricerca, chiusa, riporta alla ricerca.
                        is Screen.Chat -> {
                            val conversation = remember(target.id, target.topicId, target.focusId) { telegram.openChat(target.id, target.topicId, target.focusId) }
                            DisposableEffect(conversation) { onDispose { conversation.close() } }
                            val conversationState by conversation.state.collectAsState()
                            val close = {
                                telegram.forgetBotStart(target.id)
                                val back = returnPlaces.behindChat()
                                openChatId = back?.chat
                                openTopicId = back?.topic
                                openFocusId = back?.focus ?: 0L
                                if (back != null) profileChatId = back.profile
                                returnPlaces = if (back != null) returnPlaces.dropLast(1) else emptyList()
                            }
                            BackHandler(onBack = close)
                            val chatMuted = (chats + archived).firstOrNull { it.id == target.id }?.muted ?: false
                            val topicId = target.topicId
                            val muted = if (topicId != null) conversationState.topicMuted else chatMuted
                            ConversationScreen(
                                conversation,
                                files,
                                app.transfers::download,
                                muted = muted,
                                inTopic = topicId != null,
                                onMute = { seconds ->
                                    scope.launch {
                                        runCatching {
                                            if (topicId != null) telegram.setTopicMute(target.id, topicId, seconds) else telegram.setChatMute(target.id, seconds)
                                        }
                                    }
                                },
                                onOpenProfile = { profileChatId = target.id },
                                onOpenSender = { sender, backTo ->
                                    scope.launch {
                                        runCatching { telegram.senderChat(sender) }.onSuccess { id ->
                                            // Nel frattempo si può essere usciti dalla chat.
                                            if (openChatId == target.id && profileChatId == null) {
                                                // Tornando, la chat si riapre sul messaggio toccato.
                                                openFocusId = backTo
                                                openProfile(id)
                                            }
                                        }
                                    }
                                },
                                onSearch = {
                                    // Cerca solo in questa chat: la chat si chiude e si apre la ricerca.
                                    searchChatId = target.id
                                    searchTopicId = target.topicId
                                    searchQuery = ""
                                    openChatId = null
                                    openTopicId = null
                                    openFocusId = 0L
                                    forgetReturn()
                                    topicsOverSearch = false
                                    showSearch = true
                                },
                                onLink = onLink,
                                forwardChats = (chats + archived).filter { it.canSend && it.secret == null },
                                forwardTopChats = telegram::topChatIds,
                                onForward = { messageIds, toChatId -> forward(target.id, messageIds, toChatId) },
                                onBack = close,
                            )
                        }
                        // Dagli argomenti si torna alla lista chat; un argomento chiuso riporta qui.
                        is Screen.Topics -> {
                            val topicList = remember(target.id) { telegram.openTopics(target.id) }
                            DisposableEffect(topicList) { onDispose { topicList.close() } }
                            BackHandler { topicsChatId = null }
                            TopicsScreen(
                                topicList,
                                onOpenTopic = {
                                    openTopicId = it
                                    openFocusId = 0L
                                    openChatId = target.id
                                },
                                onOpenProfile = { profileChatId = target.id },
                                onMute = { topic, seconds ->
                                    scope.launch {
                                        runCatching { telegram.setTopicMute(target.id, topic.id, seconds) }
                                        topicList.refresh()
                                    }
                                },
                                onBack = { topicsChatId = null },
                            )
                        }
                        // Dalla scheda si torna dov'era aperta; toccando un membro si apre la sua scheda, e il
                        // cerchio "Messaggi" porta alla chat: indietro da lì si torna alla scheda.
                        is Screen.Profile -> {
                            BackHandler { closeProfile() }
                            ChatProfileScreen(
                                telegram,
                                target.id,
                                files,
                                app.transfers::download,
                                shared = remember(target) {
                                    sharedLists.getOrPut(profileKey(target.id, target.level)) {
                                        SharedLists(SharedGallery { only, from -> telegram.sharedMedia(target.id, only, from) })
                                    }
                                },
                                onOpenMessages = { openMessages(target.id) },
                                onShowMessage = { messageId, topicId -> openOrigin(target.id, messageId, topicId) },
                                // Chiusa la chat segreta non c'è più niente da mostrare: si torna alla lista.
                                onCloseSecret = {
                                    forgetReturn()
                                    profileChatId = null
                                    openChatId = null
                                    app.actions.launch { runCatching { app.accounts.closeSecretChat(slot, target.id) } }
                                },
                                onOpenProfile = ::openProfile,
                                onLink = {
                                    closeProfiles()
                                    onLink(it)
                                },
                                onBack = ::closeProfile,
                            )
                        }
                        Screen.Share -> {
                            val payload = sharePayload
                            BackHandler { ShareRequest.clear() }
                            SharePicker(
                                chats.filter { it.canSend && it.secret == null },
                                accounts = app.accounts,
                                summary = payload?.text?.takeIf { it.isNotBlank() } ?: tr(R.string.immagine),
                                onPick = ShareRequest::choose,
                                onCancel = ShareRequest::clear,
                            )
                        }
                        Screen.Search -> {
                            val scoped = searchChatId
                            val close = {
                                showSearch = false
                                searchQuery = ""
                                searchChatId = 0L
                                // La ricerca in una chat, chiusa, riporta alla chat (o all'argomento).
                                val topic = searchTopicId
                                searchTopicId = null
                                if (scoped != 0L && topic != null) {
                                    openFocusId = 0L
                                    openTopicId = topic
                                    openChatId = scoped
                                } else if (scoped != 0L) {
                                    openAsChat(scoped)
                                }
                            }
                            BackHandler(onBack = close)
                            SearchScreen(
                                telegram,
                                query = searchQuery,
                                onQueryChange = { searchQuery = it },
                                onOpenChat = { showChat(it) },
                                onOpenMessage = { chat, message, topic -> openFound(chat, message, topic) },
                                onBack = close,
                                chatId = scoped,
                                chatTitle = (chats + archived).firstOrNull { it.id == scoped }?.title.orEmpty(),
                            )
                        }
                        Screen.Settings -> SettingsScreen(
                            telegram,
                            status,
                            app.theme,
                            app.notificationsSetting,
                            onChannel = ::openChannel,
                            onBack = { showAccount = false },
                        )
                        Screen.NewChat -> NewChatScreen(
                            telegram,
                            // Mentre la pagina si chiude il tipo non c'è già più.
                            remember { newChat ?: ManagedKind.Group },
                            app.actions,
                            onDone = {
                                newChat = null
                                managedIsBot = false
                                managedId = it
                            },
                            onBack = { newChat = null },
                        )
                        is Screen.Managed -> {
                            // Mentre si chiude, la pagina vecchia non deve chiudere quella appena aperta.
                            val close = { if (managedId == target.id) managedId = null }
                            if (target.bot) {
                                BotScreen(
                                    telegram, target.id, app.actions,
                                    onOpenChat = { openChatOf({ telegram.privateChat(target.id) }, null) },
                                    onOpenBotFather = ::openBotFather,
                                    onBack = close,
                                )
                            } else {
                                ManageScreen(telegram, target.id, app.actions, onMoved = { app.managedPins.replace(target.id, it); managedId = it }, onOpenChat = { showChat(target.id) }, onOpenMessage = { message, topic -> openFound(target.id, message, topic) }, onBack = close)
                            }
                        }
                        // Una chat aperta dalle Archiviate, chiusa, riporta alle Archiviate.
                        Screen.Archive -> {
                            BackHandler { showArchive = false }
                            ArchiveScreen(archived, chatActions, onOpenChat = { showChat(it) }, onBack = { showArchive = false })
                        }
                        Screen.Home -> {
                            val initial = status.account?.firstName?.firstOrNull()?.uppercase() ?: "·"
                            ChatListScreen(
                                telegram,
                                section,
                                onSectionChange = { section = it },
                                chats,
                                archived,
                                initial,
                                chatActions,
                                onOpenChat = { showChat(it) },
                                onOpenAsChat = { openAsChat(it) },
                                onForward = ::forward,
                                onLink = onLink,
                                onOpenArchive = { showArchive = true },
                                onOpenAccount = { showAccount = true },
                                onOpenSearch = {
                                    searchChatId = 0L
                                    searchTopicId = null
                                    showSearch = true
                                },
                                onOpenManaged = { item ->
                                    managedIsBot = item.kind == ManagedKind.Bot
                                    managedId = item.id
                                },
                                onNewChat = { newChat = it },
                                onOpenBotFather = ::openBotFather,
                            )
                        }
                    } }
                }
            }
            if (barShown > 0f) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .graphicsLayer {
                            translationY = -(1f - barShown) * barHeight
                            alpha = barShown
                        },
                ) {
                    VoiceBar(voicePlayer) { about ->
                        if (openChatId != about.chatId) showChat(about.chatId, about.messageId)
                    }
                }
            }
            // Lista chat, chat, ricerca, creazione e gestione hanno una barra in basso: lì la pastiglia la mettono loro, sopra la barra.
            OfflinePill(
                Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset() + 16.dp),
                visible = offline && screen !is Screen.Chat && screen != Screen.Home && screen != Screen.Search &&
                    screen != Screen.NewChat && screen !is Screen.Managed,
            )
            if (guideOpen) {
                Guide(
                    guideStep,
                    dontAsk = !guideOn,
                    onDontAsk = { app.guide.set(!it) },
                    onStep = { guideStep = it },
                    onClose = { guideStep = -1 },
                    onFinish = {
                        app.guide.set(false)
                        guideStep = -1
                    },
                )
            }
        }
    }
}

private const val KEEP_ARCHIVE = "archivio"
private const val KEEP_SEARCH = "ricerca"
private const val KEEP_TOPICS = "argomenti"
private const val KEEP_SETTINGS = "impostazioni"

private fun managedKey(id: Long) = "gestione $id"

// Le pagine dell'app dopo l'accesso; depth dice quanto si è "in profondità", keep con che nome
// ricorda il suo stato mentre è coperta da un'altra pagina.
private sealed class Screen(val depth: Int, val keep: String? = null) {
    data object Home : Screen(0, "home")
    data object Archive : Screen(1, KEEP_ARCHIVE)
    data object Search : Screen(1, KEEP_SEARCH)
    data object Settings : Screen(1, KEEP_SETTINGS)
    data object NewChat : Screen(1)
    data class Managed(val id: Long, val bot: Boolean) : Screen(1, managedKey(id))
    data object Share : Screen(2)
    data class Topics(val id: Long) : Screen(2, KEEP_TOPICS)
    // level: quante schede ci sono sotto (returnPlaces).
    data class Chat(val id: Long, val topicId: Int? = null, val focusId: Long = 0L, val level: Int = 0) :
        Screen(if (level > 0) 3 + 2 * level else if (topicId != null) 3 else 2)
    data class Profile(val id: Long, val level: Int = 0) : Screen(4 + 2 * level, profileKey(id, level))
}

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(NtnTheme.colors.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(48.dp))
        content()
        Spacer(Modifier.height(32.dp))
    }
}

// Mentre TDLib si avvia o si chiude dopo l'uscita.
@Composable
private fun StatusScreen(status: TelegramStatus) {
    val type = NtnTheme.type
    Page {
        NtnText("NTN-Gram", type.title, Modifier.padding(start = 16.dp))
        Spacer(Modifier.height(40.dp))
        NtnText(BuildConfig.VERSION_CODE.toString().padStart(2, '0'), type.number, Modifier.padding(start = 16.dp))
        NtnText("BUILD", type.label, Modifier.padding(start = 16.dp, top = 8.dp))
        InfoSections(status)
    }
}

// Il collegamento a Telegram, mostrato mentre TDLib si avvia o si chiude.
@Composable
fun InfoSections(status: TelegramStatus) {
    SectionLabel("Telegram")
    GroupedRows(
        buildList {
            add("TDLib" to (status.tdlibVersion ?: tr(R.string.avvio)))
            add("Server" to status.connection.label())
            add(tr(R.string.accesso) to status.authorization.label())
            status.error?.let { add(tr(R.string.errore) to it) }
        },
    )

    Spacer(Modifier.height(24.dp))
    NtnText(
        tr(R.string.questo_client_usa_le_api),
        NtnTheme.type.bodySmall,
        Modifier.padding(horizontal = 16.dp),
        color = NtnTheme.colors.textSecondary,
    )
}

internal fun Connection.label() = when (this) {
    Connection.Unknown -> "—"
    Connection.WaitingForNetwork -> tr(R.string.in_attesa_di_rete)
    Connection.Connecting -> tr(R.string.connessione)
    Connection.Updating -> tr(R.string.aggiornamento)
    Connection.Ready -> tr(R.string.connesso)
}

internal fun Authorization.label() = when (this) {
    Authorization.Starting -> tr(R.string.avvio)
    Authorization.WaitPhoneNumber -> tr(R.string.in_attesa_del_numero)
    is Authorization.WaitCode -> tr(R.string.in_attesa_del_codice)
    is Authorization.WaitPassword -> tr(R.string.in_attesa_della_password)
    Authorization.WaitEmail -> tr(R.string.in_attesa_dell_email)
    Authorization.WaitRegistration -> tr(R.string.account_da_registrare)
    Authorization.WaitOtherDevice -> tr(R.string.conferma_da_un_altro_dispositivo)
    Authorization.Ready -> tr(R.string.fatto)
    Authorization.LoggingOut -> tr(R.string.uscita_in_corso)
    Authorization.Closed -> tr(R.string.chiuso)
    Authorization.Other -> tr(R.string.stato_non_gestito)
}
