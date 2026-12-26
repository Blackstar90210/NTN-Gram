package it.ntngram.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import it.ntngram.app.tdlib.AccentColor
import it.ntngram.app.tdlib.VideoAd
import it.ntngram.app.tdlib.VideoAds
import java.net.IDN
import java.net.URI

// Le regole degli annunci di Telegram senza schermate, così si provano da sole (AdRulesTest).

// Sotto quale messaggio va ogni annuncio. posts: i messaggi (un album conta uno), dal più recente. Il primo
// annuncio sta dopo l'ultimo messaggio, gli altri risalgono con almeno `between` messaggi in mezzo.
// before: dove stavano; restano lì anche se arrivano messaggi nuovi, per non spostare quello che si legge.
fun <K> placeAds(posts: List<Long>, ads: List<K>, between: Int, before: Map<K, Long>): Map<K, Long> {
    val result = LinkedHashMap<K, Long>()
    var at = 0
    ads.forEachIndexed { index, ad ->
        if (index > 0) {
            if (between <= 0) return result
            at = maxOf(at + between, before[ad]?.let(posts::indexOf) ?: -1)
        }
        if (at >= posts.size) return result
        result[ad] = posts[at]
    }
    return result
}

// I tempi degli annunci di un video: chi lo usa fa scorrere il tempo solo mentre il video va.
class VideoAdClock(private val ads: VideoAds) {
    var current by mutableStateOf<VideoAd?>(null)
        private set
    var canClose by mutableStateOf(false)
        private set
    private var next = 0
    private var elapsed = 0L

    fun advance(ms: Long) {
        val shown = current
        if (shown == null && next >= ads.items.size) return
        elapsed += ms
        if (shown == null) {
            val wait = if (next == 0) ads.startDelay else ads.betweenDelay
            if (elapsed < wait * 1000L) return
            current = ads.items[next++]
            elapsed = 0
            canClose = current!!.minSeconds <= 0
        } else if (shown.maxSeconds > 0 && elapsed >= shown.maxSeconds * 1000L) {
            hide()
        } else {
            canClose = elapsed >= shown.minSeconds * 1000L
        }
    }

    fun hide() {
        if (current == null) return
        current = null
        canClose = false
        elapsed = 0
    }

    // Telegram ha tolto gli annunci: non ne compaiono altri.
    fun stop() {
        hide()
        next = ads.items.size
    }
}

private val telegramHosts = setOf("t.me", "www.t.me", "telegram.me", "www.telegram.me", "telegram.dog", "www.telegram.dog")

// Il link di un annuncio che si apre dentro l'app, senza domande. L'indirizzo si legge in modo severo: in
// "https://t.me@altrosito.com" o "https://altrosito.com\@t.me" il sito vero non è t.me, e si chiede conferma.
fun opensInApp(url: String): Boolean {
    if (!isTelegramLink(url)) return false
    val uri = runCatching { URI(if (url.trim().startsWith("tg:", ignoreCase = true)) url.trim() else webUri(url.trim())) }.getOrNull() ?: return false
    return when (uri.scheme?.lowercase()) {
        "tg" -> uri.rawAuthority != null
        "http", "https" -> uri.rawUserInfo == null && uri.port == -1 && uri.host?.lowercase() in telegramHosts
        else -> false
    }
}

// L'indirizzo da mostrare e poi aprire tale e quale; null se non è un sito (intent:, file: e simili non si aprono).
// I caratteri invisibili o che invertono il testo diventano codici %, e un dominio con lettere non latine
// si vede nella sua forma vera (xn--…): così non può sembrare un altro.
fun siteAddress(url: String): String? {
    // "javascript:…", "mailto:…": un tipo di indirizzo che non è un sito (ma "sito.com:8080" lo è).
    if (Regex("^\\s*[a-zA-Z][a-zA-Z0-9+.-]*:(?!//|\\d)").containsMatchIn(url)) return null
    val match = Regex("^(https?://)([^/?#\\\\]+)(.*)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(webUri(url.trim())) ?: return null
    val (scheme, host, rest) = match.destructured
    val plain = if (host.all { it.code in 33..126 }) host else runCatching { IDN.toASCII(host) }.getOrNull() ?: return null
    if (plain.any { it.code !in 33..126 } || !Regex("(\\[[0-9a-fA-F:.]+]|[^:\\[\\]]+)(:\\d{1,5})?").matches(plain.substringAfterLast('@'))) return null
    return scheme.lowercase() + plain + buildString {
        rest.codePoints().forEach { code ->
            val hidden = when (Character.getType(code).toByte()) {
                Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED,
                Character.SPACE_SEPARATOR, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                -> true
                else -> false
            }
            val char = String(Character.toChars(code))
            append(if (hidden) char.toByteArray().joinToString("") { "%%%02X".format(it) } else char)
        }
    }
}

// I sette colori di base (0-6) che TDLib lascia scegliere all'app: rosso, arancione, viola, verde, celeste, blu, rosa.
private val baseAccents = listOf(0xCC5049, 0xD67722, 0x955CDB, 0x40A920, 0x309EBA, 0x368AD1, 0xC7508B)

// Il colore di un annuncio, schiarito o scurito quanto basta per leggerlo sullo sfondo e sul pulsante,
// che ha la stessa tinta al 16%.
fun adAccent(id: Int, extra: Map<Int, AccentColor>, background: Color, text: Color): Color {
    val dark = background.luminance() < 0.5f
    val rgb = baseAccents.getOrNull(id) ?: extra[id]?.let { if (dark) it.dark else it.light } ?: baseAccents[5]
    val color = Color(0xFF000000 or (rgb.toLong() and 0xFFFFFF))
    for (step in 0..20) {
        val tried = lerp(color, text, step / 20f)
        if (contrast(tried, adTint(tried).compositeOver(background)) >= 4.5f && contrast(tried, background) >= 4.5f) return tried
    }
    return text
}

fun adTint(accent: Color): Color = accent.copy(alpha = 0.16f)

internal fun contrast(a: Color, b: Color): Float {
    val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
    return (high + 0.05f) / (low + 0.05f)
}
