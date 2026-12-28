package it.ntngram.app

import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.Flow
import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.widget.Toast
import it.ntngram.app.tdlib.Diag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

// La priorità dei download chiesti con un tocco: solo questi continuano uscendo dall'app.
// Le priorità più basse sono di quello che l'app scarica da sola.
const val USER_DOWNLOAD = 32

private const val CHANNEL_TRANSFERS = "trasferimenti"
private const val TRANSFER_ID = 0x70CA1F
private const val ACTION_STOP_DOWNLOADS = "it.ntngram.app.FERMA_SCARICAMENTI"
private const val ACTION_STOP_UPLOADS = "it.ntngram.app.FERMA_INVII"

// Uscendo dall'app la rete di TDLib si spegne (NetworkGate). Se c'è un download chiesto dall'utente o un
// file in partenza, qui la si tiene accesa finché finisce, con una notifica che mostra a che punto è.
// Con l'app aperta non c'è nessuna notifica: l'avanzamento si vede sui fumetti. Tutto sul thread principale.
class Transfers(private val app: NtnGramApp) {

    private class Wanted(val since: Long, var seenActive: Boolean = false)

    // done e total non contano i file ancora in preparazione; moved cresce anche mentre si copiano.
    private class Progress(val downloads: Int, val uploads: Int, val done: Long, val total: Long, val moved: Long) {
        val busy get() = downloads + uploads > 0
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val manager = app.getSystemService(NotificationManager::class.java)
    // I numeri dei file valgono solo dentro il loro account.
    private data class FileKey(val slot: AccountSlot, val fileId: Int)

    private val wanted = HashMap<FileKey, Wanted>()
    private val lock = app.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ntngram:file")
        .apply { setReferenceCounted(false) }

    // I download fermati con la X: quello automatico non li fa ripartire.
    private val _stopped = MutableStateFlow<Set<FileKey>>(emptySet())

    fun stopped(slot: AccountSlot): Flow<Set<Int>> =
        _stopped.map { keys -> keys.filter { it.slot == slot }.map { it.fileId }.toSet() }.distinctUntilChanged()

    // Gli invii che stanno ancora copiando i file, prima che il messaggio compaia nella chat.
    private val preparing = HashMap<Job, AccountSlot>()
    private val copiedBytes = AtomicLong()

    private var visible = 0
    private var watch: Job? = null
    internal var service: TransferService? = null
    internal var holding = false
        private set

    fun start() {
        // Un riavvio dopo che Android ha chiuso l'app: la notifica di prima non vale più.
        manager.cancel(TRANSFER_ID)
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                visible++
                watch?.cancel()
                release("app aperta")
            }

            override fun onActivityStopped(activity: Activity) {
                visible = (visible - 1).coerceAtLeast(0)
                if (visible == 0 && !activity.isChangingConfigurations) leave()
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
        scope.launch {
            app.accounts.slots.collectLatest { slots ->
                merge(*slots.flatMap { listOf(it.telegram.files.map {}, it.telegram.outgoingFiles.map {}) }.toTypedArray()).collect { progress() }
            }
        }
    }

    // Le pagine mostrano sempre l'account in uso: i file che chiedono sono suoi.
    fun download(fileId: Int, priority: Int) {
        val key = FileKey(app.accounts.active.value, fileId)
        if (priority >= USER_DOWNLOAD) {
            wanted[key] = Wanted(SystemClock.elapsedRealtime())
            _stopped.update { it - key }
        }
        key.slot.telegram.download(fileId, priority)
    }

    fun cancel(fileId: Int) = cancel(FileKey(app.accounts.active.value, fileId))

    private fun cancel(key: FileKey) {
        wanted.remove(key)
        _stopped.update { it + key }
        key.slot.telegram.cancelDownload(key.fileId)
    }

    // Prepara e invia dei file. Va avanti anche chiudendo la chat o uscendo dall'app: un video pesante può
    // richiedere parecchi secondi di copia. work risponde falso se qualche file non si è potuto leggere.
    fun send(work: suspend () -> Boolean) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            if (!work()) Toast.makeText(app, tr(R.string.non_riesco_a_leggere_il), Toast.LENGTH_LONG).show()
            // Il messaggio compare tra gli invii un attimo dopo: senza attesa la rete verrebbe rilasciata qui.
            delay(HANDOVER_MS)
        }
        preparing[job] = app.accounts.active.value
        job.invokeOnCompletion { scope.launch { preparing.remove(job) } }
        job.start()
    }

    // Byte copiati nella cache, da qualunque thread: dicono che la preparazione non è ferma.
    fun copied(bytes: Int) {
        copiedBytes.addAndGet(bytes.toLong())
    }

    // "Esci" da un account, o un suo riavvio: si ferma solo quello che è suo. Un file ancora in copia non deve
    // partire con un altro account.
    fun clear(slot: AccountSlot) {
        scope.launch {
            preparing.filterValues { it == slot }.keys.toList().forEach { it.cancel() }
            wanted.keys.removeAll { it.slot == slot }
            _stopped.update { keys -> keys.filterNot { it.slot == slot }.toSet() }
        }
    }

    internal fun stopDownloads() = wanted.keys.toList().forEach(::cancel)

    // Un invio annullato ferma la copia, o toglie il messaggio non ancora partito.
    internal fun stopUploads() {
        preparing.keys.toList().forEach { it.cancel() }
        app.accounts.slots.value.forEach { slot -> slot.telegram.outgoingFiles.value.forEach(slot.telegram::cancelOutgoing) }
    }

    // Quanto manca. Toglie dalla lista i download finiti, fermati o mai partiti.
    private fun progress(): Progress {
        val now = SystemClock.elapsedRealtime()
        val running = wanted.entries.iterator()
        var done = 0L
        var total = 0L
        while (running.hasNext()) {
            val (key, entry) = running.next()
            val file = key.slot.telegram.files.value[key.fileId]
            if (file?.downloading == true) entry.seenActive = true
            val over = file?.path != null || (file?.downloading != true && (entry.seenActive || now - entry.since > START_MS))
            if (over) {
                running.remove()
            } else if (file != null) {
                done += file.downloadedSize
                total += file.size
            }
        }
        val uploads = app.accounts.slots.value.flatMap { it.telegram.outgoingFiles.value }
        uploads.forEach {
            done += it.sent
            total += it.size
        }
        return Progress(wanted.size, uploads.size + preparing.size, done, total, done + copiedBytes.get())
    }

    // L'app non è più davanti. Un file appena scelto può metterci un attimo a partire: si guarda per
    // qualche secondo, finché la rete è ancora accesa e Android lascia avviare il servizio.
    private fun leave() {
        watch?.cancel()
        watch = scope.launch {
            var tries = 0
            while (!progress().busy) {
                if (++tries > 6) return@launch
                delay(500)
            }
            if (!hold()) return@launch
            follow()
        }
    }

    private fun hold(): Boolean {
        holding = true
        app.network.acquire("file in corso")
        val started = runCatching { app.startForegroundService(Intent(app, TransferService::class.java)) }
        started.onFailure {
            Diag.log("File: servizio non avviato (${it.javaClass.simpleName})")
            release("servizio non avviato")
        }
        return started.isSuccess
    }

    private suspend fun follow() {
        var last = -1L
        var moved = SystemClock.elapsedRealtime()
        while (holding) {
            val now = progress()
            if (!now.busy) {
                release("file finiti")
                return
            }
            val time = SystemClock.elapsedRealtime()
            if (now.moved != last) {
                last = now.moved
                moved = time
            } else if (time - moved > STALL_MS) {
                // Senza rete non si tiene sveglio il telefono: si riprende riaprendo l'app.
                release("file fermi")
                return
            }
            lock.acquire(LOCK_MS)
            service?.show(build())
            delay(1_000)
        }
    }

    internal fun release(reason: String) {
        if (!holding) return
        holding = false
        service?.finish()
        manager.cancel(TRANSFER_ID)
        if (lock.isHeld) lock.release()
        // L'attesa serve all'ultimo passo dell'invio: il file è arrivato, il messaggio parte subito dopo.
        app.network.release(GRACE_MS, reason)
    }

    internal fun build(): Notification {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_TRANSFERS, tr(R.string.scaricamenti_e_invii), NotificationManager.IMPORTANCE_LOW),
        )
        val now = progress()
        val percent = if (now.total > 0) (now.done * 100 / now.total).toInt().coerceIn(0, 100) else 0
        val title = when {
            now.uploads == 0 -> tr(R.string.scaricamento_in_corso)
            now.downloads == 0 -> tr(R.string.invio_in_corso)
            else -> tr(R.string.scaricamento_e_invio_in_corso)
        }
        val builder = Notification.Builder(app, CHANNEL_TRANSFERS)
            .setSmallIcon(R.drawable.ic_notification)
            // La percentuale sta nel titolo: con la notifica chiusa Android non mostra altro testo.
            .setContentTitle(if (now.total > 0) "$title · $percent %" else title)
            .setContentText(if (now.total > 0) "${formatSize(now.done)} / ${formatSize(now.total)}" else "")
            .setProgress(100, percent, now.total <= 0)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            // Senza questo Android aspetta 10 secondi prima di mostrarla.
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(
                PendingIntent.getActivity(
                    app,
                    TRANSFER_ID,
                    Intent(app, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        if (now.downloads > 0) builder.addAction(action(tr(R.string.annulla_scaricamento), ACTION_STOP_DOWNLOADS))
        if (now.uploads > 0) builder.addAction(action(tr(R.string.annulla_invio), ACTION_STOP_UPLOADS))
        return builder.build()
    }

    private fun action(label: String, name: String) = Notification.Action.Builder(
        Icon.createWithResource(app, R.drawable.ic_voice_close),
        label,
        PendingIntent.getBroadcast(
            app,
            TRANSFER_ID,
            Intent(app, TransferActionReceiver::class.java).setAction(name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ),
    ).build()

    private companion object {
        const val START_MS = 15_000L
        const val STALL_MS = 3 * 60_000L
        const val LOCK_MS = 60_000L
        const val GRACE_MS = 10_000L
        const val HANDOVER_MS = 3_000L
    }
}

class TransferActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val transfers = (context.applicationContext as NtnGramApp).transfers
        when (intent.action) {
            ACTION_STOP_DOWNLOADS -> transfers.stopDownloads()
            ACTION_STOP_UPLOADS -> transfers.stopUploads()
        }
    }
}

// Tiene viva l'app mentre un file finisce di scaricarsi o di partire.
class TransferService : Service() {

    private val transfers get() = (applicationContext as NtnGramApp).transfers

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        transfers.service = this
        // Android pretende la notifica anche se nel frattempo il file è già finito.
        show(transfers.build())
        if (!transfers.holding) finish()
        return START_NOT_STICKY
    }

    internal fun show(notification: Notification) {
        runCatching { startForeground(TRANSFER_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) }
            .onFailure { Diag.log("File: notifica non mostrata (${it.javaClass.simpleName})") }
    }

    internal fun finish() {
        transfers.service = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // Android concede 6 ore al giorno a questi servizi.
    override fun onTimeout(startId: Int, fgsType: Int) {
        transfers.release("tempo finito")
        finish()
    }

    override fun onDestroy() {
        if (transfers.service === this) transfers.service = null
    }
}
