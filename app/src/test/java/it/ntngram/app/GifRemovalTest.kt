package it.ntngram.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GifRemovalTest {
    private val sent = mutableListOf<List<String>>()
    private var fail: () -> Unit = {}
    private val removal = GifRemoval<String> { gifs, onFailed ->
        sent += gifs
        fail = onFailed
    }

    private fun choose(vararg keys: String) = keys.forEach { removal.toggle(it, "gif $it") }

    @Test
    fun `toccando di nuovo una GIF la scelta si toglie e con l'ultima finisce la selezione`() {
        choose("a", "b", "a")
        assertEquals(setOf("b"), removal.selected.keys)
        choose("b")
        assertFalse(removal.selecting)
    }

    @Test
    fun `le GIF tolte spariscono subito ma a Telegram si dice solo dopo`() {
        choose("a", "b")
        removal.remove()
        assertFalse(removal.selecting)
        assertTrue(removal.hidden("a") && removal.hidden("b"))
        assertFalse(removal.hidden("c"))
        assertTrue(sent.isEmpty())
        removal.commit()
        assertEquals(listOf(listOf("gif a", "gif b")), sent)
        assertTrue(removal.hidden("a"))
        assertTrue(removal.waiting.isEmpty())
    }

    @Test
    fun `Annulla le rimette e non parte niente`() {
        choose("a")
        removal.remove()
        removal.undo()
        removal.commit()
        assertFalse(removal.hidden("a"))
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `togliendone altre partono quelle di prima e Annulla vale per le ultime`() {
        choose("a")
        removal.remove()
        choose("b")
        removal.remove()
        assertEquals(listOf(listOf("gif a")), sent)
        removal.undo()
        removal.commit()
        assertTrue(removal.hidden("a"))
        assertFalse(removal.hidden("b"))
        assertEquals(1, sent.size)
    }

    @Test
    fun `chiudere due volte non le toglie due volte`() {
        choose("a")
        removal.remove()
        removal.commit()
        removal.commit()
        assertEquals(1, sent.size)
    }

    @Test
    fun `se Telegram non riesce tornano nell'elenco, senza toccare le altre`() {
        choose("a")
        removal.remove()
        removal.commit()
        val failFirst = fail
        choose("b")
        removal.remove()
        removal.commit()
        failFirst()
        assertFalse(removal.hidden("a"))
        assertTrue(removal.hidden("b"))
    }

    @Test
    fun `senza GIF scelte non succede niente, nemmeno a quelle in attesa`() {
        choose("a")
        removal.remove()
        removal.remove()
        assertEquals(setOf("a"), removal.waiting.keys)
        assertTrue(sent.isEmpty())
    }
}
