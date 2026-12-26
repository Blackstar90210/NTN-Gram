package it.ntngram.app

import android.content.Context
import it.ntngram.app.tdlib.Diag
import it.ntngram.app.tdlib.TopicStorage
import java.io.File
import java.util.Base64

// L'ultima lista degli argomenti di ogni gruppo, un file cifrato per gruppo: nomi, ordine e non letti,
// mai il testo dei messaggi. Con "Esci" la toglie DatabaseKeyStore insieme ai file di TDLib.
class TopicFiles(context: Context, private val cipher: LocalCipher) : TopicStorage {
    private val dir = folder(context)

    @Synchronized
    override fun load(chatId: Long): ByteArray? {
        val file = File(dir, "$chatId")
        if (!file.exists()) return null
        return runCatching { cipher.open(file.readText())?.let(Base64.getDecoder()::decode) }.getOrNull()
    }

    // Si scrive a parte e poi si scambia: un'interruzione a metà non rovina la lista di prima.
    @Synchronized
    override fun save(chatId: Long, data: ByteArray) {
        runCatching {
            dir.mkdirs()
            val temp = File(dir, "$chatId.nuovo")
            temp.writeText(cipher.seal(Base64.getEncoder().encodeToString(data)))
            check(temp.renameTo(File(dir, "$chatId")))
        }.onFailure { Diag.log("Argomenti: lista non salvata (${it.javaClass.simpleName})") }
    }

    companion object {
        fun folder(context: Context) = File(context.filesDir, "argomenti")
    }
}
