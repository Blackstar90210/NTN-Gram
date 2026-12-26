package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmojiTest {
    @Test
    fun `una emoji da sola si legge come testo, e cosi il dado`() {
        val emoji = TdApi.MessageAnimatedEmoji(TdApi.AnimatedEmoji(null, 512, 512, 0, null, true), "😎")
        assertEquals(ContentKind.Text to "😎", emoji.describe())
        assertNull(emoji.media())
        assertEquals(ContentKind.Text to "🎲", TdApi.MessageDice(null, null, "🎲", 4, 0).describe())
    }
}
