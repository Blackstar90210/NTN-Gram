package it.ntngram.app

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

// Premuto o no. Un tocco veloce conta almeno HELD_MS, altrimenti il movimento non si vedrebbe.
@Composable
internal fun heldPress(touches: InteractionSource): Boolean {
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(touches) {
        var since = 0L
        touches.interactions.collectLatest {
            when (it) {
                is PressInteraction.Press -> {
                    since = System.currentTimeMillis()
                    pressed = true
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    delay(HELD_MS - (System.currentTimeMillis() - since))
                    pressed = false
                }
            }
        }
    }
    return pressed
}

private const val HELD_MS = 150L

// Da cerchio di 56dp (0) a quadrato stondato un po' più piccolo (1).
internal fun Modifier.squeezed(amount: State<Float>): Modifier = graphicsLayer {
    val scale = 1f - 0.12f * amount.value
    scaleX = scale
    scaleY = scale
    shape = RoundedCornerShape(lerp(28.dp, 17.dp, amount.value.coerceIn(0f, 1f)))
    clip = true
}
