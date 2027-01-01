package it.ntngram.app

import kotlinx.coroutines.flow.flatMapLatest
import android.app.Application
import android.os.Build
import it.ntngram.app.tdlib.Connection
import it.ntngram.app.tdlib.TelegramConfig
import it.ntngram.app.tdlib.TelegramEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import java.util.Locale
import it.ntngram.app.designsystem.IconLabels
import it.ntngram.app.tdlib.Authorization
import it.ntngram.app.tdlib.Diag
import it.ntngram.app.tdlib.TdLabels

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class NtnGramApp : Application() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Per le azioni che devono finire anche se si chiude la pagina da cui partono (creare un gruppo, salvarne i dati).
    val actions = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val diagnostic: DiagnosticLog by lazy { DiagnosticLog(this) }

    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        AppText.context = base
    }

    override fun onCreate() {
        super.onCreate()
        AppText.context = this
        nameIcons()
        diagnostic.install()
        Usage.init(this)
        // Prima di tutto la rete va sotto controllo: TDLib parte offline (vedi NetworkGate).
        network.start()
        accounts.start()
        transfers.start()
        // Per Manutenzione: l'ultima volta che TDLib è stata collegata a Telegram.
        scope.launch {
            accounts.active.flatMapLatest { it.telegram.status }.map { it.connection }.distinctUntilChanged().collect {
                if (it == Connection.Ready) MaintenanceInfo.connected()
            }
        }
        // Le notifiche si mostrano da subito, anche se il processo lo ha svegliato un push.
        notificationHost.start()
        // Le scorciatoie dell'icona (Chat da leggere, Fissate) restano allineate alla lista chat.
        shortcutHost.start()
        // I widget (Non letti, Silenzia) leggono un riepilogo che l'app tiene aggiornato.
        widgetHost.start()
        Push.start(this)
        // La notifica del vocale segue le scelte nelle Impostazioni, anche mentre si ascolta.
        voiceControls.clearLeftover()
        scope.launch(Dispatchers.Main) {
            combine(voices.notification, notificationsSetting.hideOnLock) { _, _ -> }.drop(1).collect { voiceControls.changed() }
        }
        // La pulizia automatica dei file (Dati e memoria) parte appena TDLib è pronta, poi ogni 6 ore.
        scope.launch {
            accounts.active.flatMapLatest { it.telegram.status }.first { it.authorization == Authorization.Ready }
            while (true) {
                runCatching { data.cleanIfDue(accounts.shown.value.map { it.telegram }.filter { it.status.value.authorization == Authorization.Ready }) }
                runCatching { sentCopies.clean() }
                delay(6 * 3_600_000L)
            }
        }
    }

    // I nomi dei pulsanti con la sola icona, per il lettore di schermo.
    private fun nameIcons() = with(IconLabels) {
        back = tr(R.string.indietro)
        send = tr(R.string.invia)
        down = tr(R.string.vai_in_fondo)
        close = tr(R.string.chiudi)
        search = tr(R.string.cerca)
        more = tr(R.string.altre_opzioni)
        reorder = tr(R.string.trascina_per_riordinare)
        attach = tr(R.string.allega)
        record = tr(R.string.registra_un_vocale)
        film = tr(R.string.registra_un_videomessaggio)
        flip = tr(R.string.cambia_fotocamera)
        play = tr(R.string.riproduci)
        pause = tr(R.string.pausa)
        sent = tr(R.string.inviato)
        read = tr(R.string.letto)
    }

    // "Esci" da uno degli account: gli altri non si toccano.
    fun wipeAccount(slot: AccountSlot) {
        slot.wipe()
        runCatching { Widgets.forget(this, slot.number) }
        // Le trascrizioni non dicono di quale account sono: si tolgono tutte, si possono rifare.
        runCatching { transcriber.clearTranscriptions() }
        runCatching { notificationHost.forget(slot) }
        // Le copie dei file inviati, se nessun altro account ne sta ancora mandando uno.
        runCatching { if (accounts.shown.value.none { it.telegram.outgoingFiles.value.isNotEmpty() }) sentCopies.clear() }
        Diag.log("Uscita dall'account ${slot.number}: i suoi dati locali cancellati")
    }

    // "Esci" dall'unico account: tutto quello che l'app teneva, oltre al database di TDLib.
    fun wipeUserData() {
        scope.launch(Dispatchers.Main) { voicePlayer.stop() }
        runCatching { Widgets.signOut(this) }
        runCatching { transcriber.clearTranscriptions() }
        runCatching { mute.clear() }
        runCatching { notificationsSetting.reset() }
        runCatching { getSystemService(android.content.pm.ShortcutManager::class.java).removeAllDynamicShortcuts() }
        runCatching { getSystemService(android.app.NotificationManager::class.java).cancelAll() }
        runCatching { diagnostic.clear() }
        runCatching { cacheDir.listFiles()?.forEach { it.deleteRecursively() } }
        Diag.log("Uscita: dati locali dell'app cancellati")
    }

    val accounts: Accounts by lazy {
        TdLabels.savedMessages = tr(R.string.messaggi_salvati)
        TdLabels.user = tr(R.string.utente)
        TdLabels.you = tr(R.string.tu)
        TdLabels.unavailable = tr(R.string.messaggio_non_disponibile)
        TdLabels.secretChat = tr(R.string.chat_segreta)
        TdLabels.notice = ::noticeText
        Accounts(this, cipher)
    }

    // Il collegamento a Telegram, le bozze e il resto dell'account in uso. Chi resta vivo dopo un cambio di account
    // non deve tenerli da parte: si passa da accounts.
    val telegram: TelegramEngine get() = accounts.active.value.telegram
    val drafts: Drafts get() = accounts.active.value.drafts
    val managedPins: ManagedPins get() = accounts.active.value.managedPins

    val theme: ThemeSetting by lazy { ThemeSetting(this) }

    val avatars: AvatarSetting by lazy { AvatarSetting(this) }

    val forwarding: ForwardSetting by lazy { ForwardSetting(this) }

    val notificationsSetting: NotificationsSetting by lazy { NotificationsSetting(this) }

    val glyph: GlyphSetting by lazy { GlyphSetting(this) }

    val notificationHost: NotificationHost by lazy { NotificationHost(this) }

    val shortcuts: ShortcutsSetting by lazy { ShortcutsSetting(this) }

    val shortcutHost: ShortcutHost by lazy { ShortcutHost(this) }

    val mute: MuteSetting by lazy { MuteSetting(this) }

    val updates: Updates by lazy { Updates(this) }

    val widgetHost: WidgetHost by lazy { WidgetHost(this) }

    val network: NetworkGate by lazy { NetworkGate(this) }

    // Download chiesti dall'utente e file in partenza: continuano anche uscendo dall'app.
    val transfers: Transfers by lazy { Transfers(this) }

    val networkKind: NetworkKind by lazy { NetworkKind(this) }

    val saver: BatterySaver by lazy { BatterySaver(this) }

    val data: DataSetting by lazy { DataSetting(this) }

    private val cipher: LocalCipher by lazy { LocalCipher(this) }

    val sentCopies: SentCopies by lazy { SentCopies(this) }

    val transcriber: Transcriber by lazy { Transcriber(this, cipher) }

    val voices: VoiceSetting by lazy { VoiceSetting(this) }

    val maintenance: MaintenanceSetting by lazy { MaintenanceSetting(this) }

    val guide: GuideSetting by lazy { GuideSetting(this) }

    val voiceControls: VoiceControls by lazy { VoiceControls(this) }

    // Il lettore dei vocali è uno per tutta l'app: continua anche a schermo spento. Solo dal thread principale.
    val voicePlayer: VoicePlayer by lazy { VoicePlayer(this, ::queuedVoice) { voiceControls.changed() } }

    // Con l'app in background la rete è spenta: si accende il tempo di trovare e scaricare il vocale.
    private suspend fun queuedVoice(done: VoiceInfo): QueuedVoice? {
        if (!voices.queue.value) return null
        network.acquire("vocale successivo")
        try {
            val telegram = telegram
            val voice = telegram.nextVoice(done.chatId, done.topicId, done.messageId) ?: return null
            telegram.download(voice.fileId, 32)
            val path = telegram.files.mapNotNull { it[voice.fileId]?.path }.first()
            val sender = if (voice.outgoing) tr(R.string.tu) else voice.sender
            return QueuedVoice(voice.fileId, path, VoiceInfo(done.chatId, voice.messageId, done.chatTitle, sender, done.topicId)) {
                if (!voice.outgoing) telegram.markVoiceOpened(done.chatId, voice.messageId)
            }
        } finally {
            network.release(NetworkGate.SCREEN_GRACE_MS, "vocale successivo")
        }
    }

    val mediaSaver: MediaSaver by lazy { MediaSaver(this) }
    val fileSaver: FileSaver by lazy { FileSaver(this) }
}
