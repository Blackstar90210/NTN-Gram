package it.ntngram.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReturnPlacesTest {
    private val group = ReturnPlace(profile = -100L, chat = -100L, topic = 7, focus = 55L, openedChat = false)
    private val person = ReturnPlace(profile = 42L, chat = null, topic = null, focus = 0L, openedChat = true)

    @Test
    fun `il percorso si salva e si ritrova uguale`() {
        val places = listOf(group, person)
        assertEquals(places, decodePlaces(encodePlaces(places)))
        assertEquals(emptyList<ReturnPlace>(), decodePlaces(encodePlaces(emptyList())))
    }

    @Test
    fun `indietro da una chat torna alla scheda, da una scheda alla scheda sotto`() {
        assertEquals(person, listOf(group, person).behindChat())
        assertNull(listOf(group, person).behindProfile())
        assertEquals(group, listOf(group).behindProfile())
        assertNull(listOf(group).behindChat())
        assertNull(emptyList<ReturnPlace>().behindChat())
    }

    @Test
    fun `si ricordano la scheda aperta e quelle a cui si torna`() {
        assertEquals(emptySet<String>(), emptyList<ReturnPlace>().profileKeys(null))
        assertEquals(setOf(profileKey(-100L, 0)), emptyList<ReturnPlace>().profileKeys(-100L))
        // Aperto il messaggio, la scheda di partenza resta; tornando ha lo stesso nome.
        assertEquals(setOf(profileKey(42L, 0)), listOf(person).profileKeys(null))
        assertEquals(setOf(profileKey(-100L, 0), profileKey(42L, 1)), listOf(group, person).profileKeys(null))
    }
}
