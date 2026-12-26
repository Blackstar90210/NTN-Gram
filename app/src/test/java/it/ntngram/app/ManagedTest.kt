package it.ntngram.app

import it.ntngram.app.tdlib.AdminRight
import it.ntngram.app.tdlib.ManagedInfo
import it.ntngram.app.tdlib.ManagedKind
import it.ntngram.app.tdlib.Member
import it.ntngram.app.tdlib.MemberRole
import it.ntngram.app.tdlib.Presence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagedTest {
    private val group = ManagedInfo(1, ManagedKind.Group, "Prova", null, "", 4, false, null, "", null, emptyList(), me = 1)

    private fun person(id: Long, role: MemberRole) = Member(id, "Anna", Presence.Unknown, role)

    @Test
    fun `niente si puo fare con se stessi e con il proprietario`() {
        val all = group.copy(rights = AdminRight.entries.toSet())
        assertTrue(person(1, MemberRole.Admin).actions(all).isEmpty())
        assertTrue(person(2, MemberRole.Owner).actions(all).isEmpty())
    }

    @Test
    fun `un amministratore lo toglie solo il proprietario`() {
        val ban = group.copy(rights = setOf(AdminRight.Ban))
        assertEquals(setOf(PersonAction.Remove), person(2, MemberRole.Member).actions(ban))
        assertTrue(person(2, MemberRole.Admin).actions(ban).isEmpty())
        assertEquals(setOf(PersonAction.Rights, PersonAction.Remove), person(2, MemberRole.Admin).actions(group.copy(owner = true)))
    }

    @Test
    fun `nei gruppi pubblici due permessi non si vedono`() {
        assertEquals(6, group.shownPermissions().size)
        assertEquals(4, group.copy(username = "prova").shownPermissions().size)
    }

    @Test
    fun `dall'indirizzo resta solo il nome`() {
        assertEquals("diario_di_bordo", cleanAddress("https://t.me/diario_di_bordo"))
        assertEquals("diario", cleanAddress(" @dia rio! "))
        assertEquals("citt", cleanAddress("città"))
        assertEquals(32, cleanAddress("a".repeat(50)).length)
    }

    @Test
    fun `almeno cinque caratteri e la prima e una lettera`() {
        assertTrue(isAddress("abcde"))
        assertTrue(isAddress("Taccuino_2026"))
        assertFalse(isAddress("abcd"))
        assertFalse(isAddress("1abcde"))
        assertFalse(isAddress("_abcde"))
        assertFalse(isAddress(""))
    }

    @Test
    fun `i nomi si uniscono con la congiunzione`() {
        assertEquals("", joinNames(emptyList(), " e "))
        assertEquals("Anna", joinNames(listOf("Anna"), " e "))
        assertEquals("Anna e Dario", joinNames(listOf("Anna", "Dario"), " e "))
        assertEquals("Anna, Bruno e Carla", joinNames(listOf("Anna", "Bruno", "Carla"), " e "))
    }

    @Test
    fun `oltre il limite si puo solo accorciare`() {
        assertEquals("abc", shorter("abcd", "abc", 3))
        assertEquals("abcde", shorter("abcde", "abcdef", 3))
        assertEquals("ab", shorter("ab", "a", 3))
    }

    @Test
    fun `il nome nella bolla si rimpicciolisce solo se non ci sta`() {
        assertEquals(1f, fitScale(80f, 100f))
        assertEquals(0.8f, fitScale(100f, 80f), 0.001f)
        assertEquals(0.6f, fitScale(100f, 10f), 0.001f)
    }
}
