package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Test

class SecretKeyTest {
    @Test
    fun `ogni byte dà quattro quadratini, dai bit più bassi`() {
        // 0xE4 = 11 10 01 00
        val key = SecretKey(ByteArray(36) { 0xE4.toByte() })
        assertEquals(144, key.pixels.size)
        assertEquals(listOf(0, 1, 2, 3), key.pixels.take(4))
        assertEquals(listOf(0, 1, 2, 3), key.pixels.takeLast(4))
    }

    @Test
    fun `i numeri sono i primi 32 byte in quattro righe`() {
        val key = SecretKey(ByteArray(36) { it.toByte() })
        assertEquals(4, key.lines.size)
        assertEquals("00 01 02 03 04 05 06 07", key.lines.first())
        assertEquals("18 19 1A 1B 1C 1D 1E 1F", key.lines.last())
    }

    @Test
    fun `una chat di cui non si sa ancora niente è in attesa`() {
        assertEquals(SecretState.Waiting, null.toSecretState())
        assertEquals(SecretState.Ready, TdApi.SecretChatStateReady().toSecretState())
        assertEquals(SecretState.Closed, TdApi.SecretChatStateClosed().toSecretState())
    }
}
