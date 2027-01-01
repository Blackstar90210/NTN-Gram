package it.ntngram.app

import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Toast
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.Diag
import it.ntngram.app.tdlib.Media
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val FOLDER = "NTN-Gram"
private const val MAX_NAME_BYTES = 180
private const val START_MS = 20_000L

// I file che finiscono in Download: quelli che l'app non mostra da sé. Foto, video e GIF, anche mandati
// come file, si salvano nella Galleria dal loro visualizzatore (MediaSaver.kt).
fun goesToDownloads(kind: ContentKind, media: Media?): Boolean =
    kind == ContentKind.File && media != null && viewerFor(kind, media) == null

// Il nome con cui si salva: quello originale, senza percorsi, caratteri vietati o invisibili (possono far
// sembrare un APK un documento) e punti iniziali, che nasconderebbero il file. Se è troppo lungo si taglia
// prima dell'estensione. Se non resta niente si usa fallback.
internal fun savedFileName(original: String, fallback: String): String {
    val clean = original.substringAfterLast('/').substringAfterLast('\\').withoutHidden().filterNot { it in "\"*:<>?|" }.trim(' ', '.')
    if (clean.isEmpty()) return fallback
    val extension = clean.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it.length <= 16 }?.let { ".$it" }.orEmpty()
    val room = MAX_NAME_BYTES - extension.toByteArray().size
    val name = StringBuilder()
    var used = 0
    for (point in clean.removeSuffix(extension).codePoints()) {
        val character = String(Character.toChars(point))
        used += character.toByteArray().size
        if (used > room) break
        name.append(character)
    }
    return name.toString().trimEnd(' ', '.') + extension
}

// Copia i file ricevuti in Download/NTN-Gram. Se il file non è ancora sul telefono prima lo scarica. Lavora
// fuori dalle schermate: chiudendo la chat il salvataggio continua, e l'esito si legge ovunque.
class FileSaver(private val app: NtnGramApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _saving = MutableStateFlow<Set<String>>(emptySet())

    // I salvataggi in corso (key).
    val saving: StateFlow<Set<String>> = _saving

    // I numeri dei file valgono solo dentro il loro account.
    fun key(media: Media): String = key(app.accounts.active.value, media)

    private fun key(slot: AccountSlot, media: Media) = "${slot.number}:${media.fileId}"

    // Un APK si salva solo dopo l'avviso: da Download si può installare anche senza passare da NTN-Gram.
    fun save(media: Media) {
        val slot = app.accounts.active.value
        val name = savedFileName(media.fileName, fallbackName(media.mimeType))
        if (isApk(name, media.mimeType)) ApkRequest.askToSave(name) { start(slot, media, name) } else start(slot, media, name)
    }

    private fun start(slot: AccountSlot, media: Media, name: String) {
        val key = key(slot, media)
        if (key in _saving.value) return
        _saving.update { it + key }
        scope.launch {
            try {
                val path = download(slot, media.fileId)
                if (path != null) {
                    withContext(Dispatchers.IO) { store(path, name) }
                    say(tr(R.string.salvato_in_download, "Download/$FOLDER"))
                } else if (media.fileId !in app.transfers.stopped(slot).first()) {
                    // Fermato con la X non è un errore.
                    say(tr(R.string.non_riesco_a_salvare))
                }
            } catch (e: IOException) {
                failed(e)
            } catch (e: IllegalStateException) {
                failed(e)
            } catch (e: IllegalArgumentException) {
                failed(e)
            } catch (e: SecurityException) {
                failed(e)
            } finally {
                _saving.update { it - key }
            }
        }
    }

    private fun failed(e: Exception) {
        Diag.log("Salvataggio del file non riuscito: ${e.javaClass.simpleName}")
        say(tr(R.string.non_riesco_a_salvare))
    }

    private fun say(text: String) = Toast.makeText(app, text, Toast.LENGTH_LONG).show()

    // Il percorso del file, scaricandolo se manca; null se lo scaricamento non parte o si ferma.
    private suspend fun download(slot: AccountSlot, fileId: Int): String? {
        val files = slot.telegram.files
        files.value[fileId]?.path?.let { return it }
        app.transfers.download(fileId, USER_DOWNLOAD)
        withTimeoutOrNull(START_MS) { files.first { it[fileId]?.path != null || it[fileId]?.downloading == true } } ?: return null
        return files.first { it[fileId]?.path != null || it[fileId]?.downloading != true }[fileId]?.path
    }

    private fun store(path: String, name: String) {
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase(Locale.ROOT))
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            // Il tipo viene dal nome: se non concordassero, Android aggiungerebbe una seconda estensione.
            put(MediaStore.MediaColumns.MIME_TYPE, type ?: "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
            // Finché non è completo il file non si vede.
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = app.contentResolver
        val target = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IOException("file non creato")
        try {
            (resolver.openOutputStream(target) ?: throw IOException("file non aperto")).use { out ->
                File(path).inputStream().use { it.copyTo(out, 64 * 1024) }
            }
            resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) {
            runCatching { resolver.delete(target, null, null) }
            throw e
        }
    }

    private fun fallbackName(mimeType: String): String {
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType.lowercase(Locale.ROOT))
        val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT))
        return "NTN-Gram_$now" + extension?.let { ".$it" }.orEmpty()
    }
}
