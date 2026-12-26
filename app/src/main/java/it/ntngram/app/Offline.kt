package it.ntngram.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.NothingRed
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.Connection
import kotlinx.coroutines.delay

// Vero quando il collegamento a Telegram manca da qualche secondo. TDLib parte sempre scollegata
// (vedi NetworkGate): senza l'attesa l'avviso lampeggerebbe a ogni apertura.
@Composable
fun rememberOffline(connection: Connection): Boolean {
    val down = connection == Connection.WaitingForNetwork || connection == Connection.Connecting
    var offline by remember { mutableStateOf(false) }
    LaunchedEffect(down) {
        if (down) delay(OFFLINE_AFTER_MS)
        offline = down
    }
    return offline && down
}

val LocalOffline = compositionLocalOf { false }

// La pastiglia "In attesa di rete", in basso al centro. Lista chat, chat e ricerca la mettono sopra la loro
// barra; nelle altre pagine la mette MainActivity. Non si tocca: i tocchi passano a quello che c'è sotto.
@Composable
fun OfflinePill(modifier: Modifier = Modifier, visible: Boolean = LocalOffline.current) {
    AnimatedVisibility(
        visible,
        modifier,
        enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 2 },
        exit = fadeOut(tween(220)) + slideOutVertically(tween(220)) { it / 2 },
        label = "avviso di rete",
    ) {
        Row(
            Modifier
                .heightIn(min = 32.dp)
                .background(NtnTheme.colors.raised, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).background(NothingRed, CircleShape))
            NtnText(tr(R.string.in_attesa_di_rete), NtnTheme.type.bodySmall.copy(fontWeight = FontWeight.Medium), maxLines = 1)
        }
    }
}

private const val OFFLINE_AFTER_MS = 3_000L
