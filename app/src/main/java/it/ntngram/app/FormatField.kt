package it.ntngram.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuComponent
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuData
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.foundation.text.input.ExpandPolicy
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import it.ntngram.app.tdlib.StyleKind
import it.ntngram.app.tdlib.StyledText
import it.ntngram.app.tdlib.TextStyleSpan
import it.ntngram.app.tdlib.WritableStyles
import it.ntngram.app.tdlib.hasStyle
import it.ntngram.app.tdlib.joinStyles
import it.ntngram.app.tdlib.toggleStyle
import kotlin.reflect.KProperty

// Il testo della barra di scrittura con la sua formattazione. Sta in un posto solo, il campo stesso: con due copie
// da tenere allineate, scrivendo in fretta la più vecchia poteva cancellare le ultime lettere.
internal class MessageField(initial: StyledText) {
    val state = TextFieldState(initial.text)
    // L'ultimo testo messo dall'app (bozza, modifica, barra svuotata), per distinguerlo da quello scritto a mano.
    var placed = initial.text
        private set

    init {
        if (initial.styles.isNotEmpty()) state.edit { setFormats(initial.styles) }
    }

    var styled: StyledText
        get() = StyledText(state.text.toString(), state.formats())
        set(value) {
            placed = value.text
            if (styled != value) {
                state.edit {
                    setFormats(emptyList())
                    replace(0, length, value.text)
                    setFormats(value.styles)
                    placeCursorAtEnd()
                }
            }
        }

    // Cambia solo la fine del testo: il resto tiene la sua formattazione.
    fun replaceEnd(removed: Int, added: String) {
        placed = state.text.toString().dropLast(removed) + added
        state.edit {
            replace(length - removed, length, added)
            placeCursorAtEnd()
        }
    }

    // Per ritrovare il testo dopo una rotazione dello schermo.
    companion object {
        val Saver = listSaver<MessageField, String>(
            save = { field -> field.styled.let { listOf(it.text, writeStyles(it.styles)) } },
            restore = { (text, styles) -> MessageField(StyledText(text, readStyles(styles, text.length))) },
        )
    }

    operator fun getValue(owner: Any?, property: KProperty<*>): String = state.text.toString()

    operator fun setValue(owner: Any?, property: KProperty<*>, value: String) {
        styled = StyledText(value)
    }
}

// Mentre si scrive lo spoiler si legge: si vede solo un fondo grigio, che va bene sul chiaro e sullo scuro.
private val SpoilerFill = Color(0x66808080)

private fun lookOf(kind: StyleKind): SpanStyle? = when (kind) {
    StyleKind.Bold -> SpanStyle(fontWeight = FontWeight.Bold)
    StyleKind.Italic -> SpanStyle(fontStyle = FontStyle.Italic)
    StyleKind.Underline -> SpanStyle(textDecoration = TextDecoration.Underline)
    StyleKind.Spoiler -> SpanStyle(background = SpoilerFill)
    else -> null
}

internal fun TextFieldState.formats(): List<TextStyleSpan> = joinStyles(
    textStyles.getSpanStyles(TextRange(0, text.length)).flatMap { range ->
        WritableStyles.filter { lookOf(it) == range.item }.map { TextStyleSpan(range.start, range.end, it) }
    },
)

private fun TextFieldBuffer.setFormats(styles: List<TextStyleSpan>) {
    getSpanStyles(TextRange(0, length)).forEach { removeStyle(it) }
    styles.forEach { span ->
        val start = span.start.coerceIn(0, length)
        val end = span.end.coerceIn(0, length)
        // Quello che si scrive subito dopo una parola formattata resta normale.
        if (end > start) lookOf(span.kind)?.let { addStyle(it, TextRange(start, end), ExpandPolicy.InsideOnly) }
    }
}

// Scrivendo sopra una parola selezionata, la sua formattazione se ne va con lei: altrimenti resterebbe sulla prima
// lettera di quella nuova. Le correzioni della tastiera non passano da una selezione e la mantengono.
internal object ReplacedFormat : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        if (originalSelection.collapsed || length == originalText.length && asCharSequence().contentEquals(originalText)) return
        val start = originalSelection.min
        val end = (originalSelection.max + length - originalText.length).coerceIn(start, length)
        getSpanStyles(TextRange(start, end)).forEach {
            val range = it.textRange
            if (range.min >= start && range.max <= end) removeStyle(it)
        }
    }
}

private object FormatKey

// Mette la voce "Formato" nel menù della selezione del campo di testo, subito dopo Copia. Aperta, al posto delle altre
// voci ci sono i formati, con la spunta su quelli già messi. Il menù resta aperto, così se ne possono scegliere più di uno.
@Composable
internal fun FormatMenu(state: TextFieldState, modifier: Modifier = Modifier, field: @Composable (Modifier) -> Unit) {
    val view = LocalView.current
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val menu = remember(view) { SystemTextMenu(view) { checkNotNull(place[0]) } }
    DisposableEffect(menu) {
        menu.start()
        onDispose { menu.dispose() }
    }
    val provider = remember(menu) {
        object : TextContextMenuProvider {
            override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) =
                menu.provider.showTextContextMenu(object : TextContextMenuDataProvider by dataProvider {
                    override fun data() = TextContextMenuData(formatAfterCopy(dataProvider.data().components))
                })
        }
    }
    CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides provider) {
        Box(modifier.onGloballyPositioned { place[0] = it }, propagateMinConstraints = true) {
            field(Modifier.formatItems(state))
        }
    }
}

private fun formatAfterCopy(items: List<TextContextMenuComponent>): List<TextContextMenuComponent> {
    val format = items.firstOrNull { it.key == FormatKey } ?: return items
    val others = items - format
    val copy = others.indexOfFirst { it.key == TextContextMenuKeys.CopyKey }
    return others.take(copy + 1) + format + others.drop(copy + 1)
}

@Composable
private fun Modifier.formatItems(state: TextFieldState): Modifier {
    var choosing by remember(state) { mutableStateOf(false) }
    LaunchedEffect(state) { snapshotFlow { state.selection }.collect { choosing = false } }
    val names = mapOf(
        StyleKind.Bold to tr(R.string.formato_grassetto),
        StyleKind.Italic to tr(R.string.formato_corsivo),
        StyleKind.Underline to tr(R.string.formato_sottolineato),
        StyleKind.Spoiler to tr(R.string.formato_spoiler),
    )
    val title = tr(R.string.formato)
    return this
        .filterTextContextMenuComponents { !choosing || it.key in WritableStyles }
        .appendTextContextMenuComponents {
            val selection = state.selection
            if (selection.collapsed) return@appendTextContextMenuComponents
            if (!choosing) {
                item(FormatKey, title) { choosing = true }
                return@appendTextContextMenuComponents
            }
            val formats = state.formats()
            WritableStyles.forEach { kind ->
                val on = hasStyle(formats, kind, selection.min, selection.max)
                item(kind, (if (on) "✓ " else "") + names.getValue(kind)) {
                    state.edit { setFormats(toggleStyle(formats, kind, selection.min, selection.max)) }
                }
            }
        }
}
