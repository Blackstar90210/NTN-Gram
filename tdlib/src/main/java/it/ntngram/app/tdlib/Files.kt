package it.ntngram.app.tdlib

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.drinkless.tdlib.TdApi

// Stato di un file sul telefono: percorso quando è scaricato, avanzamento mentre scarica.
data class LocalFileState(
    val path: String?,
    val downloading: Boolean,
    val downloadedSize: Long,
    val size: Long,
) {
    val progress: Float get() = if (size > 0) (downloadedSize.toFloat() / size).coerceIn(0f, 1f) else 0f
}

// Foto di profilo piccola di una chat o di una persona, con l'anteprima minuscola
// da mostrare subito. Due foto sono la stessa se è lo stesso file.
class AvatarPhoto(val fileId: Int, val mini: ByteArray?) {
    override fun equals(other: Any?) = other is AvatarPhoto && other.fileId == fileId
    override fun hashCode() = fileId
}

internal fun TdApi.ChatPhotoInfo?.toAvatar() = this?.let { AvatarPhoto(it.small.id, it.minithumbnail?.data) }

internal fun TdApi.ProfilePhoto?.toAvatar() = this?.let { AvatarPhoto(it.small.id, it.minithumbnail?.data) }

// Foto, video o file allegato a un messaggio.
class Media(
    // Immagine da mostrare nel fumetto: la foto in formato medio o l'anteprima del video.
    val previewFileId: Int?,
    // Il file completo: la foto più grande, il video, il documento.
    val fileId: Int,
    // Anteprima minuscola che Telegram manda insieme al messaggio, da mostrare subito.
    val miniThumbnail: ByteArray?,
    val width: Int,
    val height: Int,
    val duration: Int,
    val fileName: String,
    val mimeType: String,
    val size: Long,
    // Solo per i vocali: volume nel tempo, valori da 0 a 31.
    val waveform: IntArray? = null,
    // Il codice del file secondo Telegram, sempre lo stesso (fileId invece cambia a ogni avvio dell'app).
    // Vuoto finché il file non è stato inviato.
    val uniqueId: String = "",
    // Solo per gli sticker: il pacchetto da cui viene, 0 se non ne ha uno.
    val stickerSetId: Long = 0,
) {
    companion object {
        // I tre formati degli sticker: fermo, animato a disegni vettoriali, animato come video.
        const val STICKER_WEBP = "image/webp"
        const val STICKER_TGS = "application/x-tgsticker"
        const val STICKER_WEBM = "video/webm"
    }
}

// Una foto, un video o un videomessaggio che si autodistrugge. Sta a parte da Media apposta: così non finisce negli album,
// nelle schede, nel download automatico o in "Salva".
class SecretMedia(
    val media: Media,
    // Quanti secondi resta dopo l'apertura; 0 se si può vedere una volta sola.
    val seconds: Int,
    // Già aperto: quando sparisce (System.currentTimeMillis), 0 se il tempo non è partito.
    val endsAt: Long = 0,
)

// Telegram impacchetta la forma d'onda dei vocali in valori da 5 bit.
internal fun decodeWaveform(data: ByteArray): IntArray {
    val count = data.size * 8 / 5
    return IntArray(count) { i ->
        val bit = i * 5
        val index = bit / 8
        val shift = bit % 8
        var value = (data[index].toInt() and 0xFF) ushr shift
        if (shift > 3 && index + 1 < data.size) value = value or ((data[index + 1].toInt() and 0xFF) shl (8 - shift))
        value and 31
    }
}

internal fun encodeWaveform(values: IntArray): ByteArray {
    val bytes = ByteArray((values.size * 5 + 7) / 8)
    values.forEachIndexed { i, v ->
        val bit = i * 5
        val index = bit / 8
        val shifted = v.coerceIn(0, 31) shl (bit % 8)
        bytes[index] = (bytes[index].toInt() or (shifted and 0xFF)).toByte()
        if (shifted > 0xFF && index + 1 < bytes.size) {
            bytes[index + 1] = (bytes[index + 1].toInt() or (shifted ushr 8)).toByte()
        }
    }
    return bytes
}

// Tiene lo stato dei file che TDLib scarica o carica, aggiornato da UpdateFile.
internal class FileStore {
    private val files = HashMap<Int, LocalFileState>()
    private val _state = MutableStateFlow<Map<Int, LocalFileState>>(emptyMap())
    val state: StateFlow<Map<Int, LocalFileState>> = _state.asStateFlow()

    @Synchronized
    fun put(vararg list: TdApi.File?) {
        var changed = false
        list.filterNotNull().forEach { file ->
            val new = file.toState()
            if (files[file.id] != new) {
                files[file.id] = new
                changed = true
            }
        }
        if (changed) publisher.request()
    }

    // Durante i download TDLib aggiorna i file molte volte al secondo: lo stato si
    // pubblica al massimo ogni 100 ms, così le pagine non si ridisegnano di continuo.
    private val publisher = Coalescer(100) { synchronized(this) { _state.value = HashMap(files) } }

    @Synchronized
    fun clear() {
        files.clear()
        _state.value = emptyMap()
    }
}

private fun TdApi.File.toState() = LocalFileState(
    // Una copia fatta per l'invio può essere già stata tolta: allora il file risulta da scaricare.
    path = local.path.takeIf { local.isDownloadingCompleted && it.isNotEmpty() && ("/cache/" !in it || java.io.File(it).exists()) },
    downloading = local.isDownloadingActive,
    downloadedSize = local.downloadedSize,
    size = if (size > 0) size else expectedSize,
)

internal fun TdApi.Thumbnail?.imageFile(): TdApi.File? = when (this?.format) {
    is TdApi.ThumbnailFormatJpeg, is TdApi.ThumbnailFormatPng, is TdApi.ThumbnailFormatWebp -> this?.file
    else -> null
}

internal fun TdApi.MessageContent.media(): Media? = when (val c = this) {
    is TdApi.MessagePhoto -> if (c.isSecret) null else c.photo.toMedia()
    is TdApi.MessageVideo -> if (c.isSecret) null else c.video.toMedia()
    is TdApi.MessageAnimation -> c.animation.toMedia()
    is TdApi.MessageSticker -> c.sticker.toMedia()
    is TdApi.MessageDocument -> with(c.document) {
        Media(thumbnail.imageFile()?.id, document.id, minithumbnail?.data, 0, 0, 0, fileName, mimeType, document.size.takeIf { it > 0 } ?: document.expectedSize)
    }
    is TdApi.MessageVoiceNote -> with(c.voiceNote) {
        Media(null, voice.id, null, 0, 0, duration, "", mimeType, voice.size, waveform?.let(::decodeWaveform), voice.remote?.uniqueId.orEmpty())
    }
    else -> null
}

// Il videomessaggio, che si guarda nel suo cerchio. Come SecretMedia sta a parte da media(): non è un video
// da mettere negli album, nelle schede o nella Galleria.
internal fun TdApi.MessageContent.videoNote(): Media? =
    (this as? TdApi.MessageVideoNote)?.takeIf { !it.isSecret }?.videoNote?.toMedia()

private fun TdApi.VideoNote.toMedia(): Media =
    Media(thumbnail.imageFile()?.id, video.id, minithumbnail?.data, length, length, duration, "", "video/mp4", video.size.takeIf { it > 0 } ?: video.expectedSize)

// La foto, il video o il videomessaggio che si autodistrugge, null per tutti gli altri messaggi.
internal fun TdApi.MessageContent.secretMedia(type: TdApi.MessageSelfDestructType?, endsAt: Long): SecretMedia? {
    val media = when (this) {
        is TdApi.MessagePhoto -> if (isSecret) photo.toMedia() else null
        is TdApi.MessageVideo -> if (isSecret) video.toMedia() else null
        is TdApi.MessageVideoNote -> if (isSecret) videoNote.toMedia() else null
        else -> null
    } ?: return null
    return SecretMedia(media, (type as? TdApi.MessageSelfDestructTypeTimer)?.selfDestructTime ?: 0, endsAt)
}

internal fun TdApi.Video.toMedia(): Media =
    Media(thumbnail.imageFile()?.id, video.id, minithumbnail?.data, width, height, duration, fileName, mimeType, video.size)

internal fun TdApi.Animation.toMedia(): Media =
    Media(thumbnail.imageFile()?.id, animation.id, minithumbnail?.data, width, height, duration, fileName, mimeType, animation.size)

internal fun TdApi.Photo.toMedia(): Media? {
    val sorted = sizes.sortedBy { it.width }
    val largest = sorted.lastOrNull()
    val preview = sorted.firstOrNull { it.width >= 640 } ?: largest
    return largest?.let {
        Media(preview?.photo?.id, it.photo.id, minithumbnail?.data, it.width, it.height, 0, "", "image/jpeg", it.photo.size)
    }
}

// La foto dell'anteprima di un link, quando il sito ne ha una.
internal fun TdApi.LinkPreview.photo(): TdApi.Photo? = when (val t = type) {
    is TdApi.LinkPreviewTypeArticle -> t.photo
    is TdApi.LinkPreviewTypePhoto -> t.photo
    else -> null
}

// Tutti i file di un messaggio, per registrarne lo stato iniziale.
internal fun TdApi.MessageContent.files(): Array<TdApi.File?> = when (val c = this) {
    is TdApi.MessagePhoto -> c.photo.sizes.map { it.photo }.toTypedArray()
    is TdApi.MessageVideo -> arrayOf(c.video.thumbnail?.file, c.video.video)
    is TdApi.MessageAnimation -> arrayOf(c.animation.thumbnail?.file, c.animation.animation)
    is TdApi.MessageDocument -> arrayOf(c.document.thumbnail?.file, c.document.document)
    is TdApi.MessageSticker -> c.sticker.files()
    is TdApi.MessageVoiceNote -> arrayOf(c.voiceNote.voice)
    is TdApi.MessageVideoNote -> arrayOf(c.videoNote.thumbnail?.file, c.videoNote.video)
    is TdApi.MessageText -> c.linkPreview?.photo()?.sizes?.map { it.photo }?.toTypedArray() ?: emptyArray()
    is TdApi.MessageRichMessage -> c.message.files().toTypedArray()
    else -> emptyArray()
}
