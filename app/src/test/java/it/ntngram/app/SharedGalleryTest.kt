package it.ntngram.app

import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.Media
import it.ntngram.app.tdlib.MediaFilter
import it.ntngram.app.tdlib.SharedMedia
import it.ntngram.app.tdlib.SharedMediaPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SharedGalleryTest {
    private fun shared(vararg ids: Long) = ids.map { SharedMedia(it, ContentKind.Photo, Media(null, it.toInt(), null, 0, 0, 0, "", "", 0L)) }
    private fun SharedGallery.ids() = items?.map { it.messageId }

    @Test
    fun `i blocchi si aggiungono in fondo senza doppioni`() = runBlocking {
        val asked = ArrayList<Long>()
        val gallery = SharedGallery { _, from ->
            asked += from
            if (from == 0L) SharedMediaPage(shared(9, 8), 3, nextFrom = 8) else SharedMediaPage(shared(8, 7), 3)
        }
        assertNull(gallery.items)
        gallery.more()
        assertEquals(3, gallery.count)
        gallery.more()
        gallery.more()
        assertEquals(listOf(9L, 8L, 7L), gallery.ids())
        assertEquals(listOf(0L, 8L), asked)
        assertFalse(gallery.hasMore)
    }

    @Test
    fun `un blocco vuoto non ferma la ricerca`() = runBlocking {
        val gallery = SharedGallery { _, from ->
            if (from == 0L) SharedMediaPage(emptyList(), 1, nextFrom = 5) else SharedMediaPage(shared(4), 1)
        }
        gallery.more()
        assertEquals(listOf(4L), gallery.ids())
    }

    @Test
    fun `cambiando filtro la risposta di prima si butta`() = runBlocking {
        val slow = CompletableDeferred<Unit>()
        val gallery = SharedGallery { only, _ ->
            if (only == MediaFilter.All) {
                slow.await()
                SharedMediaPage(shared(1), 1)
            } else {
                SharedMediaPage(shared(2), 1)
            }
        }
        val first = launch { gallery.more() }
        yield()
        gallery.choose(MediaFilter.Videos)
        gallery.more()
        slow.complete(Unit)
        first.join()
        assertEquals(listOf(2L), gallery.ids())
    }
}
