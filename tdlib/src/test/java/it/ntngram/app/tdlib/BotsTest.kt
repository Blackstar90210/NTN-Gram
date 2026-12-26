package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotsTest {
    private fun button(text: String, type: TdApi.InlineKeyboardButtonType) = TdApi.InlineKeyboardButton(text, 0, null, type)

    @Test
    fun `i dati di un pulsante tornano al bot identici`() {
        val data = ByteArray(256) { it.toByte() }
        val markup = TdApi.ReplyMarkupInlineKeyboard(arrayOf(arrayOf(button("a", TdApi.InlineKeyboardButtonTypeCallback(data)))), false)
        val payload = markup.inlineButtons().single().single().payload() as TdApi.CallbackQueryPayloadData
        assertArrayEquals(data, payload.data)
    }

    @Test
    fun `pagamenti, mini app, giochi e password non si usano`() {
        val types = listOf(
            TdApi.InlineKeyboardButtonTypeBuy(), TdApi.InlineKeyboardButtonTypeWebApp(), TdApi.InlineKeyboardButtonTypeCallbackGame(),
            TdApi.InlineKeyboardButtonTypeCallbackWithPassword(), TdApi.InlineKeyboardButtonTypeLoginUrl(), TdApi.InlineKeyboardButtonTypeSwitchInline(),
        )
        val rows = TdApi.ReplyMarkupInlineKeyboard(arrayOf(types.map { button("x", it) }.toTypedArray(), emptyArray()), false).inlineButtons()
        assertEquals(1, rows.size)
        assertTrue(rows.single().all { it.kind == BotButtonKind.Unsupported })
    }

    @Test
    fun `la tastiera distingue risposte pronte e richieste di dati`() {
        val message = TdApi.Message().apply {
            id = 7
            replyMarkup = TdApi.ReplyMarkupShowKeyboard(
                arrayOf(arrayOf(TdApi.KeyboardButton("Si", 0, null, TdApi.KeyboardButtonTypeText()), TdApi.KeyboardButton("Numero", 0, null, TdApi.KeyboardButtonTypeRequestPhoneNumber()))),
                false, true, true, false, false, "Scegli",
            )
        }
        val keyboard = message.botKeyboard(group = false)!!
        assertEquals(listOf(BotButtonKind.Reply, BotButtonKind.Unsupported), keyboard.rows.single().map { it.kind })
        assertTrue(keyboard.oneTime)
        assertTrue(message.botKeyboard(group = true)!!.replies)
        assertNull(TdApi.Message().botKeyboard(group = false))
    }
}
