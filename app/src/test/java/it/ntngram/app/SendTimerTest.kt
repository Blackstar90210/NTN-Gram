package it.ntngram.app

import it.ntngram.app.tdlib.SEND_NORMAL
import it.ntngram.app.tdlib.SEND_ONCE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SendTimerTest {
    @Test
    fun `il timer vale per foto e video, non per GIF e altri file`() {
        assertTrue(canExpire("image/jpeg"))
        assertTrue(canExpire("video/mp4"))
        assertFalse(canExpire("image/gif"))
        assertFalse(canExpire("application/pdf"))
        assertFalse(canExpire(""))
    }

    @Test
    fun `le scelte partono da normale e stanno nei limiti di Telegram`() {
        assertEquals(listOf(SEND_NORMAL, SEND_ONCE, 3, 10, 30), SEND_TIMERS)
        assertTrue(SEND_TIMERS.drop(2).all { it in 1..60 })
        assertEquals("1", timerNumber(SEND_ONCE))
        assertEquals("10", timerNumber(10))
    }
}
