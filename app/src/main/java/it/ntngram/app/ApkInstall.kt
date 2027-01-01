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

// Un APK in attesa di conferma: da installare (path) o da salvare in Download (onSave).
class ApkAsk(val name: String, val path: String?, val onSave: () -> Unit = {})

object ApkRequest {
    private val _pending = MutableStateFlow<ApkAsk?>(null)
    val pending = _pending.asStateFlow()

    fun ask(file: String) {
        _pending.value = ApkAsk(File(file).name, file)
    }

    fun askToSave(name: String, onSave: () -> Unit) {
        _pending.value = ApkAsk(name, null, onSave)
    }

    fun clear() {
        _pending.value = null
    }
}

// Senza i caratteri invisibili, che possono mascherare un nome.
internal fun String.withoutHidden(): String = filterNot {
    it.isISOControl() || it.category == CharCategory.FORMAT ||
        it.category == CharCategory.LINE_SEPARATOR || it.category == CharCategory.PARAGRAPH_SEPARATOR
}

// Nome mostrato nell'avviso: senza caratteri invisibili che possono mascherarlo
// e, se lungo, tagliato all'inizio perché l'estensione resti visibile.
private fun shownName(original: String): String {
    val name = original.withoutHidden()
    return if (name.length > MAX_NAME) "…" + name.takeLast(MAX_NAME) else name
}

// L'avviso prima di installare o di salvare. Per installare, poi, Android chiede comunque la sua conferma.
@Composable
fun ApkInstallDialog() {
    val context = LocalContext.current
    val pending by ApkRequest.pending.collectAsState()
    pending?.let { apk ->
        val path = apk.path
        NtnDialog(
            title = tr(if (path != null) R.string.installare_l_app else R.string.salvare_l_app),
            text = tr(if (path != null) R.string.apk_avviso else R.string.apk_avviso_salva, shownName(apk.name)),
            buttons = listOf(
                if (path != null) {
                    DialogButton(tr(R.string.installa)) { viewFile(context, path, APK_MIME) }
                } else {
                    DialogButton(tr(R.string.salva)) { apk.onSave() }
                },
                DialogButton(tr(R.string.annulla)) {},
            ),
            onDismiss = ApkRequest::clear,
        )
    }
}
