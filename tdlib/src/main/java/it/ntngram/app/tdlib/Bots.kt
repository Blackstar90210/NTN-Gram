package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi

// I bot: pulsanti sotto i messaggi, tastiera con le risposte pronte, comandi e avvio. Un bot riceve
// qualcosa solo quando chi usa l'app tocca un pulsante o invia un messaggio.

enum class BotButtonKind {
    // Il tocco arriva al bot, che può rispondere con un avviso.
    Answer,
    Link,
    Copy,
    // Apre la chat con una persona.
    Person,
    // Risposta pronta della tastiera: parte come un messaggio.
    Reply,
    // Pulsante che il bot ha spento.
    Disabled,
    // Mini app, pagamenti, giochi, accesso ai siti, numero, posizione, password: NTN-Gram non li sa ancora usare.
    Unsupported,
}

// value: l'indirizzo, il testo da copiare o i dati per il bot (un carattere per byte).
data class BotButton(val text: String, val kind: BotButtonKind, val value: String = "", val userId: Long = 0)

// La tastiera del bot. Senza righe, il bot chiede solo di rispondere al suo messaggio.
data class BotKeyboard(
    val messageId: Long,
    val rows: List<List<BotButton>>,
    val placeholder: String,
    // Dopo una risposta la tastiera sparisce.
    val oneTime: Boolean,
    // La risposta pronta va inviata come risposta al messaggio del bot.
    val replies: Boolean,
)

data class BotCommand(val command: String, val description: String)

// start: il codice da mandare toccando "Avvia" (vuoto se non c'è); null se il pulsante non serve.
data class BotChat(val description: String = "", val commands: List<BotCommand> = emptyList(), val start: String? = null)

class BotAnswer(val text: String, val alert: Boolean, val url: String)

internal fun TdApi.ReplyMarkup?.inlineButtons(): List<List<BotButton>> =
    (this as? TdApi.ReplyMarkupInlineKeyboard)?.rows.orEmpty().map { row -> row.map { it.toButton() } }.filter { it.isNotEmpty() }

private fun TdApi.InlineKeyboardButton.toButton(): BotButton = when (val type = type) {
    is TdApi.InlineKeyboardButtonTypeCallback -> BotButton(text, BotButtonKind.Answer, String(type.data, Charsets.ISO_8859_1))
    is TdApi.InlineKeyboardButtonTypeUrl -> BotButton(text, BotButtonKind.Link, type.url)
    is TdApi.InlineKeyboardButtonTypeCopyText -> BotButton(text, BotButtonKind.Copy, type.text)
    is TdApi.InlineKeyboardButtonTypeUser -> BotButton(text, BotButtonKind.Person, userId = type.userId)
    is TdApi.InlineKeyboardButtonTypeDisabled -> BotButton(text, BotButtonKind.Disabled)
    else -> BotButton(text, BotButtonKind.Unsupported)
}

internal fun BotButton.payload(): TdApi.CallbackQueryPayload = TdApi.CallbackQueryPayloadData(value.toByteArray(Charsets.ISO_8859_1))

internal fun TdApi.Message.botKeyboard(group: Boolean): BotKeyboard? = when (val markup = replyMarkup) {
    is TdApi.ReplyMarkupShowKeyboard -> {
        val rows = markup.rows.map { row ->
            row.map { BotButton(it.text, if (it.type is TdApi.KeyboardButtonTypeText) BotButtonKind.Reply else BotButtonKind.Unsupported) }
        }.filter { it.isNotEmpty() }
        // Nei gruppi il bot potrebbe leggere solo le risposte ai suoi messaggi.
        if (rows.isEmpty()) null else BotKeyboard(id, rows, markup.inputFieldPlaceholder, markup.oneTime, markup.forceReply || group)
    }
    is TdApi.ReplyMarkupForceReply -> BotKeyboard(id, emptyList(), markup.inputFieldPlaceholder, oneTime = true, replies = true)
    else -> null
}
