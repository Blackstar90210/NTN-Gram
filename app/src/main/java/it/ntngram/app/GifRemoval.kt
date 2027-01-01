package it.ntngram.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// Togliere una o più GIF dalle proprie: le regole, senza interfaccia. Le GIF tolte spariscono subito
// dall'elenco, ma Telegram lo sa solo quando è passato il tempo per ripensarci.
// send toglie davvero le GIF; se non riesce chiama onFailed, e tornano nell'elenco.
internal class GifRemoval<T>(private val send: (gifs: List<T>, onFailed: () -> Unit) -> Unit) {
    // Le GIF scelte e quelle che si possono ancora riavere, con la loro chiave.
    var selected by mutableStateOf<Map<String, T>>(emptyMap())
        private set
    var waiting by mutableStateOf<Map<String, T>>(emptyMap())
        private set
    private var sent by mutableStateOf<Set<String>>(emptySet())

    val selecting: Boolean get() = selected.isNotEmpty()

    fun hidden(key: String): Boolean = key in waiting || key in sent

    fun toggle(key: String, gif: T) {
        selected = if (key in selected) selected - key else selected + (key to gif)
    }

    fun clear() {
        selected = emptyMap()
    }

    fun remove() {
        if (!selecting) return
        // Quelle tolte prima non si possono più riavere: "Annulla" vale per le ultime.
        commit()
        waiting = selected
        selected = emptyMap()
    }

    fun undo() {
        waiting = emptyMap()
    }

    fun commit() {
        val now = waiting
        if (now.isEmpty()) return
        sent = sent + now.keys
        waiting = emptyMap()
        send(now.values.toList()) { sent = sent - now.keys }
    }
}
