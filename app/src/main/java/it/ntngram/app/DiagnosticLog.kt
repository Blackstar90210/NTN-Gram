package it.ntngram.app

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.FileProvider
import it.ntngram.app.tdlib.Diag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors

// Il registro diagnostico: se acceso, scrive in un file gli eventi dell'app (gli stessi del
// log di Android con tag NtnGram), le chiusure improvvise, i blocchi dell'interfaccia e
// il motivo delle ultime uscite registrate da Android. Solo id e contatori, mai testi
// dei messaggi, nomi o numeri di telefono. Il file sta nella cartella interna dell'app (non si legge
// da fuori) e si può condividere dalle Impostazioni.
class DiagnosticLog(private val context: Context) {
    private val prefs = context.getSharedPreferences("diagnostica", Context.MODE_PRIVATE)
    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val dir = File(context.filesDir, "log")
    private val file = File(dir, "ntngram.log")
    private val old = File(dir, "ntngram.1.log")
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "ntn-registro").apply { isDaemon = true } }
    private val clock = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var lastBeat = SystemClock.uptimeMillis()
    private var watchdog: Thread? = null
    private val beat = object : Runnable {
        override fun run() {
            lastBeat = SystemClock.uptimeMillis()
            main.postDelayed(this, 1000)
        }
    }

    // Da chiamare una volta all'avvio dell'app.
    fun install() {
        // Le versioni precedenti scrivevano il registro in Android/data, leggibile via cavo: si toglie.
        runCatching { context.getExternalFilesDir(null)?.let { File(it, "log").deleteRecursively() } }
        Diag.sink = { message -> if (_enabled.value) write(message) }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            if (_enabled.value) {
                // Scrittura subito, sullo stesso thread: il processo sta per chiudersi.
                writeNow("CHIUSURA IMPROVVISA nel thread ${thread.name}: ${error.javaClass.name}\n${stackOf(error.stackTrace, 60)}")
            }
            previous?.uncaughtException(thread, error)
        }
        if (_enabled.value) {
            if (prefs.getLong(KEY_SINCE, 0L) == 0L) prefs.edit().putLong(KEY_SINCE, System.currentTimeMillis()).apply()
            begin()
        }
    }

    fun setEnabled(value: Boolean) {
        if (_enabled.value == value) return
        prefs.edit().putBoolean(KEY_ENABLED, value).putLong(KEY_SINCE, if (value) System.currentTimeMillis() else 0L).apply()
        _enabled.value = value
        if (value) begin() else {
            write("Registro spento")
            stopWatchdog()
        }
    }

    // Una riga per l'interfaccia, per esempio l'apertura di un pannello.
    fun event(message: String) = Diag.log(message)

    private fun begin() {
        write("Registro acceso: app ${BuildConfig.VERSION_NAME} (${versionCode()}), Android ${android.os.Build.VERSION.RELEASE}")
        startWatchdog()
        reportLastExits()
    }

    private fun versionCode(): Long =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode }.getOrDefault(0)

    fun sizeLabel(): String {
        val bytes = (if (file.exists()) file.length() else 0L) + (if (old.exists()) old.length() else 0L)
        return if (bytes < 1024) "$bytes B" else "${bytes / 1024} KB"
    }

    fun clear() {
        writer.execute {
            file.delete()
            old.delete()
            File(dir, "condiviso.log").delete()
        }
    }

    // Apre il menu di condivisione di Android con i due file uniti in uno.
    fun share(activityContext: Context) {
        val shared = File(dir, "condiviso.log")
        val prepared = writer.submit(
            Callable {
                dir.mkdirs()
                shared.writeText((if (old.exists()) old.readText() else "") + (if (file.exists()) file.readText() else ""))
            },
        )
        runCatching { prepared.get() }
        val uri = FileProvider.getUriForFile(activityContext, "${activityContext.packageName}.files", shared)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activityContext.startActivity(Intent.createChooser(send, tr(R.string.condividi_registro)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun write(message: String) {
        // Acceso da troppo tempo: si spegne da solo, per non consumare batteria dimenticato acceso.
        val since = prefs.getLong(KEY_SINCE, 0L)
        if (since != 0L && System.currentTimeMillis() - since > AUTO_OFF_MS) {
            main.post { setEnabled(false) }
            return
        }
        val time = Date()
        // Righe corte: niente messaggi d'errore lunghi, che potrebbero contenere nomi o testi.
        val short = if (message.length > MAX_LINE) message.take(MAX_LINE) + "…" else message
        writer.execute { append(time, short) }
    }

    private fun writeNow(message: String) = append(Date(), message)

    private fun append(time: Date, message: String) {
        runCatching {
            dir.mkdirs()
            if (file.length() > MAX_BYTES) {
                old.delete()
                file.renameTo(old)
            }
            file.appendText("${clock.format(time)} $message\n")
        }
    }

    // Se l'interfaccia non risponde per più di 2,5 secondi si scrive cosa stava facendo.
    private fun startWatchdog() {
        if (watchdog != null) return
        lastBeat = SystemClock.uptimeMillis()
        main.post(beat)
        watchdog = Thread({
            var stalled = false
            var nextDump = 0L
            try {
                while (true) {
                    Thread.sleep(1000)
                    val stall = SystemClock.uptimeMillis() - lastBeat
                    when {
                        stall >= 2500 && !stalled -> {
                            stalled = true
                            nextDump = 6000
                            writeNow("INTERFACCIA FERMA O LENTA da $stall ms (può essere anche il telefono che sospende l'app)\n${mainStack()}")
                        }
                        stalled && stall >= nextDump -> {
                            nextDump += 6000
                            writeNow("BLOCCO ancora in corso, da $stall ms\n${mainStack()}")
                        }
                        stalled && stall < 1500 -> {
                            stalled = false
                            writeNow("Interfaccia di nuovo libera")
                        }
                    }
                }
            } catch (e: InterruptedException) {
            }
        }, "ntn-sorvegliante").apply {
            isDaemon = true
            start()
        }
    }

    private fun stopWatchdog() {
        watchdog?.interrupt()
        watchdog = null
        main.removeCallbacks(beat)
    }

    private fun mainStack(): String = stackOf(Looper.getMainLooper().thread.stackTrace, 40)

    private fun stackOf(frames: Array<StackTraceElement>, max: Int): String =
        frames.take(max).joinToString("\n") { "    at $it" }

    // Android ricorda perché è finito il processo (blocco, memoria, chiusura...): lo si copia nel registro.
    private fun reportLastExits() {
        writer.execute {
            runCatching {
                val manager = context.getSystemService(ActivityManager::class.java)
                val seen = prefs.getLong(KEY_LAST_EXIT, 0)
                val exits = manager.getHistoricalProcessExitReasons(null, 0, 6).filter { it.timestamp > seen }.sortedBy { it.timestamp }
                exits.forEach { info ->
                    val trace = if (info.reason == ApplicationExitInfo.REASON_ANR) {
                        runCatching { info.traceInputStream?.bufferedReader()?.use { mainThreadOf(it.readLines()) } }.getOrNull().orEmpty()
                    } else {
                        ""
                    }
                    append(
                        Date(info.timestamp),
                        "Uscita registrata da Android: ${reasonName(info.reason)}, stato ${info.status}, ${info.description.orEmpty()}" +
                            if (trace.isNotEmpty()) "\n$trace" else "",
                    )
                }
                exits.lastOrNull()?.let { prefs.edit().putLong(KEY_LAST_EXIT, it.timestamp).apply() }
            }
        }
    }

    // Dalla traccia di un ANR si tiene solo il blocco del thread principale.
    private fun mainThreadOf(lines: List<String>): String {
        val start = lines.indexOfFirst { it.startsWith("\"main\"") }
        if (start < 0) return ""
        return lines.drop(start).takeWhile { it.isNotBlank() }.take(60).joinToString("\n") { "    $it" }
    }

    private fun reasonName(reason: Int) = when (reason) {
        ApplicationExitInfo.REASON_ANR -> "ANR (app non risponde)"
        ApplicationExitInfo.REASON_CRASH -> "chiusura improvvisa"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "chiusura improvvisa nativa"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "poca memoria"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "chiusa dall'utente"
        ApplicationExitInfo.REASON_USER_STOPPED -> "fermata dall'utente"
        ApplicationExitInfo.REASON_EXIT_SELF -> "uscita volontaria"
        ApplicationExitInfo.REASON_SIGNALED -> "segnale di sistema"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "servizio da cui dipendeva chiuso"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "troppe risorse"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permesso cambiato"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "avvio fallito"
        else -> "motivo $reason"
    }

    private companion object {
        const val KEY_ENABLED = "attivo"
        const val KEY_LAST_EXIT = "ultima_uscita"
        const val KEY_SINCE = "acceso_da"
        const val AUTO_OFF_MS = 6L * 3_600_000L
        const val MAX_BYTES = 1_000_000L
        const val MAX_LINE = 200
    }
}
