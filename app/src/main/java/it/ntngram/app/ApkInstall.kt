package it.ntngram.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import it.ntngram.app.designsystem.DialogButton
import it.ntngram.app.designsystem.NtnDialog
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val APK_MIME = "application/vnd.android.package-archive"
private const val MAX_NAME = 80

// Nome e tipo li sceglie chi invia il file: ne basta uno per trattarlo da APK.
fun isApk(path: String, mimeType: String): Boolean =
    mimeType.equals(APK_MIME, ignoreCase = true) || path.endsWith(".apk", ignoreCase = true)

// L'APK in attesa di conferma.
object ApkRequest {
    private val pending = MutableStateFlow<String?>(null)
    val path = pending.asStateFlow()

    fun ask(file: String) {
        pending.value = file
    }

    fun clear() {
        pending.value = null
    }
}

// Nome mostrato nell'avviso: senza caratteri invisibili che possono mascherarlo
// e, se lungo, tagliato all'inizio perché l'estensione resti visibile.
private fun shownName(path: String): String {
    val name = File(path).name.filterNot {
        it.isISOControl() || it.category == CharCategory.FORMAT ||
            it.category == CharCategory.LINE_SEPARATOR || it.category == CharCategory.PARAGRAPH_SEPARATOR
    }
    return if (name.length > MAX_NAME) "…" + name.takeLast(MAX_NAME) else name
}

// L'avviso prima di installare. Poi Android chiede comunque la sua conferma.
@Composable
fun ApkInstallDialog() {
    val context = LocalContext.current
    val pending by ApkRequest.path.collectAsState()
    pending?.let { path ->
        NtnDialog(
            title = tr(R.string.installare_l_app),
            text = tr(R.string.apk_avviso, shownName(path)),
            buttons = listOf(
                DialogButton(tr(R.string.installa)) { viewFile(context, path, APK_MIME) },
                DialogButton(tr(R.string.annulla)) {},
            ),
            onDismiss = ApkRequest::clear,
        )
    }
}
