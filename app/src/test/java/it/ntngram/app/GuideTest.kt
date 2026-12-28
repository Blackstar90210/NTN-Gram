package it.ntngram.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideTest {
    @Test
    fun `sedici passi con la matrice, compresa la Glyph`() {
        val steps = guideSteps(glyphMatrix = true)
        assertEquals(16, steps.size)
        assertTrue(GuideStep.Glyph in steps)
        assertEquals(GuideStep.Feedback, steps.last())
    }

    @Test
    fun `quindici passi sugli altri telefoni, senza la Glyph`() {
        val steps = guideSteps(glyphMatrix = false)
        assertEquals(15, steps.size)
        assertFalse(GuideStep.Glyph in steps)
        assertEquals(GuideStep.Unread, steps.first())
    }
}
