package it.ntngram.app

import android.content.Context
import it.ntngram.app.tdlib.Managed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Le voci fissate in "Gestiti": restano solo su questo telefono e non toccano le fissate di "Chat".
// Si salvano il numero della chat (gruppi e canali) o dell'utente (bot), nell'ordine scelto.
class ManagedPins(context: Context, suffix: String) {
    private val prefs = context.getSharedPreferences("gestiti$suffix", Context.MODE_PRIVATE)

    private val _ids = MutableStateFlow(decodePins(prefs.getString(KEY, null)))
    val ids: StateFlow<List<Long>> = _ids.asStateFlow()

    // L'ultima fissata va in cima, come in "Chat".
    fun pin(id: Long) = save(listOf(id) + (_ids.value - id))

    fun unpin(id: Long) = save(_ids.value - id)

    fun reorder(shown: List<Long>) = save(reorderedPins(_ids.value, shown))

    // Un gruppo passato a supergruppo cambia numero ma resta fissato al suo posto.
    fun replace(old: Long, new: Long) = save(replacedPin(_ids.value, old, new))

    fun clear() = save(emptyList())

    private fun save(value: List<Long>) {
        prefs.edit().putString(KEY, value.joinToString(",")).apply()
        _ids.value = value
    }

    private companion object {
        const val KEY = "fissate"
    }
}

internal fun decodePins(text: String?): List<Long> = text.orEmpty().split(',').mapNotNull { it.toLongOrNull() }.distinct()

// Quelle che adesso non si vedono (un bot non ancora caricato) restano fissate, in coda.
internal fun reorderedPins(stored: List<Long>, shown: List<Long>): List<Long> = shown + stored.filterNot { it in shown }

internal fun replacedPin(stored: List<Long>, old: Long, new: Long): List<Long> = stored.map { if (it == old) new else it }.distinct()

// Le fissate, nell'ordine scelto, e tutte le altre.
internal fun splitPinned(all: List<Managed>, pins: List<Long>): Pair<List<Managed>, List<Managed>> {
    val byId = all.associateBy { it.id }
    return pins.mapNotNull(byId::get) to all.filterNot { it.id in pins }
}
