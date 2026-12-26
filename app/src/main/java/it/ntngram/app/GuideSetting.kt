package it.ntngram.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// La guida alle funzioni: compare aprendo l'app finché non si arriva in fondo o non si spunta "Non chiedere più".
class GuideSetting(context: Context) {
    private val prefs = context.getSharedPreferences("guida", Context.MODE_PRIVATE)
    private val _on = MutableStateFlow(prefs.getBoolean(KEY, true))
    val on: StateFlow<Boolean> = _on.asStateFlow()

    // Riaccesa dalle Impostazioni: deve ripartire subito.
    private val _restart = MutableStateFlow(false)
    val restart: StateFlow<Boolean> = _restart.asStateFlow()

    fun set(value: Boolean) {
        prefs.edit().putBoolean(KEY, value).apply()
        _on.value = value
    }

    fun startAgain() {
        set(true)
        _restart.value = true
    }

    fun started() {
        _restart.value = false
    }

    private companion object {
        const val KEY = "accesa"
    }
}
