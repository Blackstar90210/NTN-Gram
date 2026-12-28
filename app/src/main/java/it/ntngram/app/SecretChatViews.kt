package it.ntngram.app

import it.ntngram.app.designsystem.named
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.DialogButton
import it.ntngram.app.designsystem.LockIcon
import it.ntngram.app.designsystem.NtnDialog
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.SecretKey
import kotlinx.coroutines.launch

// I tempi dopo cui un messaggio letto sparisce, in secondi. Telegram ne ammette altri: si mostrano lo stesso.
internal val SecretTimers = listOf(0, 5, 30, 60, 3600, 24 * 3600, 7 * 24 * 3600)

internal fun secretTimerLabel(seconds: Int): String = when {
    seconds <= 0 -> tr(R.string.disattivati)
    seconds == 60 -> tr(R.string.tempo_1_minuto)
    seconds == 3600 -> tr(R.string.tempo_1_ora)
    seconds == 24 * 3600 -> tr(R.string.tempo_1_giorno)
    seconds == 7 * 24 * 3600 -> tr(R.string.tempo_1_settimana)
    seconds == 1 -> tr(R.string.tempo_1_secondo)
    seconds % (24 * 3600) == 0 -> tr(R.string.tempo_giorni, seconds / (24 * 3600))
    seconds % 3600 == 0 -> tr(R.string.tempo_ore, seconds / 3600)
    seconds % 60 == 0 -> tr(R.string.tempo_minuti, seconds / 60)
    else -> tr(R.string.tempo_secondi, seconds)
}

// "Avviare una chat segreta con…?". chatId è la chat normale con quella persona.
@Composable
internal fun SecretStartDialog(chatId: Long, name: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as NtnGramApp
    val slot = remember { app.accounts.active.value }
    val on by slot.secretChats.collectAsState()
    NtnDialog(
        title = tr(R.string.segreta_avviare, name),
        text = tr(R.string.segreta_avviare_testo) + if (on) "" else "\n\n" + tr(R.string.segreta_prima_volta),
        buttons = listOf(
            // Avviarla può richiedere di riaprire il collegamento: continua anche se questa pagina si chiude.
            DialogButton(tr(R.string.avvia)) {
                app.actions.launch {
                    if (!app.accounts.openSecretChat(slot, slot.telegram.userOf(chatId))) {
                        Toast.makeText(app, tr(R.string.segreta_non_avviata), Toast.LENGTH_LONG).show()
                    }
                }
            },
            DialogButton(tr(R.string.annulla)) {},
        ),
        onDismiss = onDismiss,
    )
}

@Composable
internal fun SecretCloseDialog(onClose: () -> Unit, onDismiss: () -> Unit) {
    NtnDialog(
        title = tr(R.string.segreta_chiudere),
        text = tr(R.string.segreta_chiudere_testo),
        buttons = listOf(
            DialogButton(tr(R.string.chiudi_chat), destructive = true, onClick = onClose),
            DialogButton(tr(R.string.annulla)) {},
        ),
        onDismiss = onDismiss,
    )
}

// In cima ai messaggi: cosa ha di diverso questa chat.
@Composable
internal fun SecretInfoCard(name: String, modifier: Modifier = Modifier) {
    val colors = NtnTheme.colors
    Row(
        modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LockIcon(colors.textSecondary, Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        NtnText(tr(R.string.segreta_info, name), NtnTheme.type.bodySmall, Modifier.weight(1f), color = colors.textSecondary)
    }
}

// I quattro colori con cui tutte le app di Telegram disegnano la chiave.
private val KeyColors = listOf(Color(0xFFFFFFFF), Color(0xFFD5E6F3), Color(0xFF2D5775), Color(0xFF2F99C9))

@Composable
internal fun SecretKeyImage(key: SecretKey, modifier: Modifier = Modifier) {
    Canvas(modifier.widthIn(max = 280.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)).named(tr(R.string.chiave_immagine))) {
        val side = size.width / SecretKey.SIDE
        key.pixels.forEachIndexed { index, color ->
            // Mezzo punto in più: tra un quadratino e l'altro non deve restare una riga.
            drawRect(KeyColors[color], Offset(index % SecretKey.SIDE * side, index / SecretKey.SIDE * side), Size(side + 0.5f, side + 0.5f))
        }
    }
}
