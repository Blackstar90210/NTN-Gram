package it.ntngram.app

import android.app.ActivityManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import it.ntngram.app.designsystem.DialogButton
import it.ntngram.app.designsystem.NtnDialog
import it.ntngram.app.tdlib.Diag
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

// Le versioni nuove stanno tra le release pubbliche su GitHub ("latest" salta bozze e anteprime).
private const val LATEST = "https://api.github.com/repos/Blackstar90210/NTN-Gram/releases/latest"
private const val DOWNLOADS = "https://github.com/Blackstar90210/NTN-Gram/releases/download/"
private val APK_NAME = Regex("""NTN-Gram-build-(\d+)\.apk""")

// Il numero di build scritto nel nome dell'APK è anche il suo versionCode.
fun buildOfAsset(name: String): Int? = APK_NAME.matchEntire(name)?.groupValues?.get(1)?.toIntOrNull()

fun isOurDownload(url: String): Boolean = url.startsWith(DOWNLOADS)

data class Release(val build: Int, val version: String, val url: String, val size: Long, val sha256: String?)

// La versione nuova si cerca solo quando la chiede l'utente, poi si scarica e si installa. Android
// accetta l'APK solo se è di NTN-Gram (stesso pacchetto e stessa firma) e non più vecchio di quello installato.
class Updates(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val busy = AtomicBoolean(false)
    // In attesa che l'utente conceda il permesso di installare.
    private var waiting: Release? = null
    // La conferma di Android arrivata mentre l'app non era in primo piano.
    private var confirm: Intent? = null

    private val _offer = MutableStateFlow<Release?>(null)
    val offer = _offer.asStateFlow()

    fun dismiss() {
        _offer.value = null
    }

    // Tornando nell'app (dalle impostazioni di Android, o a scaricamento finito) si riprende da dove si era.
    fun resume() {
        waiting?.let {
            waiting = null
            if (canInstall()) install(it)
        }
        confirm?.let {
            confirm = null
            open(it)
        }
    }

    fun check() {
        work(R.string.controllo_non_riuscito) {
            val release = latest()
            if (release == null || release.build <= BuildConfig.VERSION_CODE) {
                say(R.string.hai_l_ultima_versione)
            } else {
                _offer.value = release
            }
        }
    }

    fun install(release: Release) {
        // La prima volta Android vuole il permesso: si chiede prima di scaricare.
        if (!canInstall()) {
            waiting = release
            askPermission()
            return
        }
        work(R.string.aggiornamento_non_riuscito) {
            say(R.string.scarico_l_aggiornamento)
            download(release)
        }
    }

    fun confirmLater(intent: Intent) {
        confirm = intent
    }

    fun open(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun failed() {
        scope.launch { say(R.string.aggiornamento_non_riuscito) }
    }

    private fun canInstall() = context.packageManager.canRequestPackageInstalls()

    private fun askPermission() {
        scope.launch { say(R.string.consenti_l_installazione) }
        open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
    }

    private suspend fun say(text: Int) = withContext(Dispatchers.Main) {
        Toast.makeText(context, tr(text), Toast.LENGTH_LONG).show()
    }

    // Un lavoro alla volta: due scaricamenti insieme si pesterebbero i piedi.
    private fun work(onError: Int, block: suspend () -> Unit) {
        if (!busy.compareAndSet(false, true)) return
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                Diag.log("Aggiornamento: errore ${e.javaClass.simpleName}")
                say(onError)
            } finally {
                busy.set(false)
            }
        }
    }

    private fun connect(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            // Senza, Android manderebbe il modello del telefono.
            setRequestProperty("User-Agent", "NTN-Gram")
        }

    private fun latest(): Release? {
        val connection = connect(LATEST)
        try {
            // 404: non c'è ancora nessuna release.
            if (connection.responseCode == 404) return null
            val json = JSONObject(connection.inputStream.bufferedReader().readText())
            val assets = json.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val build = buildOfAsset(asset.getString("name")) ?: continue
                val url = asset.getString("browser_download_url")
                if (!isOurDownload(url)) continue
                val digest = asset.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
                return Release(build, json.getString("tag_name").removePrefix("v"), url, asset.getLong("size"), digest)
            }
            return null
        } finally {
            connection.disconnect()
        }
    }

    // Scrive l'APK direttamente nella sessione di installazione, senza copie in giro.
    private fun download(release: Release) {
        val installer = context.packageManager.packageInstaller
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(release.size)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                val hash = MessageDigest.getInstance("SHA-256")
                var total = 0L
                session.openWrite("base.apk", 0, release.size).use { out ->
                    connect(release.url).inputStream.use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            hash.update(buffer, 0, read)
                            total += read
                        }
                    }
                    session.fsync(out)
                }
                check(total == release.size) { "dimensione" }
                val sum = hash.digest().joinToString("") { "%02x".format(it) }
                check(release.sha256 == null || sum.equals(release.sha256, ignoreCase = true)) { "impronta" }
                val result = PendingIntent.getBroadcast(
                    context,
                    id,
                    Intent(context, UpdateReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(result.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }
}

// Riceve da Android l'esito dell'installazione. Non è esposto alle altre app.
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val updates = (context.applicationContext as NtnGramApp).updates
        Diag.log("Aggiornamento: stato $status")
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) ?: return
                val process = ActivityManager.RunningAppProcessInfo()
                ActivityManager.getMyMemoryState(process)
                // Fuori dall'app la conferma non si può aprire: aspetta il ritorno.
                if (process.importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
                    updates.confirmLater(confirm)
                } else {
                    updates.open(confirm)
                }
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> {}
            else -> updates.failed()
        }
    }
}

@Composable
fun UpdateDialog() {
    val updates = (LocalContext.current.applicationContext as NtnGramApp).updates
    val offer by updates.offer.collectAsState()
    offer?.let { release ->
        NtnDialog(
            title = tr(R.string.e_disponibile_ntn_gram, release.version),
            text = tr(R.string.aggiornamento_avviso),
            buttons = listOf(
                DialogButton(tr(R.string.scarica_e_installa)) { updates.install(release) },
                DialogButton(tr(R.string.non_ora)) {},
            ),
            onDismiss = updates::dismiss,
        )
    }
}
