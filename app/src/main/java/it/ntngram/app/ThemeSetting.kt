package it.ntngram.app

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeChoice(val label: String) {
    System(tr(R.string.come_il_telefono)),
    Light(tr(R.string.chiaro)),
    Dark(tr(R.string.scuro)),
}

// Il tema scelto nelle impostazioni, salvato sul telefono.
class ThemeSetting(context: Context) {
    private val prefs = context.getSharedPreferences("aspetto", Context.MODE_PRIVATE)

    private val _choice = MutableStateFlow(
        ThemeChoice.entries.firstOrNull { it.name == prefs.getString(KEY, null) } ?: ThemeChoice.System,
    )
    val choice: StateFlow<ThemeChoice> = _choice.asStateFlow()

    fun set(value: ThemeChoice) {
        prefs.edit().putString(KEY, value.name).apply()
        _choice.value = value
    }

    private companion object {
        const val KEY = "tema"
    }
}

// Il tema da mostrare: con "Risparmio batteria" sempre lo scuro, che ha lo sfondo nero.
@Composable
internal fun appInDarkTheme(app: NtnGramApp): Boolean {
    val choice by app.theme.choice.collectAsState()
    val saver by app.saver.on.collectAsState()
    val system = isSystemInDarkTheme()
    return saver || when (choice) {
        ThemeChoice.System -> system
        ThemeChoice.Light -> false
        ThemeChoice.Dark -> true
    }
}
