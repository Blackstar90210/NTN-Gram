package it.ntngram.app

import it.ntngram.app.tdlib.StyledText
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.core.content.FileProvider
import it.ntngram.app.tdlib.AlbumItem
import it.ntngram.app.tdlib.Conversation
import it.ntngram.app.tdlib.SEND_NORMAL
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import it.ntngram.app.tdlib.AlbumItemKind

enum class UploadKind { Photo, Video, Document }

fun UploadKind.toAlbum() = when (this) {
    UploadKind.Photo -> AlbumItemKind.Photo
    UploadKind.Video -> AlbumItemKind.Video
    UploadKind.Document -> AlbumItemKind.Document
}

class PreparedUpload(
    val kind: UploadKind,
    val path: String,
    val width: Int = 0,
    val height: Int = 0,
    val duration: Int = 0,
)

// Copia nella cache dell'app il file scelto (foto, video o documento), perché
// TDLib lo carica da un percorso sul telefono, e ne legge misure e durata.
// Va chiamata fuori dal thread dell'interfaccia. onCopied riceve i byte copiati via via;
// se lancia un'eccezione (invio annullato) la copia si ferma.
private fun prepareUpload(context: Context, uri: Uri, asDocument: Boolean, onCopied: (Int) -> Unit): PreparedUpload? {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri).orEmpty()
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    } ?: "file"
    val folder = File(context.cacheDir, "invio").apply { mkdirs() }
    val target = File(folder, "${System.currentTimeMillis()}_${name.replace('/', '_')}")
    val input = resolver.openInputStream(uri) ?: return null
    try {
        input.use {
            target.outputStream().use { output ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    onCopied(count)
                }
            }
        }
    } catch (e: Exception) {
        // Un pezzo di video può pesare molto: non resta nella cache.
        target.delete()
        throw e
    }

    return when {
        // Le GIF e tutto ciò che si sceglie come "File" partono come documenti.
        asDocument || mime == "image/gif" -> PreparedUpload(UploadKind.Document, target.path)
        mime.startsWith("image/") -> {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(target.path, bounds)
            PreparedUpload(UploadKind.Photo, target.path, bounds.outWidth, bounds.outHeight)
        }
        mime.startsWith("video/") -> {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(target.path)
                fun read(key: Int) = retriever.extractMetadata(key)?.toIntOrNull() ?: 0
                val rotation = read(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                var width = read(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                var height = read(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                if (rotation == 90 || rotation == 270) width = height.also { height = width }
                val duration = read(MediaMetadataRetriever.METADATA_KEY_DURATION) / 1000
                PreparedUpload(UploadKind.Video, target.path, width, height, duration)
            } finally {
                retriever.release()
            }
        }
        else -> PreparedUpload(UploadKind.Document, target.path)
    }
}

// Invia i file scelti. Come album (2–10 foto e video, oppure solo documenti) o uno per uno;
// original manda tutto come documenti. La didascalia va sul primo elemento di un album di foto
// e sull'ultimo negli altri casi. Restituisce quanti file si sono potuti leggere.
// Con un timer: sempre uno per uno, e ciò che andrebbe come documento non parte, perché resterebbe nella chat.
// Si chiama dentro Transfers.send, che la porta in fondo anche chiudendo la chat o l'app.
suspend fun sendFiles(
    context: Context,
    conversation: Conversation,
    items: List<OutgoingFile>,
    caption: StyledText,
    asAlbum: Boolean,
    original: Boolean,
    replyId: Long? = null,
    timer: Int = SEND_NORMAL,
): Int {
    val transfers = (context.applicationContext as NtnGramApp).transfers
    val prepared = mutableListOf<PreparedUpload>()
    try {
        withContext(Dispatchers.IO) {
            items.forEach { item ->
                runCatching {
                    prepareUpload(context, item.uri, item.document || original) {
                        ensureActive()
                        transfers.copied(it)
                    }
                }.getOrNull()?.let(prepared::add)
            }
        }
    } catch (e: CancellationException) {
        prepared.forEach { File(it.path).delete() }
        throw e
    }
    val read = prepared.size
    if (timer != SEND_NORMAL) {
        val refused = prepared.filter { it.kind == UploadKind.Document }
        if (refused.isNotEmpty()) {
            refused.forEach { File(it.path).delete() }
            prepared.removeAll(refused)
            Toast.makeText(context, tr(R.string.timer_solo_foto_e_video), Toast.LENGTH_LONG).show()
        }
    }
    if (prepared.isEmpty()) return read
    val note = caption.trimmed()
    val allDocuments = prepared.all { it.kind == UploadKind.Document }
    val groupable = allDocuments || prepared.none { it.kind == UploadKind.Document }
    if (timer == SEND_NORMAL && asAlbum && prepared.size >= 2 && groupable) {
        conversation.sendAlbum(
            prepared.map { AlbumItem(it.kind.toAlbum(), it.path, it.width, it.height, it.duration) },
            note,
            replyId,
            captionOnLast = allDocuments,
        )
    } else {
        prepared.forEachIndexed { i, p ->
            val own = if (i == prepared.lastIndex) note else StyledText("")
            val reply = if (i == 0) replyId else null
            when (p.kind) {
                UploadKind.Photo -> conversation.sendPhoto(p.path, p.width, p.height, own, reply, timer)
                UploadKind.Video -> conversation.sendVideo(p.path, p.width, p.height, p.duration, own, reply, timer)
                UploadKind.Document -> conversation.sendDocument(p.path, own, reply)
            }
        }
    }
    return read
}

// Sostituisce la foto o il video di un messaggio già inviato; caption null lascia la sua didascalia.
// Restituisce falso se il file non si è potuto leggere. Si chiama dentro Transfers.send.
suspend fun replaceMedia(context: Context, conversation: Conversation, messageId: Long, uri: Uri, caption: StyledText?): Boolean {
    val transfers = (context.applicationContext as NtnGramApp).transfers
    val prepared = withContext(Dispatchers.IO) {
        runCatching {
            prepareUpload(context, uri, asDocument = false) {
                ensureActive()
                transfers.copied(it)
            }
        }.getOrElse { if (it is CancellationException) throw it else null }
    } ?: return false
    // Le GIF partono come file: non possono prendere il posto di una foto o di un video.
    if (prepared.kind == UploadKind.Document) {
        File(prepared.path).delete()
        Toast.makeText(context, tr(R.string.per_sostituire_scegli_una_foto), Toast.LENGTH_LONG).show()
        return true
    }
    val item = AlbumItem(prepared.kind.toAlbum(), prepared.path, prepared.width, prepared.height, prepared.duration)
    conversation.replaceMedia(messageId, item, caption)
    return true
}

// Copia subito nella cache un'immagine incollata e ne dà un indirizzo dell'app: quelli che
// arrivano dalla tastiera o dagli appunti valgono solo per poco. Va chiamata fuori dal thread
// dell'interfaccia, tranne quando serve subito (la tastiera toglie il permesso appena si esce).
fun copyPastedImage(context: Context, uri: Uri): Uri? = runCatching {
    if (!isFromAnotherApp(uri.scheme, uri.authority, context.packageName)) return null
    val mime = context.contentResolver.getType(uri).orEmpty()
    val extension = when (mime) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        else -> "jpg"
    }
    val folder = File(context.cacheDir, "invio").apply { mkdirs() }
    val target = File(folder, "incollata_${System.currentTimeMillis()}.$extension")
    context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } } ?: return null
    FileProvider.getUriForFile(context, "${context.packageName}.files", target)
}.getOrNull()

// Da fuori si accettano solo contenuti offerti da un'altra app: un file:// o il FileProvider di NTN-Gram
// farebbero allegare a una chat un file privato dell'app. "0@autorità" vale come "autorità".
fun isFromAnotherApp(scheme: String?, authority: String?, packageName: String): Boolean =
    scheme == "content" && authority != null && !authority.substringAfterLast('@').startsWith(packageName)
