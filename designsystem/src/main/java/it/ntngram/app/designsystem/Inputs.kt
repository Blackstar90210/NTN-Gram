package it.ntngram.app.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Pill = RoundedCornerShape(28.dp)

// Campo di testo a pillola da 56dp, come la ricerca di Nothing OS 5.0.
@Composable
fun NtnTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    style: TextStyle = NtnTheme.type.body,
    // Lo spazio a destra del testo: di più se sopra il campo sta un pulsante.
    endPadding: Dp = 24.dp,
    onDone: () -> Unit = {},
) {
    val colors = NtnTheme.colors
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = style.copy(color = colors.text),
        cursorBrush = SolidColor(colors.text),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        decorationBox = { field ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(colors.raised, Pill)
                    .padding(start = 24.dp, end = endPadding),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    NtnText(placeholder, style, color = colors.textSecondary, maxLines = 1)
                }
                field()
            }
        },
    )
}

// Campo largo da 64dp con gli angoli delle righe, per i moduli (nome di un gruppo, descrizione).
// Con lines maggiore di 1 il testo va a capo e il campo cresce con lui.
@Composable
fun NtnBoxField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    lines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalize: Boolean = true,
) {
    val colors = NtnTheme.colors
    val style = NtnTheme.type.body.copy(fontSize = 17.sp, lineHeight = 23.sp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        // Il lettore di schermo dice a cosa serve il campo anche quando è già scritto.
        modifier = modifier.fillMaxWidth().named(placeholder),
        singleLine = lines == 1,
        textStyle = style.copy(color = colors.text),
        cursorBrush = SolidColor(colors.text),
        keyboardOptions = KeyboardOptions(
            capitalization = if (capitalize) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            autoCorrectEnabled = capitalize,
            keyboardType = keyboardType,
            imeAction = if (lines == 1) ImeAction.Done else ImeAction.Default,
        ),
        decorationBox = { field ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (lines == 1) 64.dp else 112.dp)
                    .background(colors.surface, RoundedCornerShape(16.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                contentAlignment = if (lines == 1) Alignment.CenterStart else Alignment.TopStart,
            ) {
                if (value.isEmpty()) NtnText(placeholder, style, color = colors.textSecondary, maxLines = lines)
                field()
            }
        },
    )
}

// Pulsante principale: pillola invertita rispetto al tema, come i chip scelti.
@Composable
fun NtnButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    // Falso per il secondo pulsante di una coppia: grigio, con la scritta normale.
    primary: Boolean = true,
    destructive: Boolean = false,
) {
    val colors = NtnTheme.colors
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(Pill)
            .background(if (enabled && primary) colors.inverse else colors.raised)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        NtnText(
            text,
            NtnTheme.type.body.copy(fontWeight = FontWeight.Medium),
            color = when {
                !enabled -> colors.textSecondary
                destructive -> colors.danger
                primary -> colors.onInverse
                else -> colors.text
            },
        )
    }
}

// Riga singola che esegue un'azione, per esempio "Esci" in rosso.
@Composable
fun ActionRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = NtnTheme.colors.text,
) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(NtnTheme.colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        NtnText(text, NtnTheme.type.body, color = color)
    }
}
