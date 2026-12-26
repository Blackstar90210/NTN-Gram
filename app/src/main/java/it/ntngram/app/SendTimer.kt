package it.ntngram.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.Doto
import it.ntngram.app.designsystem.MenuItem
import it.ntngram.app.designsystem.NtnMenu
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.SEND_NORMAL
import it.ntngram.app.tdlib.SEND_ONCE
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Il timer nell'anteprima di invio: foto e video da vedere una volta o a tempo.

// Le scelte del menu, con le stesse durate dell'app ufficiale.
internal val SEND_TIMERS = listOf(SEND_NORMAL, SEND_ONCE, 3, 10, 30)

// Solo foto e video si autodistruggono; le GIF partono come documenti e resterebbero nella chat.
internal fun canExpire(mime: String): Boolean =
    mime != "image/gif" && (mime.startsWith("image/") || mime.startsWith("video/"))

// Il numero nel pulsante acceso.
internal fun timerNumber(timer: Int): String = if (timer == SEND_ONCE) "1" else timer.toString()

private fun timerName(timer: Int): String = when (timer) {
    SEND_NORMAL -> tr(R.string.timer_normale)
    SEND_ONCE -> tr(R.string.timer_una_volta)
    else -> tr(R.string.timer_secondi, timer)
}

// Sotto il titolo dell'anteprima: cosa succederà a ciò che si invia.
internal fun timerSummary(timer: Int, count: Int): String = when (timer) {
    SEND_NORMAL -> tr(R.string.anteprima_invio)
    SEND_ONCE -> tr(if (count > 1) R.string.ognuna_si_vede_una_volta else R.string.si_vede_una_volta)
    else -> tr(R.string.sparisce_dopo, timer)
}

@Composable
internal fun TimerButton(timer: Int, onPick: (Int) -> Unit) {
    val colors = NtnTheme.colors
    val on = timer != SEND_NORMAL
    var open by remember { mutableStateOf(false) }
    val state = timerName(timer)
    val name = tr(R.string.timer_invio)
    Box(Modifier.padding(end = 4.dp)) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .then(if (on) Modifier.background(colors.inverse) else Modifier)
                .clickable(role = Role.Button) { open = true }
                .semantics {
                    contentDescription = name
                    stateDescription = state
                },
            contentAlignment = Alignment.Center,
        ) {
            if (on) {
                DotRing(16, 17f, 1.5f, colors.onInverse)
                NtnText(
                    timerNumber(timer),
                    NtnTheme.type.label.copy(fontFamily = Doto, fontSize = 17.sp, letterSpacing = 0.sp),
                    Modifier.clearAndSetSemantics {},
                    color = colors.onInverse,
                    maxLines = 1,
                )
            } else {
                DotRing(12, 10.4f, 2.6f, colors.textSecondary, hands = true)
            }
        }
        if (open) {
            NtnMenu(
                SEND_TIMERS.map { choice -> MenuItem(timerName(choice), checked = choice == timer) { onPick(choice) } },
                onDismiss = { open = false },
                alignEnd = true,
            )
        }
    }
}

// Il "1" nella barra di registrazione bloccata: il vocale o il videomessaggio si apre una volta sola.
@Composable
internal fun OnceButton(on: Boolean, onToggle: () -> Unit) {
    val colors = NtnTheme.colors
    val name = tr(R.string.timer_una_volta)
    val color = if (on) colors.onInverse else colors.textSecondary
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .toggleable(on, role = Role.Switch) { onToggle() }
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        if (on) Box(Modifier.size(40.dp).background(colors.inverse, CircleShape))
        DotRing(16, 15f, 1.5f, color)
        NtnText(
            "1",
            NtnTheme.type.label.copy(fontFamily = Doto, fontSize = 17.sp, letterSpacing = 0.sp),
            Modifier.clearAndSetSemantics {},
            color = color,
            maxLines = 1,
        )
    }
}

// Un quadrante di punti; con hands anche le due lancette. Misure in dp.
@Composable
private fun DotRing(count: Int, radius: Float, dot: Float, color: Color, hands: Boolean = false) {
    Canvas(Modifier.size(40.dp)) {
        fun point(x: Float, y: Float) =
            drawCircle(color, dot.dp.toPx() / 2, Offset(size.width / 2 + x.dp.toPx(), size.height / 2 + y.dp.toPx()))
        for (i in 0 until count) {
            val angle = 2 * PI * i / count
            point(radius * sin(angle).toFloat(), -radius * cos(angle).toFloat())
        }
        if (hands) {
            point(0f, 0f)
            point(0f, -3.6f)
            point(0f, -6.8f)
            point(3.2f, 0f)
        }
    }
}
