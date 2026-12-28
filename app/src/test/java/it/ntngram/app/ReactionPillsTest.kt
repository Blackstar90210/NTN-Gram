package it.ntngram.app

import it.ntngram.app.tdlib.ReactionItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReactionPillsTest {
    private fun item(emoji: String, count: Int = 1) = ReactionItem(emoji, count, false)

    @Test
    fun soloLeNuoveSpuntano() {
        val pills = ReactionPills(listOf(item("a")))
        assertFalse(pills.update(listOf(item("a"))).single().fresh)
        val now = pills.update(listOf(item("a", 2), item("b")))
        assertEquals(listOf(false, true), now.map { it.fresh })
        assertEquals(2, now[0].reaction.count)
    }

    @Test
    fun quellaToltaRestaAlSuoPostoFinchéNonSiRitira() {
        val pills = ReactionPills(listOf(item("a"), item("b"), item("c")))
        val now = pills.update(listOf(item("a"), item("c")))
        assertEquals(listOf("a", "b", "c"), now.map { it.reaction.emoji })
        assertEquals(listOf(false, true, false), now.map { it.leaving })
        pills.remove("b")
        assertEquals(listOf("a", "c"), pills.update(listOf(item("a"), item("c"))).map { it.reaction.emoji })
    }

    @Test
    fun rimessaMentreSiRitira() {
        val pills = ReactionPills(listOf(item("a")))
        assertTrue(pills.update(emptyList()).single().leaving)
        assertFalse(pills.update(listOf(item("a"))).single().leaving)
        pills.remove("a")
        assertEquals(1, pills.update(listOf(item("a"))).size)
    }

    @Test
    fun duePersonalizzateNonSiConfondono() {
        val one = ReactionItem("◆", 1, false, false, 11)
        val two = ReactionItem("◆", 1, false, false, 22)
        assertEquals(2, ReactionPills(listOf(one)).update(listOf(one, two)).size)
    }
}
