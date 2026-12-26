package it.ntngram.app

import it.ntngram.app.tdlib.ChatAction
import it.ntngram.app.tdlib.ChatKind
import it.ntngram.app.tdlib.ChatSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeUndoTest {
    private fun chat(id: Long, unread: Int = 0, pinned: Boolean = false, archived: Boolean = false) =
        ChatSummary(id, "Chat $id", ChatKind.Private, null, unread, 0, muted = false, pinned = pinned, archived = archived)

    @Test
    fun `basta il 15 per cento, meno torna indietro`() {
        assertEquals(Swipe.ToggleRead, swipeFor(0.16f))
        assertEquals(Swipe.Archive, swipeFor(-0.16f))
        assertNull(swipeFor(0.14f))
        assertNull(swipeFor(-0.14f))
        assertNull(swipeFor(0f))
    }

    @Test
    fun `un colpetto veloce basta, all'indietro ci ripensa, elimina solo oltre il 60 per cento`() {
        assertEquals(Swipe.ToggleRead, swipeFor(0.05f, 900f))
        assertEquals(Swipe.Archive, swipeFor(-0.05f, -900f))
        assertEquals(Swipe.Archive, swipeFor(-0.3f, -5000f))
        assertNull(swipeFor(-0.3f, 900f))
        assertNull(swipeFor(0.02f, 900f))
        assertEquals(Swipe.Delete, swipeFor(-0.61f))
    }

    @Test
    fun `lo swipe parte solo dopo l'attesa e annullando non parte`() {
        val sent = mutableListOf<Pair<Long, ChatAction>>()
        val actions = ChatListActions({ id, action, _ -> sent += id to action })
        actions.performLater(chat(1), ChatAction.Archive)
        assertTrue(sent.isEmpty())
        actions.undo()
        actions.commit()
        assertTrue(sent.isEmpty())
        assertNull(actions.settling)
        // Un altro swipe, o un'azione dal menu, fa partire prima quello in attesa.
        actions.performLater(chat(1), ChatAction.MarkRead)
        actions.performLater(chat(2), ChatAction.Archive)
        actions.perform(1, ChatAction.MarkUnread)
        assertNull(actions.waiting)
        actions.commit()
        assertEquals(listOf(1L to ChatAction.MarkRead, 2L to ChatAction.Archive, 1L to ChatAction.MarkUnread), sent)
    }

    @Test
    fun `un messaggio arrivato durante l'attesa resta da leggere`() {
        var last = 100L
        var readUpTo: Long? = null
        val actions = ChatListActions({ _, _, upTo -> readUpTo = upTo }, lastMessageId = { last })
        actions.performLater(chat(1, unread = 3), ChatAction.MarkRead)
        last = 101L
        assertEquals(1, actions.waiting.applyTo(listOf(chat(1, unread = 4)), emptyList()).first[0].unreadCount)
        actions.commit()
        assertEquals(100L, readUpTo)
    }

    @Test
    fun `le liste mostrano subito il risultato`() {
        val main = listOf(chat(1, unread = 3, pinned = true), chat(2))
        val archive = listOf(chat(9, archived = true))
        assertEquals(main to archive, null.applyTo(main, archive))
        assertEquals(0, WaitingAction(1, ChatAction.MarkRead, unread = 3).applyTo(main, archive).first[0].unreadCount)
        assertTrue(WaitingAction(2, ChatAction.MarkUnread).applyTo(main, archive).first[1].markedUnread)
        val archived = WaitingAction(1, ChatAction.Archive).applyTo(main, archive)
        assertEquals(listOf(2L), archived.first.map { it.id })
        assertEquals(listOf(1L, 9L), archived.second.map { it.id })
        assertTrue(archived.second[0].archived)
        val restored = WaitingAction(9, ChatAction.Unarchive).applyTo(main, archive)
        assertEquals(listOf(9L, 1L, 2L), restored.first.map { it.id })
        assertTrue(restored.second.isEmpty())
    }
}
