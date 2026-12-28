package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi

// Un testo con la formattazione scelta da chi scrive: grassetto, corsivo, sottolineato e spoiler.
data class StyledText(val text: String, val styles: List<TextStyleSpan> = emptyList()) {
    // Senza gli spazi all'inizio e alla fine: la formattazione resta sulle stesse parole.
    fun trimmed(): StyledText {
        val start = text.length - text.trimStart().length
        val short = text.trim()
        return StyledText(short, styles.mapNotNull { span ->
            val from = (span.start - start).coerceIn(0, short.length)
            val to = (span.end - start).coerceIn(0, short.length)
            if (to > from) span.copy(start = from, end = to) else null
        })
    }
}

// I formati che si possono mettere scrivendo. Gli altri (link, codice, citazioni...) si vedono ma non si scelgono.
val WritableStyles = listOf(StyleKind.Bold, StyleKind.Italic, StyleKind.Underline, StyleKind.Spoiler)

// Se tutto il tratto ha già quel formato lo toglie, altrimenti lo mette a tutto il tratto.
fun toggleStyle(styles: List<TextStyleSpan>, kind: StyleKind, start: Int, end: Int): List<TextStyleSpan> {
    if (end <= start) return styles
    val (same, others) = styles.partition { it.kind == kind }
    val left = same.flatMap { span ->
        listOf(span.copy(end = minOf(span.end, start)), span.copy(start = maxOf(span.start, end))).filter { it.end > it.start }
    }
    return others + if (hasStyle(styles, kind, start, end)) left else joinStyles(left + TextStyleSpan(start, end, kind))
}

// Vero se ogni carattere del tratto ha quel formato.
fun hasStyle(styles: List<TextStyleSpan>, kind: StyleKind, start: Int, end: Int): Boolean =
    end > start && joinStyles(styles.filter { it.kind == kind }).any { it.start <= start && it.end >= end }

// Unisce i tratti dello stesso formato che si toccano. L'ordine è sempre lo stesso, così due testi uguali risultano uguali.
fun joinStyles(styles: List<TextStyleSpan>): List<TextStyleSpan> = styles.groupBy { it.kind }.toSortedMap().values.flatMap { same ->
    same.sortedBy { it.start }.fold(emptyList()) { done, span ->
        val last = done.lastOrNull()
        if (last != null && span.start <= last.end) done.dropLast(1) + last.copy(end = maxOf(last.end, span.end)) else done + span
    }
}

internal fun StyledText.entities(): List<TdApi.TextEntity> = joinStyles(styles).mapNotNull { span ->
    val type = when (span.kind) {
        StyleKind.Bold -> TdApi.TextEntityTypeBold()
        StyleKind.Italic -> TdApi.TextEntityTypeItalic()
        StyleKind.Underline -> TdApi.TextEntityTypeUnderline()
        StyleKind.Spoiler -> TdApi.TextEntityTypeSpoiler()
        else -> null
    }
    type?.let { TdApi.TextEntity(span.start, span.end - span.start, it) }
}

internal fun StyledText.formatted() = TdApi.FormattedText(text, entities().inOrder())

internal fun List<TdApi.TextEntity>.inOrder(): Array<TdApi.TextEntity> =
    sortedWith(compareBy({ it.offset }, { -it.length })).toTypedArray()

private fun TdApi.TextEntityType.isWritable() =
    this is TdApi.TextEntityTypeBold || this is TdApi.TextEntityTypeItalic ||
        this is TdApi.TextEntityTypeUnderline || this is TdApi.TextEntityTypeSpoiler

// Il testo modificato: i formati che si scelgono scrivendo vengono dal campo, gli altri restano sulle parole che non cambiano.
internal fun StyledText.replacing(original: TdApi.FormattedText?): TdApi.FormattedText {
    val kept = original?.let { keptEntities(it, text) }.orEmpty().filterNot { it.type.isWritable() }
    return TdApi.FormattedText(text, (kept + entities()).inOrder())
}
