package it.ntngram.app

import it.ntngram.app.tdlib.Diag
import android.content.Context
import android.os.Build
import it.ntngram.app.tdlib.Authorization
import it.ntngram.app.tdlib.StyledText
import it.ntngram.app.tdlib.TelegramConfig
import it.ntngram.app.tdlib.TelegramEngine
import it.ntngram.app.tdlib.TelegramException
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch

// Quanti account si possono tenere collegati insieme.
const val MAX_ACCOUNTS = 3

// Un account può ancora stare uscendo mentre se ne aggiunge un altro: qualche numero in più. Le cartelle
// di questi numeri sono anche in res/xml/file_paths.xml.
private const val MAX_NUMBERS = 6

// Il primo numero libero, null se sono finiti.
internal fun freeNumber(used: Collection<Int>): Int? = (0 until MAX_NUMBERS).firstOrNull { it !in used }

// I numeri degli account salvati; senza niente di salvato c'è solo il primo, come prima che ce ne fossero altri.
internal fun decodeNumbers(text: String?): List<Int> =
    text.orEmpty().split(',').mapNotNull { it.toIntOrNull() }.filter { it in 0 until MAX_NUMBERS }.distinct().ifEmpty { listOf(0) }

// A chi va consegnato un push: all'account indicato da Telegram, o a tutti quelli entrati se non si riconosce.
internal fun <T> pushTargets(slots: List<T>, receiver: Long, idOf: (T) -> Long): List<T> =
    slots.filter { receiver != 0L && idOf(it) == receiver }.ifEmpty { slots }

// Il nome da mostrare per distinguere gli account; con due nomi uguali si aggiunge l'username o il numero.
internal fun accountLabel(name: String, extra: String, others: List<String>): String =
    if (extra.isNotEmpty() && name in others) "$name · $extra" else name

// Un account su questo telefono, con il suo collegamento a Telegram e tutto quello che l'app tiene di lui.
// number 0 è il primo: i suoi file hanno i nomi di quando l'account era uno solo e non si spostano.
class AccountSlot(private val app: NtnGramApp, val number: Int, cipher: LocalCipher, onLoggedOut: (AccountSlot) -> Boolean) {
    private val suffix = if (number == 0) "" else "_$number"
    val dataDir: File = if (number == 0) app.filesDir else File(app.filesDir, "account$number")
    private val topics = File(dataDir, "argomenti")
    private val prefs = app.getSharedPreferences("account$suffix", Context.MODE_PRIVATE)

    val keys = DatabaseKeyStore(app, suffix, dataDir, topics)
    val drafts by lazy { Drafts(app, cipher, suffix) }
    val managedPins by lazy { ManagedPins(app, suffix) }
    val glyphChats = GlyphChats(app, suffix)

    // Spente finché non le si vuole: con il sì, quelle aperte dagli altri possono arrivare qui.
    private val _secretChats = MutableStateFlow(prefs.getBoolean(KEY_SECRET, false))
    val secretChats: StateFlow<Boolean> = _secretChats.asStateFlow()

    // Chi è entrato con questo account, 0 finché non lo si sa. Si ricorda per i push, che arrivano prima di TDLib.
    @Volatile
    var userId = prefs.getLong(KEY_USER, 0L)
        private set

    @Volatile
    var pushReceiver = prefs.getLong(KEY_RECEIVER, 0L)
        private set

    // Sta uscendo: non si mostra più, ma il collegamento serve finché Telegram non ha finito.
    @Volatile
    var leaving = prefs.getBoolean(KEY_LEAVING, false)

    val telegram: TelegramEngine by lazy {
        dataDir.mkdirs()
        TelegramEngine(
            TelegramConfig(
                apiId = BuildConfig.TELEGRAM_API_ID,
                apiHash = BuildConfig.TELEGRAM_API_HASH,
                dataDir = dataDir,
                languageCode = Locale.getDefault().language,
                deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                systemVersion = tr(R.string.android, Build.VERSION.RELEASE),
                appVersion = BuildConfig.VERSION_NAME,
                keys = keys,
                onLoggedOut = { onLoggedOut(this) },
                onFilesSent = app.sentCopies::sent,
                topics = TopicFiles(topics, cipher),
                secretChats = { _secretChats.value },
                onPushReceiver = {
                    pushReceiver = it
                    prefs.edit().putLong(KEY_RECEIVER, it).apply()
                },
            ),
        )
    }

    internal fun entered(id: Long) {
        userId = id
        prefs.edit().putLong(KEY_USER, id).apply()
    }

    // TDLib legge la scelta solo quando si avvia: si chiude e si riapre, senza rifare l'accesso.
    suspend fun setSecretChats(on: Boolean) {
        if (_secretChats.value == on) return
        prefs.edit().putBoolean(KEY_SECRET, on).apply()
        _secretChats.value = on
        // I numeri dei file cambiano a ogni avvio di TDLib.
        app.transfers.clear(this)
        telegram.restart()
    }

    // Quello che l'app teneva dell'account, oltre al database di TDLib.
    internal fun wipe() {
        runCatching { drafts.clear() }
        runCatching { managedPins.clear() }
        runCatching { glyphChats.clear() }
        runCatching { app.transfers.clear(this) }
        prefs.edit().clear().apply()
        _secretChats.value = false
        userId = 0L
        pushReceiver = 0L
    }

    // Se Android chiude l'app a metà dell'uscita, alla riapertura si finisce.
    internal fun rememberLeaving() = prefs.edit().putBoolean(KEY_LEAVING, true).apply()

    // Dopo la chiusura di TDLib: la chiave e tutti i file.
    internal fun deleteFiles() {
        prefs.edit().clear().apply()
        keys.reset()
        if (number != 0) dataDir.deleteRecursively()
    }

    private companion object {
        const val KEY_SECRET = "chat_segrete"
        const val KEY_USER = "utente"
        const val KEY_RECEIVER = "destinatario_push"
        const val KEY_LEAVING = "in_uscita"
    }
}

// Gli account collegati e quello in uso.
class Accounts(private val app: NtnGramApp, private val cipher: LocalCipher) {
    private val prefs = app.getSharedPreferences("account_elenco", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val watches = HashMap<AccountSlot, Job>()
    private var pushToken: String? = null

    private val _slots = MutableStateFlow(decodeNumbers(prefs.getString(KEY_NUMBERS, null)).map(::newSlot))

    // Tutti, compresi quelli che stanno uscendo.
    val slots: StateFlow<List<AccountSlot>> = _slots.asStateFlow()

    private val _shown = MutableStateFlow(_slots.value.filterNot { it.leaving })

    // Quelli da mostrare, nell'ordine in cui sono stati aggiunti.
    val shown: StateFlow<List<AccountSlot>> = _shown.asStateFlow()

    private val _active = MutableStateFlow(
        _shown.value.firstOrNull { it.number == prefs.getInt(KEY_ACTIVE, 0) } ?: _shown.value.firstOrNull() ?: _slots.value.first(),
    )
    val active: StateFlow<AccountSlot> = _active.asStateFlow()

    // I widget e la scorciatoia dei non letti seguono il primo account ancora collegato.
    val first: AccountSlot get() = _shown.value.firstOrNull() ?: _active.value

    private fun newSlot(number: Int) = AccountSlot(app, number, cipher, ::closed)

    fun byNumber(number: Int): AccountSlot? = _shown.value.firstOrNull { it.number == number }

    fun start() {
        _slots.value.forEach(::watch)
        // Un accesso lasciato a metà e non più davanti non serve.
        _slots.value.filter { isPending(it) && it != _active.value }.forEach(::discard)
        showOnline()
    }

    // Aggiunto ma non ancora entrato: si può tornare indietro.
    fun isPending(slot: AccountSlot): Boolean =
        _slots.value.size > 1 && slot.userId == 0L && !slot.leaving && slot.telegram.status.value.authorization != Authorization.Ready

    private fun watch(slot: AccountSlot) = synchronized(watches) {
        if (slot in watches) return@synchronized
        watches[slot] = scope.launch {
            launch {
                slot.telegram.status.map { it.authorization }.distinctUntilChanged().collect {
                    if (it == Authorization.LoggingOut) leaving(slot)
                    // L'uscita era già finita quando l'app si è chiusa: resta da togliere il posto.
                    if (it == Authorization.WaitPhoneNumber && slot.leaving) slot.telegram.discard()
                }
            }
            slot.telegram.status.mapNotNull { it.account?.userId?.takeIf { id -> id != 0L } }.distinctUntilChanged().collect { entered(slot, it) }
        }
    }

    private suspend fun entered(slot: AccountSlot, userId: Long) {
        if (slot.userId == userId || slot.leaving) return
        // Lo stesso account aggiunto due volte: si torna a quello che c'era e il nuovo accesso si chiude.
        val twin = _shown.value.firstOrNull { it != slot && it.userId == userId }
        if (twin != null) {
            leaving(slot)
            switchTo(twin)
            runCatching { slot.telegram.logOut() }
            return
        }
        slot.entered(userId)
        registerPush()
    }

    @Synchronized
    fun switchTo(slot: AccountSlot) {
        val before = _active.value
        if (before == slot || slot.leaving || slot !in _slots.value) return
        Diag.log("Account: in uso il numero ${slot.number}")
        _active.value = slot
        save()
        showOnline()
        app.actions.launch { app.voicePlayer.stop() }
        if (isPending(before)) discard(before)
    }

    // Prepara un posto nuovo e ci passa: si apre l'accesso con il numero.
    @Synchronized
    fun add() {
        if (_shown.value.size >= MAX_ACCOUNTS) return
        val number = freeNumber(_slots.value.map { it.number }) ?: return
        // I resti di un'uscita interrotta non devono finire nell'account nuovo.
        val slot = newSlot(number).also {
            it.wipe()
            it.deleteFiles()
        }
        _slots.value += slot
        _shown.value += slot
        slot.telegram.setNetwork(app.network.isOn(slot))
        watch(slot)
        switchTo(slot)
    }

    // "Indietro" mentre si aggiunge un account.
    @Synchronized
    fun cancelAdding() {
        val slot = _active.value
        if (!isPending(slot)) return
        _shown.value.lastOrNull { it != slot }?.let(::switchTo)
    }

    private fun discard(slot: AccountSlot) {
        hide(slot)
        slot.telegram.discard()
    }

    @Synchronized
    private fun hide(slot: AccountSlot) {
        slot.leaving = true
        _shown.value = _shown.value.filterNot { it.leaving }
        if (_active.value == slot) _shown.value.firstOrNull()?.let(::switchTo)
    }

    // "Esci", anche da un altro dispositivo. Se era l'unico account si cancella tutto, altrimenti solo il suo.
    @Synchronized
    private fun leaving(slot: AccountSlot) {
        if (slot.leaving) return
        if (_shown.value.any { it != slot }) {
            hide(slot)
            app.wipeAccount(slot)
            slot.rememberLeaving()
        } else {
            slot.wipe()
            app.wipeUserData()
        }
        registerPush()
    }

    // TDLib si è chiusa dopo l'uscita. Risponde se il posto resta, pronto per un altro accesso.
    @Synchronized
    private fun closed(slot: AccountSlot): Boolean {
        // L'uscita può essere stata così rapida da non vedersi nello stato.
        leaving(slot)
        slot.deleteFiles()
        if (!slot.leaving) return true
        synchronized(watches) { watches.remove(slot)?.cancel() }
        _slots.value -= slot
        save()
        return false
    }

    private fun save() {
        prefs.edit().putString(KEY_NUMBERS, _slots.value.joinToString(",") { "${it.number}" }).putInt(KEY_ACTIVE, _active.value.number).apply()
    }

    private fun showOnline() {
        // Con un account solo decide TDLib, come sempre.
        if (_slots.value.size > 1) _slots.value.forEach { it.telegram.setOnline(it == _active.value) }
    }

    fun registerPush(token: String) {
        pushToken = token
        registerPush()
    }

    // Ogni account si registra dicendo chi sono gli altri.
    private fun registerPush() {
        val token = pushToken ?: return
        val here = _shown.value
        here.forEach { slot ->
            slot.telegram.registerPush(token, here.filter { it != slot && it.userId != 0L }.map { it.userId }.toLongArray())
        }
    }

    // Il nome dell'account accanto a NTN-Gram, null se ce n'è uno solo.
    fun label(slot: AccountSlot): String? {
        val here = _shown.value.filter { it.userId != 0L }
        if (here.size < 2) return null
        val account = slot.telegram.status.value.account ?: return null
        val extra = account.username?.let { "@$it" } ?: "+${account.phoneNumber}"
        return accountLabel(account.fullName(), extra, here.filter { it != slot }.mapNotNull { it.telegram.status.value.account?.fullName() })
    }

    // Apre la chat segreta con una persona. La prima volta accende le chat segrete su questo telefono.
    // Torna falso se non è riuscito.
    suspend fun openSecretChat(slot: AccountSlot, userId: Long): Boolean {
        val wasOn = slot.secretChats.value
        return try {
            slot.setSecretChats(true)
            val chatId = kotlinx.coroutines.withTimeout(SECRET_WAIT_MS) { slot.telegram.createSecretChat(userId) }
            OpenChatRequest.request(chatId, account = slot.number)
            true
        } catch (e: TelegramException) {
            Diag.log("Chat segreta non aperta: ${e.code}")
            // Non è servito a niente: le chat segrete in arrivo tornano spente.
            if (!wasOn && !slot.telegram.hasOpenSecretChats()) slot.setSecretChats(false)
            false
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Diag.log("Chat segreta: Telegram non risponde")
            false
        }
    }

    // Chiude la chat segreta: spariscono i messaggi e la bozza.
    suspend fun closeSecretChat(slot: AccountSlot, chatId: Long) {
        slot.telegram.closeSecretChat(chatId)
        slot.drafts.forget(chatId)
    }

    private companion object {
        const val KEY_NUMBERS = "numeri"
        const val KEY_ACTIVE = "in_uso"
        const val SECRET_WAIT_MS = 20_000L
    }
}

internal fun it.ntngram.app.tdlib.Account.fullName(): String = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ")
