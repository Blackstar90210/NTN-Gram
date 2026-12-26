package it.ntngram.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Foto di profilo o iniziali nei cerchi: la scelta fatta nelle impostazioni, salvata sul telefono.
class AvatarSetting(context: Context) {
    private val prefs = context.getSharedPreferences("aspetto", Context.MODE_PRIVATE)

    private val _photos = MutableStateFlow(prefs.getBoolean(KEY, true))
    val photos: StateFlow<Boolean> = _photos.asStateFlow()

    fun set(value: Boolean) {
        prefs.edit().putBoolean(KEY, value).apply()
        _photos.value = value
    }

    private companion object {
        const val KEY = "foto_profilo"
    }
}
