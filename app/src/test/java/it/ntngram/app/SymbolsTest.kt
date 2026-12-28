package it.ntngram.app

import it.ntngram.app.designsystem.symbolsInColor
import org.junit.Assert.assertEquals
import org.junit.Test

class SymbolsTest {
    private val symbols = setOf(0x263A, 0x2639, 0x2603, 0x2714, 0x261D, 0x1F54A)
    private fun fix(text: String) = symbolsInColor(text) { it in symbols }

    @Test
    fun aggiungeIlSegno() {
        assertEquals("Ciao \u263A\uFE0F!", fix("Ciao \u263A!"))
        assertEquals("\u2639\uFE0F\u2603\uFE0F", fix("\u2639\u2603"))
        assertEquals("\uD83D\uDD4A\uFE0F ok \u2714\uFE0F", fix("\uD83D\uDD4A ok \u2714"))
    }

    @Test
    fun nonTocca() {
        listOf("", "Ciao", "\u263A\uFE0F", "\u2639\uFE0E", "\uD83D\uDE42", "\u261D\uD83C\uDFFD").forEach { assertEquals(it, fix(it)) }
    }
}
