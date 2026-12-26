package it.ntngram.app

import androidx.compose.runtime.Composable
import it.ntngram.app.designsystem.DialogButton
import it.ntngram.app.designsystem.NtnDialog
import it.ntngram.app.tdlib.ChatKind

// Silenziare e riattivare: stessa voce e stessa finestra dalla lista chat, dentro la chat, dalla scheda e
// dagli argomenti. La finestra spiega che la scelta fatta a mano non segue più quella generale.
internal fun muteLabel(muted: Boolean) = if (muted) tr(R.string.riattiva_le_notifiche) else tr(R.string.silenzia)

// kind null: un argomento di un gruppo, che altrimenti segue il suo gruppo.
// onMute riceve i secondi di silenzio: 0 riattiva, Int.MAX_VALUE silenzia per sempre.
@Composable
fun MuteDialog(name: String, kind: ChatKind?, muted: Boolean, onMute: (Int) -> Unit, onDismiss: () -> Unit) {
    NtnDialog(
        title = if (muted) tr(R.string.riattivare_nome, name) else tr(R.string.silenziare_nome, name),
        text = tr(
            when (kind) {
                null -> R.string.scelta_a_mano_argomento
                ChatKind.Group -> R.string.scelta_a_mano_gruppo
                ChatKind.Channel -> R.string.scelta_a_mano_canale
                else -> R.string.scelta_a_mano_chat
            },
        ),
        buttons = buildList {
            if (muted) {
                add(DialogButton(tr(R.string.riattiva_le_notifiche)) { onMute(0) })
            } else {
                MuteTimes.forEach { (label, seconds) -> add(DialogButton(tr(label)) { onMute(seconds) }) }
            }
            add(DialogButton(tr(R.string.annulla)) {})
        },
        onDismiss = onDismiss,
    )
}

private val MuteTimes = listOf(
    R.string.silenzia_per_1_ora to 3600,
    R.string.silenzia_per_8_ore to 8 * 3600,
    R.string.silenzia_per_2_giorni to 2 * 24 * 3600,
    R.string.silenzia_per_sempre to Int.MAX_VALUE,
)
