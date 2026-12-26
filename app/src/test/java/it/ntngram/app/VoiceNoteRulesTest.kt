package it.ntngram.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceNoteRulesTest {
    @Test
    fun `i punti si accendono uno alla volta dal basso`() {
        // La colonna 2 di 4 suona tra il 50 e il 75 per cento.
        assertEquals(0, litDots(2, 4, 0.5f, 4))
        assertEquals(2, litDots(2, 4, 0.625f, 4))
        assertEquals(4, litDots(2, 4, 0.75f, 4))
        assertEquals(4, litDots(0, 4, 0.75f, 4))
        assertEquals(0, litDots(3, 4, 0.75f, 4))
    }

    @Test
    fun `la fotocamera usa la misura piu piccola che basta`() {
        val sizes = listOf(1920 to 1080, 1280 to 720, 640 to 480, 320 to 240)
        assertEquals(640 to 480, bestSize(sizes, 480))
        assertEquals(1280 to 720, bestSize(sizes, 700))
        // Nessuna basta: la più grande che c'è.
        assertEquals(320 to 240, bestSize(listOf(176 to 144, 320 to 240), 480))
        assertNull(bestSize(emptyList(), 480))
    }

    @Test
    fun `la forma d'onda ha sempre il numero di valori chiesto`() {
        assertEquals(100, resample(IntArray(7) { it }, 100).size)
        assertEquals(24, resample(IntArray(0), 24).size)
        assertEquals(listOf(9, 5), resample(intArrayOf(1, 9, 5, 2), 2).toList())
    }
}
