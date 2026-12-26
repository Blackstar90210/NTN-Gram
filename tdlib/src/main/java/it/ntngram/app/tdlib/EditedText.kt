package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi

// Un tratto del testo con la sua formattazione: da start (compreso) a end (escluso).
internal data class TextRange(val start: Int, val end: Int)

// Dove finisce un tratto di old dopo che il testo è diventato new. Si confrontano inizio e fine dei due testi:
// quello che sta prima della parte cambiata resta fermo, quello che sta dopo si sposta. null se il tratto non c'è più.
internal fun moveRange(range: TextRange, old: String, new: String): TextRange? {
    val shortest = minOf(old.length, new.length)
    var head = 0
    while (head < shortest && old[head] == new[head]) head++
    // Le emoji occupano due posti: non si tagliano a metà.
    if (head > 0 && old[head - 1].isHighSurrogate()) head--
    var tail = 0
    while (tail < shortest - head && old[old.length - 1 - tail] == new[new.length - 1 - tail]) tail++
    if (tail > 0 && old[old.length - tail].isLowSurrogate()) tail--
    val oldTail = old.length - tail
    val shift = new.length - old.length
    // Il testo aggiunto subito prima di una parola in grassetto non diventa grassetto, e nemmeno quello subito dopo.
    val start = when {
        range.start >= oldTail -> range.start + shift
        range.start <= head -> range.start
        else -> oldTail + shift
    }
    val end = when {
        range.end <= head -> range.end
        range.end >= oldTail -> range.end + shift
        else -> head
    }
    return if (end > start) TextRange(start, end) else null
}

// La formattazione messa da chi ha scritto, da rimandare a Telegram insieme al testo modificato.
// Link, menzioni con @ e hashtag li riconosce Telegram da solo.
internal fun keptEntities(original: TdApi.FormattedText, text: String): Array<TdApi.TextEntity> =
    original.entities.filter { it.type.isManual() }.mapNotNull { entity ->
        moveRange(TextRange(entity.offset, entity.offset + entity.length), original.text, text)
            ?.let { TdApi.TextEntity(it.start, it.end - it.start, entity.type) }
    }.toTypedArray()

private fun TdApi.TextEntityType.isManual(): Boolean = when (this) {
    is TdApi.TextEntityTypeBold, is TdApi.TextEntityTypeItalic, is TdApi.TextEntityTypeUnderline,
    is TdApi.TextEntityTypeStrikethrough, is TdApi.TextEntityTypeSpoiler, is TdApi.TextEntityTypeCode,
    is TdApi.TextEntityTypePre, is TdApi.TextEntityTypePreCode, is TdApi.TextEntityTypeBlockQuote,
    is TdApi.TextEntityTypeExpandableBlockQuote, is TdApi.TextEntityTypeTextUrl,
    is TdApi.TextEntityTypeMentionName, is TdApi.TextEntityTypeCustomEmoji -> true
    else -> false
}
