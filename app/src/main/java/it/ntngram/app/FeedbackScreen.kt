package it.ntngram.app

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.NtnBoxField
import it.ntngram.app.designsystem.NtnButton
import it.ntngram.app.designsystem.NtnSwitch
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.designsystem.groupShape
import kotlin.math.roundToInt

// I dati del telefono che finiscono nella segnalazione: si leggono senza permessi e non dicono di chi è il telefono.
private fun phoneDetails(context: Context): List<String> = buildList {
    add(phoneName(Build.MANUFACTURER, Build.MODEL))
    chipName(Build.SOC_MANUFACTURER, Build.SOC_MODEL)?.let { add(tr(R.string.feedback_processore, it)) }
    context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)?.let { display ->
        val mode = display.mode
        val short = minOf(mode.physicalWidth, mode.physicalHeight)
        val long = maxOf(mode.physicalWidth, mode.physicalHeight)
        val hertz = display.supportedModes.maxOf { it.refreshRate }.roundToInt()
        add(tr(R.string.feedback_schermo, "$short × $long, $hertz Hz"))
    }
    add("Android ${Build.VERSION.RELEASE}")
}

// Feedback: si scrive cosa è successo, si vede tutto quello che parte e si continua su GitHub o per email.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FeedbackPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    var text by rememberSaveable { mutableStateOf("") }
    var withPhone by rememberSaveable { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val app = tr(R.string.feedback_versione, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toString())
    val phone = remember(context) { phoneDetails(context) }
    val details = listOf(app) + if (withPhone) phone else emptyList()
    val written = text.isNotBlank()
    val github = if (written) githubFeedbackUrl(text, details) else null

    val send: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp)) {
            val warning = error ?: if (written && github == null) tr(R.string.feedback_troppo_lungo) else null
            NtnText(
                warning ?: tr(R.string.feedback_dove),
                type.bodySmall,
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = if (warning != null) colors.danger else colors.textSecondary,
            )
            NtnButton(tr(R.string.feedback_github), onClick = {
                error = if (github != null && openExternal(context, github)) null else tr(R.string.feedback_senza_browser)
            }, enabled = github != null)
            Spacer(Modifier.height(8.dp))
            NtnButton(tr(R.string.feedback_email), onClick = {
                error = if (openMail(context, mailFeedbackUri(CONTACT, text, details))) null else tr(R.string.feedback_senza_posta, CONTACT)
            }, enabled = written, primary = false)
        }
    }

    // Mentre si scrive i pulsanti scorrono con la pagina: fermi in basso coprirebbero la casella.
    val typing = WindowInsets.isImeVisible
    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Box(
                Modifier
                    .padding(start = 12.dp, top = 8.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                BackIcon()
            }
            Column(Modifier.padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(16.dp))
                NtnText(tr(R.string.feedback), type.title, Modifier.padding(start = 16.dp))
                SectionLabel(tr(R.string.feedback_cosa))
                NtnBoxField(
                    text,
                    {
                        text = cutText(it, FEEDBACK_MAX)
                        error = null
                    },
                    placeholder = tr(R.string.feedback_esempio),
                    lines = 4,
                )
                Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
                    NtnText(tr(R.string.feedback_attenzione), type.bodySmall, Modifier.weight(1f), color = colors.textSecondary)
                    Spacer(Modifier.width(16.dp))
                    NtnText("${text.length} / $FEEDBACK_MAX", type.bodySmall, color = colors.textSecondary)
                }
                SectionLabel(tr(R.string.feedback_dati))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .background(colors.surface, groupShape(0, 1))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        NtnText("NTN-Gram", type.body)
                        NtnText(app, type.bodySmall, color = colors.textSecondary)
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(groupShape(1, 1))
                            .background(colors.surface)
                            .toggleable(value = withPhone, role = Role.Switch, onValueChange = { withPhone = it })
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            NtnText(tr(R.string.feedback_telefono), type.body)
                            phone.forEach { NtnText(it, type.bodySmall, color = colors.textSecondary) }
                        }
                        Spacer(Modifier.width(16.dp))
                        NtnSwitch(withPhone)
                    }
                }
                Hint(tr(R.string.feedback_niente_altro))
                Spacer(Modifier.height(12.dp))
                if (typing) send()
            }
        }
        if (!typing) Box(Modifier.padding(horizontal = 16.dp)) { send() }
    }
}
