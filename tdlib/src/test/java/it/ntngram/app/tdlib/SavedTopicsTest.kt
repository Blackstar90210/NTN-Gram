package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedTopicsTest {
    private val now = 1_800_000_000L

    private fun topic(id: Int, mute: Int = 0, last: Long = 0L, read: Long = 0L, unread: Int = 0) = TdApi.ForumTopic().apply {
        info = TdApi.ForumTopicInfo().apply {
            chatId = -100L
            forumTopicId = id
            name = "Città è così 🎲 $id"
            icon = TdApi.ForumTopicIcon(7, 9L)
            isClosed = id == 2
        }
        order = 1000L - id
        isPinned = id == 1
        unreadCount = unread
        unreadMentionCount = 3
        lastReadInboxMessageId = read
        lastMessage = if (last == 0L) null else TdApi.Message().apply { this.id = last }
        notificationSettings = TdApi.ChatNotificationSettings().apply { muteFor = mute }
    }

    @Test
    fun `la lista riletta è uguale a quella salvata`() {
        val saved = SavedTopics.encode(listOf(topic(1, last = 50, read = 10, unread = 4), topic(2)), now)
        val (first, second) = SavedTopics.decode(-100L, saved, now)
        assertEquals("Città è così 🎲 1", first.topic.info.name)
        assertEquals(-100L, first.topic.info.chatId)
        assertEquals(999L, first.topic.order)
        assertTrue(first.topic.isPinned)
        assertEquals(4, first.topic.unreadCount)
        assertEquals(3, first.topic.unreadMentionCount)
        assertEquals(50L, first.lastMessageId)
        assertTrue(second.topic.info.isClosed)
        assertFalse(second.topic.isPinned)
        assertEquals(0L, second.lastMessageId)
    }

    @Test
    fun `se l'ultimo messaggio era letto non restano non letti`() {
        val saved = SavedTopics.encode(listOf(topic(1, last = 50, read = 50, unread = 4)), now)
        assertEquals(0, SavedTopics.decode(-100L, saved, now).single().topic.unreadCount)
    }

    @Test
    fun `il silenzio a tempo scade anche a telefono spento, quello per sempre no`() {
        val saved = SavedTopics.encode(listOf(topic(1, mute = 3600), topic(2, mute = Int.MAX_VALUE)), now)
        assertEquals(listOf(600, Int.MAX_VALUE), SavedTopics.decode(-100L, saved, now + 3000).map { it.topic.notificationSettings.muteFor })
        assertEquals(0, SavedTopics.decode(-100L, saved, now + 9000).first().topic.notificationSettings.muteFor)
    }

    @Test
    fun `una lista uguale non si riscrive`() {
        val forever = listOf(topic(1, mute = Int.MAX_VALUE, last = 5))
        assertArrayEquals(SavedTopics.encode(forever, now), SavedTopics.encode(forever, now + 60))
    }

    @Test
    fun `dati rovinati danno una lista vuota`() {
        val saved = SavedTopics.encode(listOf(topic(1)), now)
        assertTrue(SavedTopics.decode(-100L, saved.copyOf(saved.size / 2), now).isEmpty())
        assertTrue(SavedTopics.decode(-100L, byteArrayOf(1, 2, 3), now).isEmpty())
    }
}
