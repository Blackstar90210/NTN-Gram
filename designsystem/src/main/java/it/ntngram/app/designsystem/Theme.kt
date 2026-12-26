package it.ntngram.app.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

private val LocalNtnColors = staticCompositionLocalOf { DarkColors }
private val LocalNtnType = staticCompositionLocalOf { DefaultType }

// Come le app di sistema, il tema segue quello del telefono.
@Composable
fun NtnTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalNtnColors provides if (dark) DarkColors else LightColors,
        LocalNtnType provides DefaultType,
        content = content,
    )
}

object NtnTheme {
    val colors: NtnColors
        @Composable @ReadOnlyComposable get() = LocalNtnColors.current
    val type: NtnType
        @Composable @ReadOnlyComposable get() = LocalNtnType.current
}
