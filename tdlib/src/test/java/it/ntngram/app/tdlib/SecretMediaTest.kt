package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretMediaTest {
    private fun photo(secret: Boolean): TdApi.MessagePhoto {
        val file = TdApi.File().apply { id = 7 }
        val size = TdApi.PhotoSize("w", file, 1280, 960, intArrayOf())
        return TdApi.MessagePhoto(TdApi.Photo(false, null, arrayOf(size)), null, TdApi.FormattedText("", emptyArray()), false, false, secret)
    }

    @Test
    fun `una foto che si autodistrugge non e mai un media normale`() {
        val content = photo(secret = true)
        assertNull(content.media())
        assertEquals(0, content.secretMedia(TdApi.MessageSelfDestructTypeImmediately(), 0)!!.seconds)
        assertEquals(10, content.secretMedia(TdApi.MessageSelfDestructTypeTimer(10), 0)!!.seconds)
    }

    @Test
    fun `una foto normale resta com'era`() {
        val content = photo(secret = false)
        assertNotNull(content.media())
        assertNull(content.secretMedia(null, 0))
    }

    @Test
    fun `la scelta del timer diventa il tipo giusto per Telegram`() {
        assertNull(selfDestructOf(SEND_NORMAL))
        assertEquals(TdApi.MessageSelfDestructTypeImmediately.CONSTRUCTOR, selfDestructOf(SEND_ONCE)!!.constructor)
        assertEquals(10, (selfDestructOf(10) as TdApi.MessageSelfDestructTypeTimer).selfDestructTime)
    }

    @Test
    fun `solo il vocale che si cancella dopo l'ascolto e da ascoltare una volta`() {
        val voice = TdApi.Message().apply { content = TdApi.MessageVoiceNote() }
        assertFalse(voice.listenOnce())
        voice.selfDestructType = TdApi.MessageSelfDestructTypeImmediately()
        assertTrue(voice.listenOnce())
        voice.content = photo(secret = true)
        assertFalse(voice.listenOnce())
    }

    @Test
    fun `quello che e gia sparito si riconosce`() {
        assertEquals(ContentKind.Expired to "", TdApi.MessageExpiredPhoto().describe())
        assertEquals(ContentKind.Expired to "", TdApi.MessageExpiredVideo().describe())
    }
}
