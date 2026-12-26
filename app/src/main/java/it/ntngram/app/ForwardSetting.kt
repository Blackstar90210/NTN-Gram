package it.ntngram.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Cosa mostrare in cima all'elenco quando si inoltra un messaggio.
enum class ForwardTop { Pinned, MostUsed, Recent }

// La scelta fatta in Impostazioni › Inoltro, salvata sul telefono. Di base le chat fissate.
class ForwardSetting(context: Context) {
    private val prefs = context.getSharedPreferences("aspetto", Context.MODE_PRIVATE)

    private val _top = MutableStateFlow(
        ForwardTop.entries.firstOrNull { it.name == prefs.getString(KEY, null) } ?: ForwardTop.Pinned,
    )
    val top: StateFlow<ForwardTop> = _top.asStateFlow()

    fun set(value: ForwardTop) {
        prefs.edit().putString(KEY, value.name).apply()
        _top.value = value
    }

    private companion object {
        const val KEY = "inoltro_in_cima"
    }
}
