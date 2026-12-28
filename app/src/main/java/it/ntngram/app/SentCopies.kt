package it.ntngram.app

import android.content.Context
import java.io.File

// Le copie dei file fatte per l'invio (cartella "invio" della cache): Telegram le legge da lì finché il messaggio
// non è partito. Un giorno dopo l'arrivo non servono più e si tolgono; se la foto si riapre, si riscarica da Telegram.
// Quelle mai partite restano due settimane, per poter usare "Riprova".
class SentCopies(context: Context) {
    private val folder = File(context.cacheDir, "invio")
    private val prefs = context.getSharedPreferences("invio", Context.MODE_PRIVATE)

    fun sent(paths: List<String>) {
        val names = paths.map(::File).filter { it.parentFile == folder }.map { it.name }
        if (names.isEmpty()) return
        val now = System.currentTimeMillis()
        prefs.edit().apply { names.forEach { putLong(it, now) } }.apply()
    }

    fun clear() {
        folder.deleteRecursively()
        prefs.edit().clear().apply()
    }

    fun clean(now: Long = System.currentTimeMillis()) {
        folder.listFiles().orEmpty().forEach { file ->
            val sentAt = prefs.getLong(file.name, 0L)
            val old = if (sentAt > 0L) now - sentAt > SENT_MS else now - file.lastModified() > UNSENT_MS
            if (old) file.delete()
        }
        val left = folder.list().orEmpty().toSet()
        prefs.edit().apply { prefs.all.keys.filter { it !in left }.forEach { remove(it) } }.apply()
    }

    private companion object {
        const val SENT_MS = 24 * 3_600_000L
        const val UNSENT_MS = 14 * 24 * 3_600_000L
    }
}
