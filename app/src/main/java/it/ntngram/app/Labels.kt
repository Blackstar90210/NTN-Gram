package it.ntngram.app

import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.Presence
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// Nome del tipo di contenuto, per i messaggi che non sono solo testo.
fun ContentKind.label(): String? = when (this) {
    ContentKind.Text -> null
    // Il testo di un avviso è già completo.
    ContentKind.Service -> null
    ContentKind.Photo -> tr(R.string.foto)
    ContentKind.Video -> tr(R.string.dl_video)
    ContentKind.File -> tr(R.string.file)
    ContentKind.Voice -> tr(R.string.messaggio_vocale)
    ContentKind.VideoNote -> tr(R.string.videomessaggio)
    ContentKind.Sticker -> "Sticker"
    ContentKind.Gif -> "GIF"
    ContentKind.Audio -> "Audio"
    ContentKind.Poll -> tr(R.string.sondaggio)
    ContentKind.Location -> tr(R.string.posizione)
    ContentKind.Contact -> tr(R.string.contatto)
    ContentKind.Expired -> tr(R.string.contenuto_non_piu_visibile)
    ContentKind.Other -> tr(R.string.messaggio)
}

// "Foto · didascalia", oppure solo il testo.
fun describe(kind: ContentKind, text: String): String {
    val label = kind.label() ?: return text
    return if (text.isBlank()) label else "$label · $text"
}

// Se il testo arrivato con un vocale va nascosto. Telegram non dice se è una trascrizione o una frase scritta a mano.
// Nei propri vocali resta; risposte e messaggi fissati non dicono di chi sono, quindi lì si nasconde sempre.
fun hidesVoiceText(kind: ContentKind, text: String, voiceText: Boolean, outgoing: Boolean = false): Boolean =
    kind == ContentKind.Voice && !voiceText && !outgoing && text.isNotBlank()

// Come describe(), senza il testo dei vocali se è nascosto.
fun describe(kind: ContentKind, text: String, voiceText: Boolean, outgoing: Boolean = false): String =
    describe(kind, if (hidesVoiceText(kind, text, voiceText, outgoing)) "" else text)

// Di quanti caratteri describe() sposta il testo in avanti (l'etichetta "Foto · "); serve a spostare la formattazione.
fun describeShift(kind: ContentKind, text: String): Int {
    val label = kind.label() ?: return 0
    return if (text.isBlank()) 0 else label.length + 3
}

// La lingua dei testi mostrati: su un telefono in una lingua che l'app non ha è l'inglese, non quella del telefono.
val textLocale: Locale get() = Locale.forLanguageTag(tr(R.string.codice_lingua))

private val hourFormat by lazy { DateTimeFormatter.ofPattern("HH:mm", textLocale) }
private val weekdayFormat by lazy { DateTimeFormatter.ofPattern("EEE", textLocale) }
private val shortDateFormat by lazy { DateTimeFormatter.ofPattern("d/M", textLocale) }
private val fullDateFormat by lazy { DateTimeFormatter.ofPattern("d/M/yy", textLocale) }
private val dayTitleFormat by lazy { DateTimeFormatter.ofPattern("d MMMM", textLocale) }
private val dayTitleYearFormat by lazy { DateTimeFormatter.ofPattern("d MMMM yyyy", textLocale) }

fun zoned(unixSeconds: Int): ZonedDateTime =
    Instant.ofEpochSecond(unixSeconds.toLong()).atZone(ZoneId.systemDefault())

private fun today(): LocalDate = LocalDate.now(ZoneId.systemDefault())

fun formatHour(unixSeconds: Int): String = zoned(unixSeconds).format(hourFormat)

// "12/1, 14:20", con l'anno se non è questo.
fun formatDateTime(unixSeconds: Int): String {
    val time = zoned(unixSeconds)
    return time.format(if (time.year == today().year) shortDateFormat else fullDateFormat) + ", " + time.format(hourFormat)
}

// Lista chat: ora per oggi, "ieri", giorno della settimana, poi la data.
fun formatListTime(unixSeconds: Int): String {
    val time = zoned(unixSeconds)
    val day = time.toLocalDate()
    val today = today()
    return when {
        day == today -> time.format(hourFormat)
        day == today.minusDays(1) -> tr(R.string.ieri)
        day.isAfter(today.minusDays(7)) -> time.format(weekdayFormat).removeSuffix(".")
        day.year == today.year -> time.format(shortDateFormat)
        else -> time.format(fullDateFormat)
    }
}

// "Oggi", "Ieri", poi la data per esteso.
fun formatDay(unixSeconds: Int): String {
    val day = zoned(unixSeconds).toLocalDate()
    val today = today()
    return when {
        day == today -> tr(R.string.oggi)
        day == today.minusDays(1) -> tr(R.string.ieri_2)
        day.year == today.year -> day.format(dayTitleFormat)
        else -> day.format(dayTitleYearFormat)
    }
}

// Separatore dei giorni nella conversazione, in maiuscolo come le etichette Nothing.
fun formatDayTitle(unixSeconds: Int): String = formatDay(unixSeconds).uppercase(textLocale)

// "ultimo accesso alle 18:02", "ultimo accesso ieri alle 9:15"...
fun formatLastSeen(unixSeconds: Int): String {
    val time = zoned(unixSeconds)
    val day = time.toLocalDate()
    val today = today()
    return when {
        day == today -> tr(R.string.ultimo_accesso_alle, time.format(hourFormat))
        day == today.minusDays(1) -> tr(R.string.ultimo_accesso_ieri_alle, time.format(hourFormat))
        else -> tr(R.string.ultimo_accesso_il, time.format(shortDateFormat))
    }
}

// Stato di una persona: "online", "ultimo accesso alle 18:02"...
fun Presence.label(): String = when (this) {
    Presence.Online -> tr(R.string.online)
    is Presence.LastSeen -> formatLastSeen(date)
    Presence.Recently -> tr(R.string.ultimo_accesso_di_recente)
    Presence.LastWeek -> tr(R.string.ultimo_accesso_questa_settimana)
    Presence.LastMonth -> tr(R.string.ultimo_accesso_questo_mese)
    Presence.Bot -> tr(R.string.bot_etichetta)
    Presence.Unknown -> ""
}
