package it.ntngram.app

import it.ntngram.app.tdlib.BotCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BotRulesTest {
    private val commands = listOf(BotCommand("cerca", "Trova un treno"), BotCommand("ritardi", ""), BotCommand("Come", ""))

    @Test
    fun `il comando si riconosce solo se il testo e tutto un comando`() {
        assertEquals("", commandQueryOf("/"))
        assertEquals("ce", commandQueryOf("/ce"))
        assertNull(commandQueryOf(""))
        assertNull(commandQueryOf("ciao /cerca"))
        assertNull(commandQueryOf("/cerca Milano"))
        assertNull(commandQueryOf("/cerca\n"))
    }

    @Test
    fun `l'elenco si restringe scrivendo`() {
        assertEquals(commands, matchingCommands(commands, ""))
        assertEquals(listOf("cerca", "Come"), matchingCommands(commands, "c").map { it.command })
        assertEquals(emptyList<BotCommand>(), matchingCommands(commands, "zeta"))
        assertEquals(emptyList<BotCommand>(), matchingCommands(commands, null))
    }
}
