package it.ntngram.app

import it.ntngram.app.tdlib.StyleKind
import it.ntngram.app.tdlib.TextStyleSpan
import org.junit.Assert.assertEquals
import org.junit.Test

class DraftStylesTest {
    private val styles = listOf(TextStyleSpan(0, 4, StyleKind.Bold), TextStyleSpan(6, 9, StyleKind.Spoiler))

    @Test
    fun siRileggeComEra() = assertEquals(styles, readStyles(writeStyles(styles), 9))

    @Test
    fun ignoraQuelloCheNonTorna() {
        assertEquals(emptyList<TextStyleSpan>(), readStyles("", 5))
        assertEquals(styles.take(1), readStyles("Bold:0:4 Spoiler:6:9 Altro:0:1 Bold:3 Bold:x:2 Bold:4:4", 8))
    }
}
