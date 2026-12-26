package it.ntngram.app

import java.net.URLDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackTest {
    private val details = listOf("Versione 1.0, build 167", "Nothing A024", "Android 16")

    @Test
    fun titoloDallaPrimaRiga() {
        assertEquals("Il vocale si ferma", feedbackTitle("  Il vocale si ferma \nEro in una chat"))
        val long = feedbackTitle("a".repeat(200))
        assertEquals(71, long.length)
        assertTrue(long.endsWith("…"))
    }

    @Test
    fun emojiMaiSpezzata() {
        assertEquals("a".repeat(69) + "…", feedbackTitle("a".repeat(69) + "😀 e altro testo"))
        assertEquals("ab", cutText("ab😀", 3))
        assertEquals("ab😀", cutText("ab😀", 4))
    }

    @Test
    fun githubTornaUguale() {
        val text = "Però: 100% & #1?\nSeconda riga + più"
        val url = githubFeedbackUrl(text, details)!!
        assertTrue(url.startsWith("https://github.com/Blackstar90210/NTN-Gram/issues/new?title="))
        assertFalse(url.contains('+'))
        assertFalse(url.contains('#'))
        assertEquals(feedbackBody(text, details), URLDecoder.decode(url.substringAfter("&body="), "UTF-8"))
    }

    @Test
    fun testoTroppoLungoPerGithub() {
        assertNotNull(githubFeedbackUrl("Perché il vocale è così? ".repeat(60), details))
        assertNull(githubFeedbackUrl("क".repeat(FEEDBACK_MAX), details))
        assertNotNull(githubFeedbackUrl("क".repeat(300), details))
    }

    @Test
    fun email() {
        val uri = mailFeedbackUri("a@b.it", "Non va", details)
        assertTrue(uri.startsWith("mailto:a@b.it?subject=NTN-Gram%3A%20Non%20va&body=Non%20va%0A%0A---%0A"))
    }

    @Test
    fun nomiDelTelefono() {
        assertEquals("Nothing A024", phoneName("Nothing", "A024"))
        assertEquals("OnePlus 13", phoneName("OnePlus", "OnePlus 13"))
        assertEquals("Qualcomm SM8735", chipName("QTI", "SM8735"))
        assertNull(chipName("unknown", "unknown"))
        assertEquals("Tensor G5", chipName("unknown", "Tensor G5"))
    }
}
