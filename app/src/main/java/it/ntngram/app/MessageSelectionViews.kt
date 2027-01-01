package it.ntngram.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.CloseIcon
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.named

// Come si mostra un messaggio mentre se ne stanno scegliendo diversi. onToggle è null per quelli che non si
// possono scegliere (non ancora partiti): restano fermi, senza casella.
internal class MessageSelectionMark(
    val checked: Boolean,
    val description: String,
    val onToggle: (() -> Unit)?,
)

// Sta sopra il messaggio e ne prende tutti i tocchi: foto, link e reazioni sotto non rispondono.
@Composable
internal fun MessageSelectionOverlay(mark: MessageSelectionMark, modifier: Modifier) {
    val colors = NtnTheme.colors
    val toggle = mark.onToggle
    Box(
        modifier
            .background(if (mark.checked) colors.text.copy(alpha = 0.1f) else Color.Transparent, RoundedCornerShape(12.dp))
            .then(
                if (toggle == null) {
                    Modifier.clickable(interactionSource = null, indication = null) {}
                } else {
                    Modifier.toggleable(value = mark.checked, role = Role.Checkbox) { toggle() }
                },
            )
            .semantics { contentDescription = mark.description },
    ) {
        if (toggle != null) {
            Box(Modifier.align(Alignment.CenterStart).padding(start = 4.dp)) { CheckBox(mark.checked) }
        }
    }
}

// In alto, al posto del nome della chat: la X per uscire e quanti sono scelti.
@Composable
internal fun MessageSelectionHeader(count: Int, onClose: () -> Unit) =
    SelectionHeader(if (count == 1) tr(R.string.selezionati_uno) else tr(R.string.selezionati_n, count), onClose)

@Composable
internal fun SelectionHeader(title: String, onClose: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClose)
                .named(tr(R.string.annulla_selezione)),
            contentAlignment = Alignment.Center,
        ) {
            CloseIcon()
        }
        NtnText(
            title,
            NtnTheme.type.title.copy(fontSize = 22.sp, lineHeight = 28.sp, textAlign = TextAlign.Center),
            Modifier.weight(1f),
            maxLines = 1,
        )
        // Lo stesso spazio della X, così il titolo resta al centro.
        Spacer(Modifier.size(48.dp))
    }
}

// In basso, al posto della barra di scrittura. Un'azione che non vale per tutti i messaggi scelti non c'è.
// shown dice quali pulsanti disegnare, ready se si possono già toccare.
@Composable
internal fun MessageSelectionBar(
    shown: SelectionActions?,
    ready: Boolean,
    onForward: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = NtnTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (ready && shown != null && !shown.canDelete) {
            NtnText(
                tr(R.string.non_tutti_eliminabili),
                NtnTheme.type.bodySmall.copy(textAlign = TextAlign.Center),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                color = colors.textSecondary,
            )
        }
        Row(
            Modifier
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(colors.surface)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (shown?.canForward == true) SelectionAction(tr(R.string.inoltra), colors.text, ready, onForward)
            if (shown?.canCopy == true) SelectionAction(tr(R.string.copia), colors.text, ready, onCopy)
            if (shown?.canDelete == true) SelectionAction(tr(R.string.elimina), colors.danger, ready, onDelete)
        }
    }
}

@Composable
internal fun SelectionAction(label: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        NtnText(label, NtnTheme.type.body, color = color)
    }
}
