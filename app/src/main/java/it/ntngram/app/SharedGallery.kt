package it.ntngram.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import it.ntngram.app.tdlib.MediaFilter
import it.ntngram.app.tdlib.SharedLink
import it.ntngram.app.tdlib.SharedMedia
import it.ntngram.app.tdlib.SharedMediaPage
import it.ntngram.app.tdlib.TelegramException

// Quello che la scheda di una chat ha già caricato. MainActivity lo tiene mentre sopra la scheda c'è una chat:
// tornando da "Vai al messaggio" l'elenco è allo stesso punto.
class SharedLists(val gallery: SharedGallery) {
    var files by mutableStateOf<List<SharedMedia>?>(null)
    var links by mutableStateOf<List<SharedLink>?>(null)
}

// Foto e video di una chat, un blocco alla volta: i più vecchi si chiedono scorrendo la griglia o la
// galleria. load riceve il filtro e il messaggio da cui andare indietro (0 = dall'ultimo).
class SharedGallery(private val load: suspend (MediaFilter, Long) -> SharedMediaPage) {
    var filter by mutableStateOf(MediaFilter.All)
        private set

    // null finché non è arrivato il primo blocco.
    var items by mutableStateOf<List<SharedMedia>?>(null)
        private set
    var hasMore by mutableStateOf(true)
        private set
    private var total by mutableIntStateOf(0)

    private var from = 0L
    private var busy = false

    // Cambia a ogni filtro: un blocco chiesto col filtro di prima, se arriva tardi, si butta.
    private var turn = 0

    // Quanti sono in tutto: il numero di Telegram finché ne mancano, poi quelli arrivati davvero.
    val count: Int
        get() = (items?.size ?: 0).let { if (hasMore) maxOf(total, it) else it }

    fun choose(next: MediaFilter) {
        if (next == filter) return
        filter = next
        items = null
        hasMore = true
        total = 0
        from = 0L
        busy = false
        turn++
    }

    suspend fun more() {
        if (busy || !hasMore) return
        val mine = turn
        busy = true
        try {
            // Un blocco può non portare niente di nuovo pur essendocene altri: si va avanti, ma non all'infinito.
            repeat(MAX_EMPTY) {
                val page = load(filter, from)
                if (mine != turn) return
                val before = items.orEmpty()
                val known = before.mapTo(HashSet()) { it.messageId }
                val fresh = page.items.filter { known.add(it.messageId) }
                total = page.totalCount
                from = page.nextFrom
                hasMore = from != 0L
                items = before + fresh
                if (fresh.isNotEmpty() || !hasMore) return
            }
        } catch (e: TelegramException) {
            // Senza rete resta com'è: si riprova scorrendo o riaprendo la pagina.
        } finally {
            if (mine == turn) busy = false
        }
    }

    private companion object {
        const val MAX_EMPTY = 5
    }
}
