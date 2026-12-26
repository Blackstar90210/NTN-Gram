package it.ntngram.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Le due scelte in Impostazioni › Vocali, di base accese.
class VoiceSetting(context: Context) {
    private val prefs = context.getSharedPreferences("vocali", Context.MODE_PRIVATE)

    // La notifica con pausa e ripresa, anche sulla schermata di blocco.
    private val _notification = MutableStateFlow(prefs.getBoolean(KEY_NOTIFICATION, true))
    val notification: StateFlow<Boolean> = _notification.asStateFlow()

    // Finito un vocale parte il successivo della chat.
    private val _queue = MutableStateFlow(prefs.getBoolean(KEY_QUEUE, true))
    val queue: StateFlow<Boolean> = _queue.asStateFlow()

    fun setNotification(value: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFICATION, value).apply()
        _notification.value = value
    }

    fun setQueue(value: Boolean) {
        prefs.edit().putBoolean(KEY_QUEUE, value).apply()
        _queue.value = value
    }

    private companion object {
        const val KEY_NOTIFICATION = "notifica"
        const val KEY_QUEUE = "in_fila"
    }
}
