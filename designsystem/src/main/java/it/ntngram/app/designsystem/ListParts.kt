package it.ntngram.app.designsystem

import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Cerchio con l'iniziale nel carattere a punti, al posto della foto.
@Composable
fun Avatar(initial: String, modifier: Modifier = Modifier, size: Dp = 48.dp, color: Color = NtnTheme.colors.avatar) {
    Box(
        modifier
            .size(size)
            .background(color, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        NtnText(
            initial,
            NtnTheme.type.initial.copy(fontSize = (size.value * 0.46f).sp, lineHeight = (size.value * 0.46f).sp),
        )
    }
}

// Chip da 36dp, con il numero in apice.
@Composable
fun Chip(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val colors = NtnTheme.colors
    // Cambiando filtro i colori sfumano invece di scattare.
    val textColor by animateColorAsState(if (selected) colors.onChipSelected else colors.idle, tween(150), label = "testo chip")
    val chipColor by animateColorAsState(if (selected) colors.chipSelected else colors.raised, tween(150), label = "chip")
    Row(
        Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(chipColor)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NtnText(label, NtnTheme.type.body, color = textColor)
        if (count > 0) {
            NtnText(
                count.toString(),
                NtnTheme.type.label.copy(fontSize = 11.sp, letterSpacing = 0.sp),
                Modifier.padding(start = 3.dp, bottom = 8.dp),
                color = textColor,
            )
        }
    }
}

// Contatore dei non letti: invertito rispetto al tema, grigio se la chat è silenziata.
@Composable
fun Badge(text: String, muted: Boolean = false) {
    val colors = NtnTheme.colors
    Box(
        Modifier
            .height(22.dp)
            .defaultMinSize(minWidth = 22.dp)
            .background(if (muted) colors.raised else colors.inverse, RoundedCornerShape(11.dp))
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        NtnText(
            text,
            NtnTheme.type.label.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
            color = if (muted) colors.idle else colors.onInverse,
        )
    }
}

// Menzione: il rosso indica qualcuno che ti cerca, cioè una presenza.
@Composable
fun MentionBadge() {
    Box(
        Modifier
            .size(22.dp)
            .background(NothingRed, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        NtnText("@", NtnTheme.type.label.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp), color = Color.White)
    }
}

// Pulsante rotondo da 56dp della barra in basso.
@Composable
fun NavCircle(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    // Cosa fa la pressione lunga, per il lettore di schermo.
    longClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(NtnTheme.colors.navSide)
            .combinedClickable(role = Role.Button, onLongClickLabel = longClickLabel, onLongClick = onLongClick, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
