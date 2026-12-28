package it.ntngram.app

import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.LinkKind
import it.ntngram.app.tdlib.LinkPreviewInfo
import it.ntngram.app.tdlib.MessageItem
import it.ntngram.app.tdlib.SendState
import it.ntngram.app.tdlib.StyleKind
import it.ntngram.app.tdlib.StyledText
import it.ntngram.app.tdlib.TextLink
import it.ntngram.app.tdlib.TextStyleSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SavedBoxTest {
    private val site = LinkPreviewInfo("https://www.esempio.it/pagina", "", "Titolo", "", null)

    private fun note(
        text: String,
        styles: List<TextStyleSpan> = emptyList(),
        links: List<TextLink> = emptyList(),
        preview: LinkPreviewInfo? = null,
    ) = MessageItem(
        id = 1, outgoing = true, senderKey = 1, senderName = null, kind = ContentKind.Text, text = text, date = 0, edited = false,
        sendState = SendState.Sent, reply = null, media = null, links = links, styles = styles, preview = preview,
    )

    @Test
    fun `dopo un'etichetta la formattazione resta sulle stesse parole`() {
        val text = boxText("Vocale", note("ciao mondo", listOf(TextStyleSpan(5, 10, StyleKind.Bold))), "\n")
        assertEquals("Vocale\nciao mondo", text.text)
        assertEquals("mondo", text.styles.single().let { text.text.substring(it.start, it.end) })
    }

    @Test
    fun `senza testo resta solo l'etichetta`() = assertEquals(StyledText("Vocale"), boxText("Vocale", note(""), "\n"))

    @Test
    fun `un link è sottolineato, sotto uno spoiler no`() {
        val link = TextLink(0, 10, LinkKind.Url, "esempio.it")
        assertEquals(listOf(TextStyleSpan(0, 10, StyleKind.Underline)), boxText("", note("esempio.it", links = listOf(link))).styles)
        val spoiler = TextStyleSpan(0, 10, StyleKind.Spoiler)
        assertEquals(listOf(spoiler), boxText("", note("esempio.it", listOf(spoiler), listOf(link))).styles)
    }

    @Test
    fun `l'anteprima non svela un link sotto uno spoiler`() {
        val link = TextLink(0, 10, LinkKind.Url, "esempio.it")
        assertNotNull(boxPreview(note("esempio.it", links = listOf(link), preview = site)))
        assertNull(boxPreview(note("esempio.it", listOf(TextStyleSpan(0, 10, StyleKind.Spoiler)), listOf(link), site)))
        assertNull(boxPreview(note("esempio.it", links = listOf(link), preview = site.copy(title = ""))))
    }

    @Test
    fun `senza nome del sito si vede l'indirizzo`() {
        assertEquals("esempio.it", siteLabel(site))
        assertEquals("Esempio", siteLabel(site.copy(siteName = "Esempio")))
    }
}
