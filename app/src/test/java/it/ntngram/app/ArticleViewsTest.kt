package it.ntngram.app

import it.ntngram.app.tdlib.Article
import it.ntngram.app.tdlib.ArticleBlock
import it.ntngram.app.tdlib.ArticleText
import it.ntngram.app.tdlib.ArticleTextKind
import it.ntngram.app.tdlib.LinkKind
import it.ntngram.app.tdlib.StyleKind
import it.ntngram.app.tdlib.TextLink
import it.ntngram.app.tdlib.TextStyleSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleViewsTest {
    private fun text(kind: ArticleTextKind, text: String, vararg styles: TextStyleSpan) = ArticleBlock.Text(kind, ArticleText(text, styles = styles.toList()))
    private fun cell(columns: Int = 1, rows: Int = 1) = ArticleBlock.Cell(ArticleText("x"), false, columns, rows)

    @Test
    fun `la scheda prende titolo e paragrafi, con gli spoiler coperti`() {
        val article = Article(
            listOf(
                text(ArticleTextKind.Title, "Titolo"),
                text(ArticleTextKind.Paragraph, "Finisce bene", TextStyleSpan(9, 13, StyleKind.Spoiler)),
                text(ArticleTextKind.Paragraph, "Ciao"),
            ),
        )
        assertEquals("Titolo", article.cardTitle())
        assertEquals("Finisce b••• Ciao", article.cardText())
        assertFalse(article.short)
    }

    @Test
    fun `poche righe di solo testo restano un messaggio normale`() {
        assertTrue(Article(listOf(text(ArticleTextKind.Paragraph, "Ciao"))).short)
        assertFalse(Article(listOf(text(ArticleTextKind.Paragraph, "Ciao")), complete = false).short)
        assertFalse(Article(listOf(text(ArticleTextKind.Paragraph, "a".repeat(601)))).short)
    }

    @Test
    fun `le caselle unite spostano quelle accanto`() {
        val placed = placeCells(listOf(listOf(cell(rows = 2), cell(columns = 2)), listOf(cell(), cell())))
        assertEquals(listOf(0 to 0, 0 to 1, 1 to 1, 1 to 2), placed.map { it.row to it.column })
    }

    @Test
    fun `una casella non esce dalla tabella`() {
        val placed = placeCells(listOf(listOf(cell(columns = 1_000_000, rows = 1_000_000)))).single()
        assertEquals(1 to 40, placed.rows to placed.columns)
    }

    @Test
    fun `solo i link che portano fuori lasciano aperto l'articolo`() {
        assertTrue(TextLink(0, 1, LinkKind.Url, "https://example.org").staysOnPage())
        assertTrue(TextLink(0, 1, LinkKind.Email, "a@example.org").staysOnPage())
        assertFalse(TextLink(0, 1, LinkKind.Mention, "@canale").staysOnPage())
    }
}
