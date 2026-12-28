package it.ntngram.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay

// La finestra a schermo intero di foto, video, GIF e galleria. Dopo pochi secondi la barra di stato (ora,
// notifiche, batteria) si nasconde: trascinando dal bordo in alto si rivede, e torna da sola chiudendo.
// secure: niente screenshot, registrazioni dello schermo o anteprima tra le app recenti.
@Composable
fun ViewerDialog(onClose: () -> Unit, secure: Boolean = false, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
        ),
    ) {
        val view = LocalView.current
        LaunchedEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
            // Senza la barra Android lascerebbe una fascia vuota accanto alla fotocamera.
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            delay(STATUS_BAR_MS)
            WindowCompat.getInsetsController(window, view).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.statusBars())
            }
        }
        content()
    }
}

// Quante schermate, in questo momento, chiedono la protezione: passando da una all'altra ce ne sono due insieme.
private val secureHolds = java.util.WeakHashMap<Window, Int>()

// Contenuti protetti: niente screenshot, registrazioni dello schermo o anteprima tra le app recenti.
// Le finestre aperte sopra (foto, video, menu) seguono da sole questa.
@Composable
fun SecureScreen(active: Boolean) {
    val context = LocalContext.current
    DisposableEffect(context, active) {
        val window = if (active) context.activity()?.window else null
        if (window != null) {
            secureHolds[window] = (secureHolds[window] ?: 0) + 1
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (window != null) {
                val left = (secureHolds[window] ?: 1) - 1
                secureHolds[window] = left
                if (left <= 0) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}

private fun Context.activity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

// Lo spazio della barra di stato resta anche quando è nascosta, così i pulsanti in alto non si spostano.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Modifier.viewerPadding(): Modifier =
    windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.statusBarsIgnoringVisibility))

private const val STATUS_BAR_MS = 3000L
