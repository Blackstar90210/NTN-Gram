package it.ntngram.app

import java.net.URLEncoder

// La segnalazione a chi sviluppa l'app: come si compone e come diventa un indirizzo di GitHub o un'email.
// Qui non c'è niente di Android: l'app prepara il testo, a inviarlo è l'utente.

internal const val FEEDBACK_MAX = 1500
private const val TITLE_MAX = 70
private const val NEW_ISSUE = "https://github.com/Blackstar90210/NTN-Gram/issues/new"

// Chi non ha fatto l'accesso passa dalla pagina di login, e GitHub ricodifica l'indirizzo: oltre circa 6700
// caratteri contati così risponde con un errore (misurato). Restiamo sotto.
private const val GITHUB_MAX = 6200

// Accorcia senza spezzare a metà un'emoji.
internal fun cutText(text: String, max: Int): String {
    if (text.length <= max) return text
    val cut = text.take(max)
    return if (cut.last().isHighSurrogate()) cut.dropLast(1) else cut
}

// Il titolo è la prima riga di quello che si è scritto.
internal fun feedbackTitle(text: String): String {
    val line = text.trim().lineSequence().first().trim()
    return if (line.length <= TITLE_MAX) line else cutText(line, TITLE_MAX).trimEnd() + "…"
}

internal fun feedbackBody(text: String, details: List<String>): String =
    text.trim() + "\n\n---\n" + details.joinToString("\n")

// Null se il testo è troppo lungo per stare in un indirizzo.
internal fun githubFeedbackUrl(text: String, details: List<String>): String? {
    val url = "$NEW_ISSUE?title=${encode(feedbackTitle(text))}&body=${encode(feedbackBody(text, details))}"
    return url.takeIf { encode(it).length <= GITHUB_MAX }
}

internal fun mailFeedbackUri(address: String, text: String, details: List<String>): String =
    "mailto:$address?subject=${encode("NTN-Gram: " + feedbackTitle(text))}&body=${encode(feedbackBody(text, details))}"

private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

// "Nothing A024"; il marchio non si ripete se è già nel modello.
internal fun phoneName(manufacturer: String, model: String): String =
    if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model"

// "Qualcomm SM8735"; null se il telefono non lo dice.
internal fun chipName(manufacturer: String, model: String): String? {
    if (model.isBlank() || model == UNKNOWN) return null
    val maker = if (manufacturer == "QTI") "Qualcomm" else manufacturer
    return if (maker.isBlank() || maker == UNKNOWN) model else "$maker $model"
}

private const val UNKNOWN = "unknown"
