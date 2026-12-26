package it.ntngram.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Environment
import android.provider.MediaStore
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.Diag
import it.ntngram.app.tdlib.Media
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface SaveState {
    // progress va da 0 a 1; conta solo per le GIF, che vanno convertite.
    data class Working(val progress: Float) : SaveState
    data object Done : SaveState
    data object Failed : SaveState
}

// Copia foto, video e GIF nella Galleria del telefono, nell'album NTN-Gram. Lavora fuori dalle schermate:
// chiudendo la foto o la GIF il salvataggio continua.
class MediaSaver(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _states = MutableStateFlow<Map<String, SaveState>>(emptyMap())

    // Lo stato dei salvataggi in corso o appena finiti, per percorso del file.
    val states: StateFlow<Map<String, SaveState>> = _states

    fun save(path: String, kind: ContentKind, media: Media) {
        if (_states.value[path] is SaveState.Working) return
        set(path, SaveState.Working(0f))
        scope.launch {
            val done = try {
                store(path, kind, media) { set(path, SaveState.Working(it)) }
                true
            } catch (e: Exception) {
                Diag.log("Salvataggio non riuscito: ${e.javaClass.simpleName}")
                false
            }
            set(path, if (done) SaveState.Done else SaveState.Failed)
            delay(3_000)
            _states.update { it - path }
        }
    }

    private fun set(path: String, state: SaveState) = _states.update { it + (path to state) }

    private fun store(path: String, kind: ContentKind, media: Media, progress: (Float) -> Unit) {
        val source = mediaType(kind, media)
        // Telegram manda le GIF come video muti: qui tornano GIF.
        val convert = kind == ContentKind.Gif && source.startsWith("video/")
        val type = if (convert) "image/gif" else source
        val video = type.startsWith("video/")
        val collection = if (video) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val folder = if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName(media, type))
            put(MediaStore.MediaColumns.MIME_TYPE, type)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/NTN-Gram")
            // Finché non è completo il file non compare nella Galleria.
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val target = resolver.insert(collection, values) ?: throw IOException("file non creato")
        try {
            (resolver.openOutputStream(target) ?: throw IOException("file non aperto")).buffered(64 * 1024).use { out ->
                if (convert) videoToGif(path, out, progress) else File(path).inputStream().use { it.copyTo(out, 64 * 1024) }
            }
            resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) {
            runCatching { resolver.delete(target, null, null) }
            throw e
        }
    }

    // Il nome originale se c'è, altrimenti data e ora.
    private fun fileName(media: Media, type: String): String {
        val extension = when (type) {
            "image/jpeg" -> "jpg"
            "video/quicktime" -> "mov"
            "video/x-matroska" -> "mkv"
            else -> type.substringAfter('/')
        }
        val name = media.fileName.substringAfterLast('/').substringBeforeLast('.').filter { it.isLetterOrDigit() || it in " _-.()" }.trim(' ', '.').take(80)
        return name.ifEmpty { "NTN-Gram_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT)) } + "." + extension
    }

    // Al massimo 480 punti di lato e 20 immagini al secondo: di più, una GIF diventa enorme.
    private fun videoToGif(path: String, out: OutputStream, progress: (Float) -> Unit) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: throw IOException("nessun video")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val length = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val turn = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
            FrameDecoder(format, { buffer ->
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) {
                    null
                } else {
                    buffer.position(size)
                    extractor.sampleTime.also { extractor.advance() }
                }
            }).use { decoder ->
                val reader = YuvReader()
                var writer: GifWriter? = null
                // Un fotogramma si scrive quando si sa quanto è durato, cioè all'arrivo del successivo.
                var waiting: IntArray? = null
                var waitingTime = 0L
                var spare: IntArray? = null
                while (decoder.next { image, time, output ->
                        if (waiting != null && time - waitingTime < FRAME_US) return@next
                        reader.read(image, output)
                        val picture = scaled(reader, turn)
                        val pixels = spare ?: IntArray(picture.width * picture.height)
                        spare = null
                        picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
                        val gif = writer ?: GifWriter(out, picture.width, picture.height).also { writer = it }
                        picture.recycle()
                        waiting?.let { gif.frame(it, (hundredths(time) - hundredths(waitingTime)).coerceIn(2, 65_535)); spare = it }
                        waiting = pixels
                        waitingTime = time
                        if (length > 0) progress((time.toFloat() / length).coerceIn(0f, 1f))
                    }
                ) Unit
                val gif = writer ?: throw IOException("nessun fotogramma")
                waiting?.let { gif.frame(it, (hundredths(length) - hundredths(waitingTime)).coerceIn(4, 100)) }
                gif.finish()
            }
        } finally {
            extractor.release()
        }
    }

    private fun hundredths(us: Long) = (us / 10_000).toInt()

    private fun scaled(reader: YuvReader, turn: Int): Bitmap {
        val full = Bitmap.createBitmap(reader.pixels, reader.width, reader.height, Bitmap.Config.ARGB_8888)
        val factor = minOf(1f, GIF_SIDE.toFloat() / maxOf(reader.width, reader.height))
        if (factor == 1f && turn == 0) return full
        val matrix = android.graphics.Matrix().apply {
            postScale(factor, factor)
            postRotate(turn.toFloat())
        }
        return Bitmap.createBitmap(full, 0, 0, full.width, full.height, matrix, true).also { if (it !== full) full.recycle() }
    }

    private companion object {
        const val GIF_SIDE = 480
        // Un po' meno di 1/20 di secondo, perché i tempi dei video non sono mai precisi.
        const val FRAME_US = 48_000L
    }
}

// Il tipo del file: quello dichiarato, altrimenti si capisce dall'estensione o dal messaggio.
fun mediaType(kind: ContentKind, media: Media): String {
    val declared = media.mimeType.lowercase(Locale.ROOT)
    if (declared.startsWith("image/") || declared.startsWith("video/")) return declared
    TYPES[media.fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)]?.let { return it }
    return when (kind) {
        ContentKind.Photo -> "image/jpeg"
        ContentKind.Video, ContentKind.Gif -> "video/mp4"
        else -> declared
    }
}

private val TYPES = mapOf(
    "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "webp" to "image/webp", "gif" to "image/gif",
    "heic" to "image/heic", "heif" to "image/heif", "avif" to "image/avif", "bmp" to "image/bmp",
    "mp4" to "video/mp4", "m4v" to "video/mp4", "mov" to "video/quicktime", "webm" to "video/webm", "mkv" to "video/x-matroska", "3gp" to "video/3gpp",
)

// Con quale visualizzatore dell'app si apre: foto, video o GIF; null se il file va aperto con un'altra app.
fun viewerFor(kind: ContentKind, media: Media): ContentKind? = when (kind) {
    ContentKind.Photo, ContentKind.Video, ContentKind.Gif -> kind
    ContentKind.File -> when (val type = mediaType(kind, media)) {
        "image/gif" -> ContentKind.Gif
        in TYPES.values -> if (type.startsWith("video/")) ContentKind.Video else ContentKind.Photo
        else -> null
    }
    else -> null
}
