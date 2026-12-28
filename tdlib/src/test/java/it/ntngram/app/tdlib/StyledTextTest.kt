package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StyledTextTest {
    private fun bold(start: Int, end: Int) = TextStyleSpan(start, end, StyleKind.Bold)
    private fun italic(start: Int, end: Int) = TextStyleSpan(start, end, StyleKind.Italic)

    @Test
    fun siMetteESiToglie() {
        val on = toggleStyle(emptyList(), StyleKind.Bold, 2, 6)
        assertEquals(listOf(bold(2, 6)), on)
        assertEquals(emptyList<TextStyleSpan>(), toggleStyle(on, StyleKind.Bold, 2, 6))
        assertEquals(listOf(bold(2, 3), bold(5, 6)), toggleStyle(on, StyleKind.Bold, 3, 5))
    }

    @Test
    fun siAllargaSeNonCopreTutto() {
        assertEquals(listOf(bold(0, 9)), toggleStyle(listOf(bold(0, 3), bold(6, 8)), StyleKind.Bold, 2, 9))
        assertFalse(hasStyle(listOf(bold(0, 3), bold(4, 8)), StyleKind.Bold, 0, 8))
        assertTrue(hasStyle(listOf(bold(0, 4), bold(4, 8)), StyleKind.Bold, 1, 8))
    }

    @Test
    fun iFormatiNonSiDisturbano() {
        assertEquals(setOf(bold(0, 4), italic(2, 6)), toggleStyle(listOf(bold(0, 4)), StyleKind.Italic, 2, 6).toSet())
    }

    @Test
    fun stessoOrdineSempre() {
        assertEquals(joinStyles(listOf(bold(0, 4), italic(2, 6), bold(8, 9))), joinStyles(listOf(bold(8, 9), italic(2, 6), bold(0, 4))))
    }

    @Test
    fun senzaSpaziIntorno() {
        assertEquals(StyledText("ciao a te", listOf(bold(0, 4), italic(7, 9))), StyledText("  ciao a te ", listOf(bold(0, 6), italic(9, 12))).trimmed())
        assertEquals(StyledText("", emptyList()), StyledText("  ", listOf(bold(0, 2))).trimmed())
    }

    @Test
    fun modificandoRestanoILink() {
        val original = TdApi.FormattedText(
            "vai qui ora",
            arrayOf(TdApi.TextEntity(0, 3, TdApi.TextEntityTypeBold()), TdApi.TextEntity(4, 3, TdApi.TextEntityTypeTextUrl("https://example.org"))),
        )
        val result = StyledText("vai qui ora!", listOf(italic(8, 11))).replacing(original)
        assertEquals(listOf(4 to 3, 8 to 3), result.entities.map { it.offset to it.length })
        assertTrue(result.entities[0].type is TdApi.TextEntityTypeTextUrl)
        assertTrue(result.entities[1].type is TdApi.TextEntityTypeItalic)
    }
}
