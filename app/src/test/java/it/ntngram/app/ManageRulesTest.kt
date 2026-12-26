package it.ntngram.app

import it.ntngram.app.tdlib.InviteLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManageRulesTest {
    private val choices = listOf("0" to 0, "10" to 10, "30" to 30)

    @Test
    fun `una durata scelta altrove entra al suo posto`() {
        assertEquals(listOf(0, 5, 10, 30), withCurrent(choices, 5) { "$it" }.map { it.second })
        assertEquals(choices, withCurrent(choices, 10) { "$it" })
    }

    @Test
    fun `un link senza scadenza non scade mai`() {
        val link = InviteLink("https://t.me/+a", "", 0, 0, 0, 0, approval = false, paid = false)
        assertFalse(link.expired(1000))
        assertTrue(link.copy(expires = 1000).expired(1000))
        assertFalse(link.copy(expires = 1001).expired(1000))
    }
}
