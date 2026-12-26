package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinnedMessagesTest {
    private fun message(id: Long) = PinnedMessage(id, "Anna", null, ContentKind.Text, "ciao", 0)
    private val list = listOf(message(9), message(3))

    @Test
    fun `la modifica in attesa si vede subito e al suo posto`() {
        assertEquals(listOf(9L, 5L, 3L), list.with(PinChange(message(5), pin = true)).map { it.id })
        assertEquals(listOf(9L), list.with(PinChange(message(3), pin = false)).map { it.id })
        assertEquals(list, list.with(null))
    }

    @Test
    fun `fissare di nuovo lo stesso messaggio non lo raddoppia`() {
        assertEquals(listOf(9L, 3L), list.with(PinChange(message(3), pin = true)).map { it.id })
    }

    @Test
    fun `nei canali serve poter modificare i messaggi, nei gruppi poterli fissare`() {
        val rights = TdApi.ChatAdministratorRights().apply { canPinMessages = true }
        val admin = TdApi.ChatMemberStatusAdministrator(true, rights)
        assertTrue(canPin(false, admin, null))
        assertFalse(canPin(true, admin, null))
        rights.canEditMessages = true
        assertTrue(canPin(true, admin, null))
        assertTrue(canPin(true, TdApi.ChatMemberStatusCreator(), null))
    }

    @Test
    fun `i membri fissano solo se il gruppo lo permette`() {
        val yes = TdApi.ChatPermissions().apply { canPinMessages = true }
        assertTrue(canPin(false, TdApi.ChatMemberStatusMember(0), yes))
        assertFalse(canPin(false, TdApi.ChatMemberStatusMember(0), TdApi.ChatPermissions()))
        assertFalse(canPin(true, TdApi.ChatMemberStatusMember(0), yes))
        assertFalse(canPin(false, TdApi.ChatMemberStatusLeft(), yes))
        assertFalse(canPin(false, TdApi.ChatMemberStatusRestricted(true, 0, TdApi.ChatPermissions()), yes))
    }
}
