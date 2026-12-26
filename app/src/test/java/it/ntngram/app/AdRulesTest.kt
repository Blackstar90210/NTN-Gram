package it.ntngram.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import it.ntngram.app.tdlib.AccentColor
import it.ntngram.app.tdlib.Ad
import it.ntngram.app.tdlib.AdRef
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.VideoAd
import it.ntngram.app.tdlib.VideoAds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdRulesTest {
    private val posts = (20L downTo 1L).toList()

    @Test
    fun `gli annunci stanno in fondo e ogni tanti messaggi`() {
        assertEquals(mapOf("a" to 20L), placeAds(posts, listOf("a", "b"), 0, emptyMap()))
        assertEquals(mapOf("a" to 20L, "b" to 15L, "c" to 10L), placeAds(posts, listOf("a", "b", "c"), 5, emptyMap()))
        assertEquals(mapOf("a" to 20L), placeAds(posts, listOf("a", "b"), 20, emptyMap()))
        assertTrue(placeAds(emptyList(), listOf("a"), 5, emptyMap()).isEmpty())
    }

    @Test
    fun `con un messaggio nuovo si sposta solo l'annuncio in fondo`() {
        val before = placeAds(posts, listOf("a", "b", "c"), 5, emptyMap())
        val after = placeAds(listOf(22L, 21L) + posts, listOf("a", "b", "c"), 5, before)
        assertEquals(mapOf("a" to 22L, "b" to 15L, "c" to 10L), after)
    }

    private fun ad(id: Long) = Ad(
        AdRef.InVideo(id), false, true, "t", "x", emptyList(), emptyList(), ContentKind.Text, null, "", 5, "https://t.me/a", null, "", "",
    )

    @Test
    fun `i tempi degli annunci di un video`() {
        val clock = VideoAdClock(VideoAds(listOf(VideoAd(ad(1), 5, 10), VideoAd(ad(2), 0, 10)), startDelay = 3, betweenDelay = 20))
        clock.advance(2900)
        assertNull(clock.current)
        clock.advance(100)
        assertEquals(AdRef.InVideo(1), clock.current?.ad?.ref)
        clock.advance(4900)
        assertFalse(clock.canClose)
        clock.advance(100)
        assertTrue(clock.canClose)
        clock.advance(5000)
        assertNull(clock.current)
        clock.advance(19_900)
        assertNull(clock.current)
        clock.advance(100)
        assertEquals(AdRef.InVideo(2), clock.current?.ad?.ref)
        assertTrue(clock.canClose)
        clock.hide()
        clock.advance(100_000)
        assertNull(clock.current)
    }

    @Test
    fun `solo i link di Telegram si aprono senza conferma`() {
        listOf("https://t.me/prova", "t.me/prova?start=x", "HTTPS://T.ME/prova", "tg://resolve?domain=prova", "https://telegram.me/a", "http://www.telegram.dog/a")
            .forEach { assertTrue(it, opensInApp(it)) }
        listOf(
            "https://t.me@evil.com/", "https://t.me.evil.com/", "https://evil.com/t.me/", "https://evil.com\\@t.me/", "https://t.me\\@evil.com/",
            "https://evil.com/?u=https://t.me/a", "https://t.me:8443/a", "https://telegra.ph/a", "tg:resolve", "intent://t.me/#Intent;end", "https://tme.com",
        ).forEach { assertFalse(it, opensInApp(it)) }
    }

    @Test
    fun `l'indirizzo mostrato e quello vero`() {
        assertEquals("https://example.com/a?b=c#d", siteAddress(" https://example.com/a?b=c#d "))
        assertEquals("https://example.com", siteAddress("example.com"))
        assertEquals("https://example.com:8080/a", siteAddress("example.com:8080/a"))
        assertEquals("https://t.me@evil.com/", siteAddress("https://t.me@evil.com/"))
        assertEquals("https://example.com/%E2%80%AEgpj%0A%20x", siteAddress("https://example.com/\u202Egpj\n x"))
        assertTrue(siteAddress("https://аpple.com/")!!.startsWith("https://xn--"))
        listOf("intent://x#Intent;end", "javascript:alert(1)", "mailto:a@b.it", "https://a:b:c/", "file:///sdcard/a", "content://a/b", "market://details?id=x", "https://", "")
            .forEach { assertNull(it, siteAddress(it)) }
    }

    @Test
    fun `i colori si leggono in chiaro e in scuro`() {
        val extra = mapOf(9 to AccentColor(light = 0xFFFF99, dark = 0x101040))
        for ((background, text) in listOf(Color.White to Color.Black, Color(0xFFE8E8E8) to Color.Black, Color.Black to Color.White, Color(0xFF1B1B1B) to Color.White)) {
            for (id in listOf(0, 1, 2, 3, 4, 5, 6, 9, 77)) {
                val accent = adAccent(id, extra, background, text)
                assertTrue("$id", contrast(accent, background) >= 4.5f)
                assertTrue("$id", contrast(accent, adTint(accent).compositeOver(background)) >= 4.5f)
            }
        }
    }
}
