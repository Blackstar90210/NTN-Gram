package it.ntngram.app.designsystem

import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun NtnText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = NtnTheme.colors.text,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(
        text = symbolsInColor(text),
        modifier = modifier,
        style = style.copy(color = color),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

// Telegram manda le emoji di un solo carattere (☃, ✍, 🕊) senza il segno "a colori": senza, il telefono può
// disegnarle come simboli di testo. Vale solo a schermo: a Telegram torna l'emoji com'è arrivata.
fun emojiInColor(emoji: String): String =
    if (emoji.codePointCount(0, emoji.length) == 1) emoji + "\uFE0F" else emoji

// Dentro un testo, i simboli che sono anche emoji (☺, ☃, ✉, ✔) senza il segno "a colori" si disegnano in bianco e nero:
// ☺ e ☹ con il carattere Geist, gli altri con i simboli del telefono. Il segno si aggiunge solo a schermo;
// se c'è già, se è chiesta la forma di testo o se segue il colore della pelle, non cambia niente.
fun symbolsInColor(text: String, isSymbol: (Int) -> Boolean = ::isTextEmoji): String {
    if (text.none { it in '\u2600'..'\u27BF' || it == '\uD83C' || it == '\uD83D' }) return text
    return buildString(text.length + 8) {
        var i = 0
        while (i < text.length) {
            val code = text.codePointAt(i)
            appendCodePoint(code)
            i += Character.charCount(code)
            if ((code in 0x2600..0x27BF || code >= 0x1F000) && isSymbol(code)) {
                val next = if (i < text.length) text.codePointAt(i) else 0
                if (next != 0xFE0F && next != 0xFE0E && next !in 0x1F3FB..0x1F3FF) append('\uFE0F')
            }
        }
    }
}

// Emoji che senza il segno valgono come testo.
private fun isTextEmoji(code: Int): Boolean =
    UCharacter.hasBinaryProperty(code, UProperty.EMOJI) && !UCharacter.hasBinaryProperty(code, UProperty.EMOJI_PRESENTATION)

// Titolo di sezione in maiuscolo, come "FISSATE" nella lista chat.
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    NtnText(
        text = text.uppercase(),
        style = NtnTheme.type.label,
        modifier = modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

// Forma di una riga in un gruppo: 16dp agli angoli esterni del gruppo, 4dp a quelli interni.
fun groupShape(index: Int, lastIndex: Int): RoundedCornerShape {
    val top = if (index == 0) 16.dp else 4.dp
    val bottom = if (index == lastIndex) 16.dp else 4.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

// Righe raggruppate: 2dp tra una riga e l'altra.
@Composable
fun GroupedRows(rows: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    val colors = NtnTheme.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { index, (label, value) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .background(colors.surface, groupShape(index, rows.lastIndex))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NtnText(label, NtnTheme.type.body, Modifier.weight(1f), maxLines = 1)
                Spacer(Modifier.width(16.dp))
                NtnText(value, NtnTheme.type.bodySmall, color = colors.textSecondary, maxLines = 1)
            }
        }
    }
}

// Una riga di informazione: il valore sta a destra, oppure sotto l'etichetta se è lungo.
// trailing: un disegno in fondo a destra.
data class DetailRow(
    val label: String,
    val value: String? = null,
    val detail: String? = null,
    val trailing: (@Composable () -> Unit)? = null,
)

@Composable
fun DetailRows(rows: List<DetailRow>, modifier: Modifier = Modifier) {
    val colors = NtnTheme.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { index, row ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .background(colors.surface, groupShape(index, rows.lastIndex))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    NtnText(row.label, NtnTheme.type.body, maxLines = 1)
                    row.detail?.let { NtnText(it, NtnTheme.type.bodySmall, color = colors.textSecondary) }
                }
                row.value?.let {
                    Spacer(Modifier.width(16.dp))
                    NtnText(it, NtnTheme.type.bodySmall, color = colors.textSecondary, maxLines = 1)
                }
                row.trailing?.let {
                    Spacer(Modifier.width(16.dp))
                    it()
                }
            }
        }
    }
}

// Una riga che apre un'altra pagina, con il valore attuale in grigio e la freccia.
data class LinkRow(val label: String, val value: String? = null, val onClick: () -> Unit)

// before e after: quante righe d'altro tipo (interruttori) continuano lo stesso riquadro sopra e sotto.
@Composable
fun LinkRows(rows: List<LinkRow>, modifier: Modifier = Modifier, before: Int = 0, after: Int = 0) {
    val colors = NtnTheme.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { index, row ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(groupShape(index + before, rows.lastIndex + before + after))
                    .background(colors.surface)
                    .clickable(role = Role.Button, onClick = row.onClick)
                    .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NtnText(row.label, NtnTheme.type.body, Modifier.weight(1f), maxLines = 1)
                row.value?.let {
                    Spacer(Modifier.width(16.dp))
                    NtnText(it, NtnTheme.type.bodySmall, color = colors.textSecondary, maxLines = 1)
                }
                Spacer(Modifier.width(4.dp))
                ChevronIcon()
            }
        }
    }
}

// Scelta di una sola voce in un gruppo di righe: la scelta ha la spunta.
@Composable
fun ChoiceRows(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = NtnTheme.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { index, option ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(groupShape(index, options.lastIndex))
                    .background(colors.surface)
                    .clickable(role = Role.RadioButton) { onSelect(index) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NtnText(option, NtnTheme.type.body, Modifier.weight(1f), maxLines = 1)
                if (index == selected) {
                    Spacer(Modifier.width(16.dp))
                    CheckIcon(read = false, color = colors.text, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

// Interruttore da 52x32dp: acceso si inverte rispetto al tema, come nelle Impostazioni di Nothing.
@Composable
fun NtnSwitch(checked: Boolean, modifier: Modifier = Modifier) {
    val colors = NtnTheme.colors
    // Il pallino scorre e i colori sfumano in 150ms.
    val spec = tween<Float>(150)
    val position by animateFloatAsState(if (checked) 1f else 0f, spec, label = "interruttore")
    val track by animateColorAsState(if (checked) colors.inverse else colors.raised, tween(150), label = "binario")
    val knob by animateColorAsState(if (checked) colors.onInverse else colors.textSecondary, tween(150), label = "pallino")
    Box(
        modifier
            .size(width = 52.dp, height = 32.dp)
            .background(track, CircleShape)
            .padding(4.dp),
    ) {
        Box(
            Modifier
                .offset(x = 20.dp * position)
                .size(24.dp)
                .background(knob, CircleShape),
        )
    }
}

// Riga singola con l'interruttore a destra: si tocca tutta la riga.
@Composable
fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(NtnTheme.colors.surface)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            NtnText(label, NtnTheme.type.body, maxLines = 1)
            subtitle?.let { NtnText(it, NtnTheme.type.bodySmall, color = NtnTheme.colors.textSecondary, maxLines = 1) }
        }
        Spacer(Modifier.width(16.dp))
        NtnSwitch(checked)
    }
}
