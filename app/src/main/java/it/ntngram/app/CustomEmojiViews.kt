package it.ntngram.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.symbolsInColor
import it.ntngram.app.tdlib.CustomEmojis
import it.ntngram.app.tdlib.StyleKind
import it.ntngram.app.tdlib.TextStyleSpan

// Le emoji personalizzate conosciute; null dove non c'è Telegram (per esempio nella guida): resta l'emoji normale.
val LocalCustomEmojis = compositionLocalOf<CustomEmojis?> { null }

// Oltre questo numero, le emoji personalizzate di un messaggio restano ferme: animarle tutte peserebbe sulla batteria.
private const val MOVING_MAX = 8

internal fun customEmojiKey(id: Long): String = "emoji$id"

// I disegni da mettere nel testo preparato con styledText, al posto delle emoji personalizzate.
@Composable
fun customEmojiContent(styles: List<TextStyleSpan>, color: Color, size: TextUnit, moving: Boolean = false): Map<String, InlineTextContent> {
    val spans = styles.filter { it.kind == StyleKind.CustomEmoji }
    if (spans.isEmpty()) return emptyMap()
    val ids = spans.map { it.emojiId }.distinct()
    val move = moving && spans.size <= MOVING_MAX
    val source = LocalCustomEmojis.current
    LaunchedEffect(source, ids) { source?.request(ids) }
    return remember(ids, color, size, move) {
        ids.associate { id ->
            customEmojiKey(id) to InlineTextContent(Placeholder(1.25.em, 1.25.em, PlaceholderVerticalAlign.TextCenter)) { emoji ->
                CustomEmojiView(id, emoji, color, size, Modifier.fillMaxSize(), move)
            }
        }
    }
}

// Una emoji personalizzata. Finché il disegno non è pronto si vede l'emoji normale.
@Composable
internal fun CustomEmojiView(id: Long, fallback: String, color: Color, size: TextUnit, modifier: Modifier, moving: Boolean = false) {
    val source = LocalCustomEmojis.current
    val known = source?.state?.collectAsState()?.value?.get(id)
    Box(modifier, contentAlignment = Alignment.Center) {
        if (known == null) {
            Fallback(fallback, color, size)
            return@Box
        }
        val files = LocalFiles.current
        val shown = stickerFileId(known.media, moving)
        // Si legge solo lo stato di questo file: la mappa cambia a ogni download.
        val file by remember(shown, files) { derivedStateOf { files.value[shown] } }
        var ready by remember(shown) { mutableStateOf(false) }
        if (!ready) Fallback(known.emoji.ifEmpty { fallback }, color, size)
        val drawing = Modifier.fillMaxSize().then(if (known.repaint) Modifier.repainted(color) else Modifier)
        StickerView(known.media, file?.let { mapOf(shown to it) }.orEmpty(), LocalDownload.current, drawing, moving, onReady = { ready = true })
    }
}

@Composable
private fun Fallback(emoji: String, color: Color, size: TextUnit) {
    NtnText(symbolsInColor(emoji), NtnTheme.type.body.copy(fontSize = size, lineHeight = size), color = color, maxLines = 1)
}

// Del disegno resta la forma, nel colore del testo.
private fun Modifier.repainted(color: Color): Modifier {
    val paint = Paint().apply { colorFilter = ColorFilter.tint(color, BlendMode.SrcIn) }
    return drawWithContent {
        drawIntoCanvas { canvas ->
            canvas.saveLayer(Rect(0f, 0f, size.width, size.height), paint)
            drawContent()
            canvas.restore()
        }
    }
}
