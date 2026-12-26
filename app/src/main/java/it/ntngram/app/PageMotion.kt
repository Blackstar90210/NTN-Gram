package it.ntngram.app

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.NtnTheme

internal const val PageMillis = 300

// Parte veloce e rallenta a lungo alla fine ("emphasized decelerate" di Android).
internal val PageEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

// Aprire una pagina: la nuova compare in dissolvenza ingrandendosi dal 94%, sopra
// quella vecchia che si scurisce. Tornare indietro: il contrario. 300 ms che
// partono veloci e rallentano morbidi, come le transizioni di Android 16-17.
internal fun pageTransition(forward: Boolean): ContentTransform =
    if (forward) {
        (fadeIn(tween(PageMillis, easing = PageEasing)) + scaleIn(tween(PageMillis, easing = PageEasing), initialScale = 0.94f))
            .togetherWith(fadeOut(tween(PageMillis, easing = PageEasing), targetAlpha = 0.3f))
            .apply { targetContentZIndex = 1f }
    } else {
        fadeIn(tween(PageMillis, easing = PageEasing), initialAlpha = 0.3f)
            .togetherWith(
                fadeOut(tween(PageMillis * 2 / 3, easing = PageEasing)) +
                    scaleOut(tween(PageMillis, easing = PageEasing), targetScale = 0.94f),
            )
            .apply { targetContentZIndex = -1f }
    }

// Le pagine con un elenco lungo arrivano fino al bordo in basso: il margine per i tasti di sistema
// (o per la tastiera) lo mette l'elenco, con bottomInset().
@Composable
internal fun Modifier.topAndSidesPadding(): Modifier =
    windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))

@Composable
internal fun bottomInset(): Dp = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()

// Sfumatura sotto i tasti di sistema, perché le righe non si confondano con loro.
@Composable
internal fun BoxScope.BottomFade() {
    val background = NtnTheme.colors.background
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(bottomInset() + 24.dp)
            .background(Brush.verticalGradient(listOf(background.copy(alpha = 0f), background))),
    )
}

// La stessa in alto, sotto l'ora e le icone di stato: qui resta piena fin quasi in fondo.
@Composable
internal fun BoxScope.TopFade() {
    val background = NtnTheme.colors.background
    val status = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .height(status + 24.dp)
            .background(Brush.verticalGradient(0f to background, 0.55f to background.copy(alpha = 0.92f), 1f to background.copy(alpha = 0f))),
    )
}
