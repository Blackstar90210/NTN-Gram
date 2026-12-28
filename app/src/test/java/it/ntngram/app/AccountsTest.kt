package it.ntngram.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountsTest {
    @Test
    fun `senza niente di salvato c'è solo il primo account`() {
        assertEquals(listOf(0), decodeNumbers(null))
        assertEquals(listOf(0), decodeNumbers(""))
        assertEquals(listOf(0), decodeNumbers("x,99,-1"))
    }

    @Test
    fun `i numeri salvati tengono l'ordine e non si ripetono`() {
        assertEquals(listOf(2, 0), decodeNumbers("2,0,2"))
    }

    @Test
    fun `un account nuovo prende il primo numero libero`() {
        assertEquals(1, freeNumber(listOf(0)))
        assertEquals(0, freeNumber(listOf(1, 2)))
        assertNull(freeNumber((0..5).toList()))
    }

    @Test
    fun `il push va all'account indicato, o a tutti se non si riconosce`() {
        val slots = listOf(0 to 11L, 1 to 22L)
        assertEquals(listOf(1 to 22L), pushTargets(slots, 22L) { it.second })
        assertEquals(slots, pushTargets(slots, 0L) { it.second })
        assertEquals(slots, pushTargets(slots, 33L) { it.second })
    }

    @Test
    fun `con due nomi uguali si aggiunge l'username`() {
        assertEquals("Anna", accountLabel("Anna", "@anna", listOf("Marco")))
        assertEquals("Anna · @anna", accountLabel("Anna", "@anna", listOf("Anna")))
    }

    @Test
    fun `le notifiche di due account non si scambiano`() {
        assertNotEquals(requestCode(0, 5), requestCode(1, 5))
    }
}
