package it.ntngram.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.foundation.text.appendInlineContent
import it.ntngram.app.designsystem.symbolsInColor
import it.ntngram.app.tdlib.LinkKind
import it.ntngram.app.tdlib.StyleKind
import it.ntngram.app.tdlib.TextLink
import it.ntngram.app.tdlib.TextStyleSpan

// Il testo del messaggio con link, @nomi e #hashtag sottolineati e toccabili.
fun linkedText(text: String, links: List<TextLink>, color: Color, onLink: (TextLink) -> Unit): AnnotatedString =
    buildAnnotatedString {
        var at = 0
        links.sortedBy { it.start }.forEach { link ->
            if (link.start < at || link.end > text.length) return@forEach
            append(text.substring(at, link.start))
            val style = TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline))
            withLink(LinkAnnotation.Clickable(link.target, style) { onLink(link) }) {
                append(text.substring(link.start, link.end))
            }
            at = link.end
        }
        append(text.substring(at))
    }

// Il testo con la formattazione di Telegram (grassetto, corsivo, sottolineato, barrato, spoiler,
// codice, citazioni) oltre ai link. Gli spoiler restano coperti finché non si toccano:
// revealed contiene l'inizio di quelli già scoperti.
// Al posto delle emoji personalizzate resta un segnaposto: i disegni li dà customEmojiContent.
fun styledText(
    text: String,
    links: List<TextLink>,
    styles: List<TextStyleSpan>,
    color: Color,
    revealed: Set<Int>,
    onReveal: (Int) -> Unit,
    onLink: (TextLink) -> Unit,
    // false nelle anteprime (lista chat): lo spoiler resta coperto e il tocco passa alla riga.
    interactive: Boolean = true,
): AnnotatedString = buildAnnotatedString {
    val cuts = sortedSetOf(0, text.length)
    links.forEach { cuts.add(it.start.coerceIn(0, text.length)); cuts.add(it.end.coerceIn(0, text.length)) }
    styles.forEach { cuts.add(it.start.coerceIn(0, text.length)); cuts.add(it.end.coerceIn(0, text.length)) }
    val points = cuts.toList()
    for (i in 0 until points.size - 1) {
        val from = points[i]
        val to = points[i + 1]
        val active = styles.filter { it.start <= from && it.end >= to }
        val spoiler = active.firstOrNull { it.kind == StyleKind.Spoiler && it.start !in revealed }
        val custom = active.firstOrNull { it.kind == StyleKind.CustomEmoji }
        if (custom != null && spoiler == null) {
            // Un'altra formattazione può dividerla in due: il disegno resta uno.
            if (custom.start == from) appendInlineContent(customEmojiKey(custom.emojiId), text.substring(from, custom.end))
            continue
        }
        val link = if (spoiler == null) links.firstOrNull { it.start <= from && it.end >= to } else null
        val tint = color.copy(alpha = 0.14f)
        val style = SpanStyle(
            fontWeight = if (active.any { it.kind == StyleKind.Bold }) FontWeight.Bold else null,
            fontStyle = if (active.any { it.kind == StyleKind.Italic }) FontStyle.Italic else null,
            fontFamily = if (active.any { it.kind == StyleKind.Code || it.kind == StyleKind.Pre }) FontFamily.Monospace else null,
            textDecoration = listOfNotNull(
                TextDecoration.Underline.takeIf { active.any { it.kind == StyleKind.Underline } },
                TextDecoration.LineThrough.takeIf { active.any { it.kind == StyleKind.Strike } },
            ).takeIf { it.isNotEmpty() }?.let { TextDecoration.combine(it) },
            background = when {
                spoiler != null -> Color.Unspecified
                active.any { it.kind == StyleKind.Code || it.kind == StyleKind.Pre || it.kind == StyleKind.Quote } -> tint
                else -> Color.Unspecified
            },
            color = if (spoiler != null) color.copy(alpha = 0.7f) else Color.Unspecified,
        )
        val part = text.substring(from, to).let { if (spoiler != null) it.asDots() else symbolsInColor(it) }
        withStyle(style) {
            when {
                spoiler != null && !interactive -> append(part)
                spoiler != null ->
                    withLink(LinkAnnotation.Clickable("spoiler${spoiler.start}") { onReveal(spoiler.start) }) { append(part) }
                link != null -> {
                    val linkStyle = TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline))
                    withLink(LinkAnnotation.Clickable(link.target, linkStyle) { onLink(link) }) { append(part) }
                }
                else -> append(part)
            }
        }
    }
}

// Lo spoiler è una serie di puntini al posto delle lettere, come i punti della matrice di Nothing.
fun String.asDots(): String = map { if (it.isWhitespace()) it else '•' }.joinToString("")

// Il testo con gli spoiler sostituiti da puntini: per le notifiche e dove non si può scoprirli.
fun maskSpoilers(text: String, styles: List<TextStyleSpan>): String {
    val spoilers = styles.filter { it.kind == StyleKind.Spoiler }
    if (spoilers.isEmpty()) return text
    val out = StringBuilder(text)
    spoilers.forEach { span ->
        for (i in span.start.coerceAtLeast(0) until span.end.coerceAtMost(text.length)) {
            if (!text[i].isWhitespace()) out.setCharAt(i, '•')
        }
    }
    return out.toString()
}

// "example.com" diventa "https://example.com": Telegram segnala anche gli indirizzi senza schema.
fun webUri(target: String): String =
    if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(target)) target else "https://$target"

// t.me/nome apre la chat dentro NTN-Gram; null per gli altri link.
fun telegramUsername(url: String): String? {
    val match = Regex("^(?:https?://)?(?:www\\.)?(?:t\\.me|telegram\\.me)/([A-Za-z0-9_]{4,32})/?$").find(url.trim())
        ?: return null
    val name = match.groupValues[1]
    return name.takeUnless { it.lowercase() in reservedPaths }
}

private val reservedPaths = setOf("joinchat", "addstickers", "addemoji", "share", "proxy", "socks", "login", "setlanguage")

// Apre l'app di posta con un messaggio già scritto: SENDTO chiama solo le app di posta.
fun openMail(context: Context, mailto: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse(mailto)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    false
}

// Apre un link con l'app adatta del telefono: browser, posta, telefono.
fun openExternal(context: Context, uri: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    false
}
