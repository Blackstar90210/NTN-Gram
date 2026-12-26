package it.ntngram.app

import android.content.Context

// Il testo scritto e non inviato di ogni chat (o argomento), per ritrovarlo rientrando.
// Resta solo sul telefono, cifrato: Telegram e gli altri dispositivi non lo vedono. Sparisce quando si invia,
// quando si cancella il testo e con "Esci".
class Drafts(context: Context, private val cipher: LocalCipher) {
    private val prefs = context.getSharedPreferences("bozze", Context.MODE_PRIVATE)
    init {
        cipher.convert(prefs) { true }
    }

    // Dopo "Esci" una chat che si sta chiudendo non deve riscrivere la sua bozza.
    private var wiped = false

    private fun key(chatId: Long, topicId: Int?) = "$chatId/${topicId ?: 0}"

    fun get(chatId: Long, topicId: Int?): String {
        wiped = false
        return read(key(chatId, topicId))
    }

    private fun read(key: String) = prefs.getString(key, null)?.let(cipher::open).orEmpty()

    fun set(chatId: Long, topicId: Int?, text: String) {
        val key = key(chatId, topicId)
        if (wiped || read(key) == text) return
        if (text.isBlank()) prefs.edit().remove(key).apply() else prefs.edit().putString(key, cipher.seal(text)).apply()
    }

    fun clear() {
        wiped = true
        prefs.edit().clear().putBoolean(LocalCipher.SEALED, true).apply()
    }
}
