package it.ntngram.app

import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.MessageActions
import it.ntngram.app.tdlib.MessageItem
import it.ntngram.app.tdlib.SendState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageSelectionTest {
    private fun message(id: Long, text: String = "m$id", kind: ContentKind = ContentKind.Text) = MessageItem(
        id = id, outgoing = false, senderKey = 1, senderName = null, kind = kind, text = text, date = 0,
        edited = false, sendState = SendState.Sent, reply = null, media = null,
    )

    private fun allowed(copy: Boolean = true, forward: Boolean = true, self: Boolean = true, all: Boolean = true) =
        MessageActions(
            canReply = true, canEdit = false, canDeleteForSelf = self, canDeleteForAll = all,
            canGetReadDate = false, canGetViewers = false, canForward = forward, canCopy = copy,
        )

    private fun chosen(vararg ids: Long) = ids.associateWith { message(it) }

    @Test
    fun `un tocco aggiunge e un altro toglie, l'album tutto insieme`() {
        val album = listOf(message(2), message(3))
        val one = chosen(1).toggled(album)!!
        assertEquals(setOf(1L, 2L, 3L), one.keys)
        assertEquals(setOf(1L), one.toggled(album)!!.keys)
    }

    @Test
    fun `non si va oltre cento`() {
        val full = (1L..SELECTION_MAX).associateWith { message(it) }
        assertNull(full.toggled(listOf(message(500))))
        assertEquals(SELECTION_MAX - 1, full.toggled(listOf(message(1)))!!.size)
    }

    @Test
    fun `gli eliminati escono, quelli fuori dal tratto caricato restano`() {
        val loaded = listOf(message(30), message(10, "cambiato"))
        val kept = chosen(5, 10, 20, 40).stillThere(loaded, reachedStart = false, reachedEnd = false)
        assertEquals(setOf(5L, 10L, 40L), kept.keys)
        assertEquals("cambiato", kept.getValue(10).text)
        assertEquals(setOf(10L), chosen(5, 10, 40).stillThere(loaded, reachedStart = true, reachedEnd = true).keys)
    }

    @Test
    fun `si copia in ordine di tempo, senza sticker e testi vuoti`() {
        val selected = listOf(message(3, "tre"), message(1, "uno"), message(2, ""), message(4, "🙂", ContentKind.Sticker))
        assertEquals("uno\n\ntre", copiedText(selected))
    }

    @Test
    fun `un'azione vale solo se la permettono tutti`() {
        val selected = chosen(1, 2).values
        val actions = selectionActions(selected, mapOf(1L to allowed(), 2L to allowed(copy = false, all = false)))!!
        assertFalse(actions.canCopy)
        assertTrue(actions.canForward)
        assertTrue(actions.canDeleteForSelf)
        assertFalse(actions.canDeleteForAll)
        val mixed = selectionActions(selected, mapOf(1L to allowed(self = false), 2L to allowed(all = false)))!!
        assertFalse(mixed.canDelete)
    }

    @Test
    fun `finché manca una risposta di Telegram non si sa`() {
        assertNull(selectionActions(chosen(1, 2).values, mapOf(1L to allowed())))
    }
}
