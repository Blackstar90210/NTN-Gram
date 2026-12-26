package it.ntngram.app.tdlib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Dove finisce il grassetto quando si modifica un messaggio.
class EditedTextTest {
    private fun moved(old: String, bold: String, new: String): String? {
        val start = old.indexOf(bold)
        return moveRange(TextRange(start, start + bold.length), old, new)?.let { new.substring(it.start, it.end) }
    }

    @Test
    fun textAddedAroundTheRange() {
        assertEquals("forte", moved("un testo forte qui", "forte", "Ecco un testo forte qui"))
        assertEquals("forte", moved("un testo forte qui", "forte", "un testo forte qui e altro"))
        assertEquals("forte", moved("forte", "forte", "forte!"))
    }

    @Test
    fun rangeChangedOrRemoved() {
        assertEquals("fortissimo", moved("un forte qui", "forte", "un fortissimo qui"))
        assertNull(moved("un forte qui", "forte", "un qui"))
        assertNull(moved("forte", "forte", ""))
    }

    @Test
    fun emojiAreNotCut() {
        // Le due emoji hanno la prima metà uguale.
        assertEquals("forte", moved("😀 forte", "forte", "😁 forte"))
    }
}
