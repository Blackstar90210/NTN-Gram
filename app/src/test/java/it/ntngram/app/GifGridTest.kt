package it.ntngram.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GifGridTest {
    @Test
    fun `il primo fotogramma si mostra sempre`() = assertTrue(showsFrame(0, 900_000, null, null))

    @Test
    fun `due fotogrammi troppo vicini diventano uno`() {
        assertFalse(showsFrame(16_000, 16_000, 0, 0))
        assertTrue(showsFrame(50_000, 50_000, 0, 0))
    }

    @Test
    fun `in ritardo si salta, ma non per sempre`() {
        assertFalse(showsFrame(100_000, 200_000, 0, 0))
        assertTrue(showsFrame(100_000, 260_000, 0, 0))
        assertTrue(showsFrame(100_000, 150_000, 0, 0))
    }

    @Test
    fun `del video si tiene il quadrato al centro, con bordi pari`() {
        assertArrayEquals(intArrayOf(104, 0, 374, 270), centerSquare(0, 0, 480, 270))
        assertArrayEquals(intArrayOf(0, 60, 200, 260), centerSquare(0, 0, 200, 320))
        assertArrayEquals(intArrayOf(2, 4, 102, 104), centerSquare(2, 4, 100, 100))
    }
}
