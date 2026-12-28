package it.ntngram.app

import android.content.Context
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.DownloadNetwork
import it.ntngram.app.tdlib.StorageKind
import it.ntngram.app.tdlib.TelegramEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import it.ntngram.app.tdlib.Diag

// Scelte di Dati e memoria, salvate sul telefono: quanto spazio possono occupare i file scaricati,
// per quanto tempo si tengono, e cosa scaricare da soli su ogni rete.
class DataSetting(context: Context) {
    private val prefs = context.getSharedPreferences("dati", Context.MODE_PRIVATE)

    // Indici di MaxSizes e MaxAges: 0 = nessun limite.
    private val _size = MutableStateFlow(prefs.getInt(KEY_SIZE, 0).coerceIn(0, MaxSizes.lastIndex))
    val size: StateFlow<Int> = _size.asStateFlow()

    private val _age = MutableStateFlow(prefs.getInt(KEY_AGE, 0).coerceIn(0, MaxAges.lastIndex))
    val age: StateFlow<Int> = _age.asStateFlow()

    private val _grid = MutableStateFlow(
        DownloadGrid(
            audioWifi = prefs.getBoolean("dl_audio_wifi", true),
            audioData = prefs.getBoolean("dl_audio_dati", true),
            imagesWifi = prefs.getBoolean("dl_immagini_wifi", true),
            imagesData = prefs.getBoolean("dl_immagini_dati", false),
            videoWifi = prefs.getBoolean("dl_video_wifi", true),
            videoData = prefs.getBoolean("dl_video_dati", false),
            gifWifi = prefs.getBoolean("dl_gif_wifi", true),
            gifData = prefs.getBoolean("dl_gif_dati", true),
            videoLimit = prefs.getInt("dl_video_limite", 1).coerceIn(0, VideoLimits.lastIndex),
            roaming = prefs.getBoolean("dl_roaming", false),
        ),
    )
    val grid: StateFlow<DownloadGrid> = _grid.asStateFlow()

    fun setSize(index: Int) {
        prefs.edit().putInt(KEY_SIZE, index).putLong(KEY_LAST, 0L).apply()
        _size.value = index
    }

    fun setAge(index: Int) {
        prefs.edit().putInt(KEY_AGE, index).putLong(KEY_LAST, 0L).apply()
        _age.value = index
    }

    // Salva la griglia e la manda anche a Telegram, che la conserva per l'account ma non scarica nulla:
    // i download li avvia AutoDownload, quando il messaggio compare.
    suspend fun setGrid(telegram: TelegramEngine, grid: DownloadGrid) {
        prefs.edit()
            .putBoolean("dl_audio_wifi", grid.audioWifi).putBoolean("dl_audio_dati", grid.audioData)
            .putBoolean("dl_immagini_wifi", grid.imagesWifi).putBoolean("dl_immagini_dati", grid.imagesData)
            .putBoolean("dl_video_wifi", grid.videoWifi).putBoolean("dl_video_dati", grid.videoData)
            .putBoolean("dl_gif_wifi", grid.gifWifi).putBoolean("dl_gif_dati", grid.gifData)
            .putInt("dl_video_limite", grid.videoLimit).putBoolean("dl_roaming", grid.roaming)
            .apply()
        _grid.value = grid
        val limit = VideoLimits[grid.videoLimit].second
        runCatching {
            telegram.setAutoDownloadGrid(DownloadNetwork.WiFi, grid.audioWifi, grid.imagesWifi, if (grid.videoWifi) limit else 0L)
            telegram.setAutoDownloadGrid(DownloadNetwork.Mobile, grid.audioData, grid.imagesData, if (grid.videoData) limit else 0L)
            // In roaming: o niente, o come con i dati mobili.
            telegram.setAutoDownloadGrid(
                DownloadNetwork.Roaming,
                grid.roaming && grid.audioData,
                grid.roaming && grid.imagesData,
                if (grid.roaming && grid.videoData) limit else 0L,
            )
        }
    }

    val autoCleaning: Boolean get() = _size.value != 0 || _age.value != 0

    // Applica il limite se è passato abbastanza tempo dall'ultima volta (o se è appena cambiato).
    suspend fun cleanIfDue(accounts: List<TelegramEngine>, force: Boolean = false) {
        if (!autoCleaning) return
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong(KEY_LAST, 0L) < DAY_MS - HOUR_MS) return
        val bytes = MaxSizes[_size.value].second.takeIf { it > 0 } ?: Long.MAX_VALUE
        val seconds = MaxAges[_age.value].second.takeIf { it > 0 } ?: Int.MAX_VALUE
        accounts.forEach { it.clearStorage(StorageKind.entries, bytes, seconds) }
        prefs.edit().putLong(KEY_LAST, now).apply()
        Diag.log("Pulizia automatica dei file eseguita")
    }

    companion object {
        // Etichetta e valore (byte, 0 = nessun limite).
        val MaxSizes = listOf(
            tr(R.string.nessun_limite) to 0L,
            "1 GB" to 1_000_000_000L,
            "2 GB" to 2_000_000_000L,
            "5 GB" to 5_000_000_000L,
            "10 GB" to 10_000_000_000L,
        )

        // Etichetta e valore (secondi, 0 = per sempre).
        val MaxAges = listOf(
            tr(R.string.per_sempre) to 0,
            tr(R.string.n3_giorni) to 3 * 86_400,
            tr(R.string.n1_settimana) to 7 * 86_400,
            tr(R.string.n1_mese) to 30 * 86_400,
        )

        // Limite di peso dei video scaricati da soli (etichetta, byte).
        val VideoLimits = listOf(
            "10 MB" to 10_000_000L,
            "20 MB" to 20_000_000L,
            "50 MB" to 50_000_000L,
            "100 MB" to 100_000_000L,
        )

        private const val KEY_SIZE = "limite_spazio"
        private const val KEY_AGE = "limite_tempo"
        private const val KEY_LAST = "ultima_pulizia"
        private const val HOUR_MS = 3_600_000L
        private const val DAY_MS = 24 * HOUR_MS
    }
}

// Download automatico: audio, immagini, video e GIF, con il Wi-Fi e con i dati mobili.
data class DownloadGrid(
    val audioWifi: Boolean = true,
    val audioData: Boolean = true,
    val imagesWifi: Boolean = true,
    val imagesData: Boolean = false,
    val videoWifi: Boolean = true,
    val videoData: Boolean = false,
    val gifWifi: Boolean = true,
    val gifData: Boolean = true,
    // Indice di DataSetting.VideoLimits.
    val videoLimit: Int = 1,
    val roaming: Boolean = false,
) {
    // Se un file di questo tipo e peso si scarica da solo sulla rete di adesso (null = nessuna rete).
    fun allows(kind: ContentKind, size: Long, network: DownloadNetwork?): Boolean {
        val wifi = network == DownloadNetwork.WiFi
        if (network == null || (network == DownloadNetwork.Roaming && !roaming)) return false
        return when (kind) {
            ContentKind.Voice -> if (wifi) audioWifi else audioData
            ContentKind.Photo -> if (wifi) imagesWifi else imagesData
            ContentKind.Video, ContentKind.VideoNote -> (if (wifi) videoWifi else videoData) && size in 1..DataSetting.VideoLimits[videoLimit].second
            ContentKind.Gif -> (if (wifi) gifWifi else gifData) && size in 1..GIF_AUTO_BYTES
            else -> false
        }
    }
}

// Oltre questo peso una GIF si scarica solo toccandola.
internal const val GIF_AUTO_BYTES = 4L * 1024 * 1024
