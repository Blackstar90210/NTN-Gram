package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServiceNoticesTest {
    private val names = mapOf(1L to "Io", 2L to "Anna", 3L to "Bruno")

    private fun notice(content: TdApi.MessageContent, from: Long = 2) =
        TdApi.Message().apply {
            senderId = TdApi.MessageSenderUser(from)
            this.content = content
        }.notice(channel = false, group = true, myUserId = 1) { names[(it as TdApi.MessageSenderUser).userId] }

    @Test
    fun chiEntraDaSeNonRisultaAggiunto() {
        assertEquals(NoticeKind.Joined, notice(TdApi.MessageChatAddMembers(longArrayOf(2)))?.kind)
    }

    @Test
    fun aggiuntoDaUnAltro() {
        val n = notice(TdApi.MessageChatAddMembers(longArrayOf(1, 3)))!!
        assertEquals(NoticeKind.Added, n.kind)
        assertEquals("Io, Bruno", n.targets)
        assertEquals(true, n.toMe)
    }

    @Test
    fun uscitoORimosso() {
        assertEquals(NoticeKind.Left, notice(TdApi.MessageChatDeleteMember(2))?.kind)
        val n = notice(TdApi.MessageChatDeleteMember(3), from = 1)!!
        assertEquals(NoticeKind.Removed, n.kind)
        assertEquals("Bruno", n.targets)
        assertEquals(true, n.byMe)
    }

    @Test
    fun unMessaggioNormaleNonEUnAvviso() {
        assertNull(notice(TdApi.MessageText()))
    }
}
