package it.ntngram.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Se in Informazioni compare la pagina Manutenzione. Di base no: si apre toccando sette volte la N, e si
// richiude dalla pagina stessa.
class MaintenanceSetting(context: Context) {
    private val prefs = context.getSharedPreferences("manutenzione", Context.MODE_PRIVATE)
    private val _shown = MutableStateFlow(prefs.getBoolean(KEY, false))
    val shown: StateFlow<Boolean> = _shown.asStateFlow()

    fun setShown(value: Boolean) {
        prefs.edit().putBoolean(KEY, value).apply()
        _shown.value = value
    }

    private companion object {
        const val KEY = "visibile"
    }
}
