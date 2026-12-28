package it.ntngram.app

import android.content.Context
import it.ntngram.app.tdlib.StyleKind
import it.ntngram.app.tdlib.StyledText
import it.ntngram.app.tdlib.TextStyleSpan

// Il testo scritto e non inviato di ogni chat (o argomento), per ritrovarlo rientrando.
// Resta solo sul telefono, cifrato: Telegram e gli altri dispositivi non lo vedono. Sparisce quando si invia,
// quando si cancella il testo e con "Esci".
class Drafts(context: Context, private val cipher: LocalCipher, suffix: String) {
    private val prefs = context.getSharedPreferences("bozze$suffix", Context.MODE_PRIVATE)
    init {
        cipher.convert(prefs) { true }
    }

    // Dopo "Esci" una chat che si sta chiudendo non deve riscrivere la sua bozza.
    private var wiped = false

    private fun key(chatId: Long, topicId: Int?) = "$chatId/${topicId ?: 0}"

    fun get(chatId: Long, topicId: Int?): StyledText {
        wiped = false
        return load(key(chatId, topicId))
    }

    private fun load(key: String): StyledText = read(key).let { StyledText(it, readStyles(read(key + STYLES), it.length)) }

    private fun read(key: String) = prefs.getString(key, null)?.let(cipher::open).orEmpty()

    fun set(chatId: Long, topicId: Int?, draft: StyledText) {
        val key = key(chatId, topicId)
        if (wiped || load(key) == draft) return
        val edit = prefs.edit()
        if (draft.text.isBlank()) edit.remove(key) else edit.putString(key, cipher.seal(draft.text))
        if (draft.text.isBlank() || draft.styles.isEmpty()) edit.remove(key + STYLES) else edit.putString(key + STYLES, cipher.seal(writeStyles(draft.styles)))
        edit.apply()
    }

    // Una chat segreta chiusa non lascia niente.
    fun forget(chatId: Long) = set(chatId, null, StyledText(""))

    fun clear() {
        wiped = true
        prefs.edit().clear().putBoolean(LocalCipher.SEALED, true).apply()
    }

    private companion object {
        const val STYLES = "/formato"
    }
}

// La formattazione di una bozza in una riga: "Bold:0:4 Spoiler:6:9".
internal fun writeStyles(styles: List<TextStyleSpan>): String = styles.joinToString(" ") { "${it.kind.name}:${it.start}:${it.end}" }

internal fun readStyles(line: String, length: Int): List<TextStyleSpan> = line.split(" ").mapNotNull { part ->
    val (name, from, to) = part.split(":").takeIf { it.size == 3 } ?: return@mapNotNull null
    val kind = StyleKind.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
    val start = from.toIntOrNull() ?: return@mapNotNull null
    val end = to.toIntOrNull() ?: return@mapNotNull null
    if (start in 0 until end && end <= length) TextStyleSpan(start, end, kind) else null
}
