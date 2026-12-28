package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleTest {
    private fun plain(text: String) = TdApi.RichTextPlain(text)
    private fun paragraph(text: TdApi.RichText) = TdApi.PageBlockParagraph(text)
    private fun item(label: String, text: String) =
        TdApi.PageBlockListItem().apply { this.label = label; blocks = arrayOf(paragraph(plain(text))) }

    private val rich = TdApi.RichTexts(
        arrayOf(plain("Leggi "), TdApi.RichTextUrl(TdApi.RichTextBold(plain("qui")), "https://example.org", false), plain(" ora")),
    )

    @Test
    fun stiliELinkAnnidati() {
        val block = TdApi.RichMessage(arrayOf(paragraph(rich)), false, true).toArticle().blocks.single() as ArticleBlock.Text
        assertEquals("Leggi qui ora", block.body.text)
        assertEquals(listOf(TextStyleSpan(6, 9, StyleKind.Bold)), block.body.styles)
        assertEquals(listOf(TextLink(6, 9, LinkKind.Url, "https://example.org")), block.body.links)
    }

    @Test
    fun paroleInUnTestoSolo() {
        val message = TdApi.RichMessage(
            arrayOf(
                TdApi.PageBlockTitle(plain("Titolo")),
                TdApi.PageBlockDivider(),
                TdApi.PageBlockList(arrayOf(item("1.", "uno"), item("", "due"))),
                paragraph(rich),
            ),
            false,
            true,
        )
        val text = message.plainText()
        assertEquals("Titolo\n1. uno\n• due\nLeggi qui ora", text.text)
        text.entities.forEach { assertEquals("qui", text.text.substring(it.offset, it.offset + it.length)) }
        assertEquals(2, text.entities.size)
        assertEquals(ContentKind.Text to text.text, TdApi.MessageRichMessage(message).describe())
    }

    @Test
    fun caselleETabelle() {
        val done = item("", "fatto").apply { hasCheckbox = true; isChecked = true }
        val cell = TdApi.PageBlockTableCell().apply { text = plain("A"); isHeader = true }
        val table = TdApi.PageBlockTable().apply { cells = arrayOf(arrayOf(cell, TdApi.PageBlockTableCell())) }
        val (list, grid) = TdApi.RichMessage(arrayOf(TdApi.PageBlockList(arrayOf(done, item("", "no"))), table), false, true).toArticle().blocks
        assertEquals(listOf(true, null), (list as ArticleBlock.Items).items.map { it.checked })
        val row = (grid as ArticleBlock.Table).rows.single()
        assertEquals(listOf("A", ""), row.map { it.body.text })
        assertTrue(row.all { it.columns == 1 && it.rows == 1 })
    }

    @Test
    fun soloContenutiSconosciuti() {
        val message = TdApi.RichMessage(arrayOf(TdApi.PageBlockUnsupported(), TdApi.PageBlockAnchor("a")), false, false)
        assertEquals(listOf(ArticleBlock.Other(ContentKind.Other, "")), message.toArticle().blocks)
        assertEquals(ContentKind.Other, TdApi.MessageRichMessage(message).describe().first)
        assertEquals(false, message.toArticle().complete)
        assertNull(TdApi.MessageRichMessage(message).media())
    }

    @Test
    fun emailETelefono() {
        val text = TdApi.RichTexts(
            arrayOf(TdApi.RichTextEmailAddress(plain("scrivici"), "a@example.org"), plain(" "), TdApi.RichTextPhoneNumber(plain("chiama"), "+39000")),
        )
        val block = TdApi.RichMessage(arrayOf(paragraph(text)), false, true).toArticle().blocks.single() as ArticleBlock.Text
        assertEquals(
            listOf(TextLink(0, 8, LinkKind.Email, "a@example.org"), TextLink(9, 15, LinkKind.Phone, "+39000")),
            block.body.links,
        )
    }
}
