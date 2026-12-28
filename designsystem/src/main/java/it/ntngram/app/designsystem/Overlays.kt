package it.ntngram.app.designsystem

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.ColumnScope
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.launch

// Il menu sta sotto l'elemento toccato, o sopra se sotto non c'è spazio,
// e non esce mai dallo schermo.
private class BelowOrAbove(private val alignEnd: Boolean, private val gap: Int) : PopupPositionProvider {
    // Aperto sopra: l'animazione parte dal basso, cioè sempre dal lato del dito.
    var above by mutableStateOf(false)
        private set

    val origin: TransformOrigin get() = TransformOrigin(if (alignEnd) 1f else 0f, if (above) 1f else 0f)

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = if (alignEnd) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val below = anchorBounds.bottom + gap
        above = below + popupContentSize.height > windowSize.height
        val y = if (above) anchorBounds.top - gap - popupContentSize.height else below
        return IntOffset(
            x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
        )
    }
}

// I menu ricevono i tocchi e il gesto indietro, ma lasciano la tastiera com'è: se è aperta resta aperta,
// altrimenti la barra di scrittura salterebbe in fondo proprio mentre il menu compare.
private val OverKeyboard = PopupProperties(flags = WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)

// icon: un disegno prima del nome, con il colore della voce. checked: la voce scelta adesso, con la spunta a destra.
data class MenuItem(
    val label: String,
    val destructive: Boolean = false,
    val icon: (@Composable (Color) -> Unit)? = null,
    val checked: Boolean = false,
    val onClick: () -> Unit,
)

// Menu a comparsa con le misure dei menu di sistema di Android: testo 16sp,
// voci alte 48dp, larghezza che segue la voce più lunga. Si apre ingrandendosi
// dall'angolo vicino al dito e si chiude in dissolvenza, come in Nothing OS.
@Composable
fun NtnMenu(items: List<MenuItem>, onDismiss: () -> Unit, alignEnd: Boolean = false) = NtnPopup(onDismiss, alignEnd) { close ->
    items.forEach { item ->
        val color = if (item.destructive) NtnTheme.colors.danger else NtnTheme.colors.text
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) { close(item.onClick) }
                .then(if (item.checked) Modifier.semantics { selected = true } else Modifier)
                .padding(horizontal = 20.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item.icon?.invoke(color)
            // Con l'icona davanti lo spazio è meno: piuttosto va a capo.
            NtnText(item.label, NtnTheme.type.body, color = color, maxLines = if (item.icon == null) 1 else 2)
            if (item.checked) {
                Spacer(Modifier.weight(1f))
                Box(Modifier.clearAndSetSemantics {}) { CheckIcon(read = false, color = color, modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

// Lo stesso riquadro dei menu, con dentro righe proprie. close chiude e poi esegue.
@Composable
fun NtnPopup(
    onDismiss: () -> Unit,
    alignEnd: Boolean = false,
    maxWidth: Dp = 280.dp,
    content: @Composable ColumnScope.(close: (() -> Unit) -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val shown = remember { Animatable(0f) }
    val position = remember(alignEnd) { BelowOrAbove(alignEnd, gap = 16) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(150, easing = LinearOutSlowInEasing)) }
    // Prima l'animazione di chiusura, poi la voce scelta.
    fun close(then: () -> Unit = {}) {
        if (closing) return
        closing = true
        scope.launch {
            shown.animateTo(0f, tween(90))
            onDismiss()
            then()
        }
    }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = { close() },
        properties = OverKeyboard,
    ) {
        Column(
            Modifier
                .graphicsLayer {
                    alpha = shown.value
                    val scale = 0.85f + 0.15f * shown.value
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = position.origin
                }
                .width(IntrinsicSize.Max)
                .widthIn(min = 168.dp, max = maxWidth)
                .clip(RoundedCornerShape(16.dp))
                .background(NtnTheme.colors.menu)
                .padding(vertical = 6.dp),
        ) {
            content { close(it) }
        }
    }
}

// La barra delle reazioni: una sola riga di emoji vicina al messaggio, nella stessa pillola scura
// dei menu. Si apre e si chiude come il menu; la reazione già messa ha lo sfondo più chiaro.
@Composable
fun NtnReactionBar(
    emojis: List<String>,
    chosen: Set<String>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    alignEnd: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val shown = remember { Animatable(0f) }
    val position = remember(alignEnd) { BelowOrAbove(alignEnd, gap = 16) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(150, easing = LinearOutSlowInEasing)) }
    fun close(then: () -> Unit = {}) {
        if (closing) return
        closing = true
        scope.launch {
            shown.animateTo(0f, tween(90))
            onDismiss()
            then()
        }
    }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = { close() },
        properties = OverKeyboard,
    ) {
        Row(
            Modifier
                .graphicsLayer {
                    alpha = shown.value
                    val scale = 0.85f + 0.15f * shown.value
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = position.origin
                }
                .clip(RoundedCornerShape(28.dp))
                .background(NtnTheme.colors.menu)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            emojis.forEach { emoji ->
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (emoji in chosen) NtnTheme.colors.raised else Color.Transparent)
                        .clickable(role = Role.Button) { close { onPick(emoji) } },
                    contentAlignment = Alignment.Center,
                ) {
                    NtnText(emojiInColor(emoji), NtnTheme.type.body.copy(fontSize = 24.sp, lineHeight = 30.sp))
                }
            }
        }
    }
}

data class PanelButton(val label: String, val primary: Boolean = false, val onClick: () -> Unit)

// Finestra allineata a sinistra con un contenuto proprio (un indirizzo, un elenco di voci) e i pulsanti affiancati.
// Se il contenuto è troppo lungo scorre, e i pulsanti restano sempre visibili. close chiude e poi esegue.
@Composable
fun NtnPanel(
    title: String,
    text: String,
    buttons: List<PanelButton>,
    onDismiss: () -> Unit,
    content: (@Composable (close: (() -> Unit) -> Unit) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val shown = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(100)) }
    fun close(then: () -> Unit = {}) {
        if (closing) return
        closing = true
        scope.launch {
            shown.animateTo(0f, tween(90))
            onDismiss()
            then()
        }
    }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .graphicsLayer { alpha = shown.value }
                .padding(horizontal = 11.dp, vertical = 24.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(NtnTheme.colors.menu)
                .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 16.dp),
        ) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                NtnText(title, NtnTheme.type.title.copy(fontSize = 24.sp, lineHeight = 30.sp), Modifier.padding(horizontal = 8.dp))
                Spacer(Modifier.height(8.dp))
                NtnText(
                    text,
                    NtnTheme.type.body.copy(fontSize = 15.sp),
                    Modifier.padding(horizontal = 8.dp),
                    color = NtnTheme.colors.textSecondary,
                )
                if (content != null) {
                    Spacer(Modifier.height(14.dp))
                    content { close(it) }
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                buttons.forEach { button ->
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(if (button.primary) NtnTheme.colors.inverse else NtnTheme.colors.dialogButton)
                            .clickable(role = Role.Button) { close(button.onClick) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        NtnText(
                            button.label,
                            NtnTheme.type.body.copy(textAlign = TextAlign.Center),
                            color = if (button.primary) NtnTheme.colors.onInverse else NtnTheme.colors.text,
                        )
                    }
                }
            }
        }
    }
}

data class DialogButton(val label: String, val destructive: Boolean = false, val onClick: () -> Unit)

// Finestra di dialogo dell'app Foto: scheda quasi a tutta larghezza, titolo
// centrato, domanda in grigio, pulsanti impilati come un gruppo di righe con
// l'azione distruttiva in rosso e in alto.
@Composable
fun NtnDialog(title: String, text: String, buttons: List<DialogButton>, onDismiss: () -> Unit, content: (@Composable () -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    val shown = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(100)) }
    // Come nei menu: prima la finestra svanisce, poi parte l'azione scelta.
    fun close(then: () -> Unit = {}) {
        if (closing) return
        closing = true
        scope.launch {
            shown.animateTo(0f, tween(90))
            onDismiss()
            then()
        }
    }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .graphicsLayer { alpha = shown.value }
                .fillMaxWidth()
                .padding(horizontal = 11.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(NtnTheme.colors.menu)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(16.dp))
            NtnText(title, NtnTheme.type.headline.copy(fontSize = 24.sp, lineHeight = 30.sp, textAlign = TextAlign.Center))
            Spacer(Modifier.height(8.dp))
            NtnText(
                text,
                NtnTheme.type.body.copy(textAlign = TextAlign.Center),
                Modifier.padding(horizontal = 8.dp),
                color = NtnTheme.colors.textSecondary,
            )
            Spacer(Modifier.height(24.dp))
            if (content != null) {
                content()
                Spacer(Modifier.height(16.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                buttons.forEachIndexed { index, button ->
                    val top = if (index == 0) 8.dp else 2.dp
                    val bottom = if (index == buttons.lastIndex) 8.dp else 2.dp
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(top, top, bottom, bottom))
                            .background(NtnTheme.colors.dialogButton)
                            .clickable(role = Role.Button) { close(button.onClick) },
                        contentAlignment = Alignment.Center,
                    ) {
                        NtnText(
                            button.label,
                            NtnTheme.type.body.copy(fontSize = 18.sp, textAlign = TextAlign.Center),
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            color = if (button.destructive) NtnTheme.colors.danger else NtnTheme.colors.text,
                        )
                    }
                }
            }
        }
    }
}
