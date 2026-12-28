package it.ntngram.app.tdlib

import org.drinkless.tdlib.TdApi

// Un messaggio lungo con titoli, foto, tabelle ed elenchi, che su Telegram possono scrivere gli abbonati Premium.
data class Article(
    val blocks: List<ArticleBlock>,
    val rightToLeft: Boolean = false,
    // Falso se Telegram ne ha mandato solo l'inizio: il resto si chiede con Conversation.fullArticle.
    val complete: Boolean = true,
) {
    // Poche righe di solo testo: si leggono in chat come un messaggio qualsiasi, senza aprire una pagina.
    val short: Boolean
        get() = complete && blocks.all { it is ArticleBlock.Text && it.kind == ArticleTextKind.Paragraph } &&
            blocks.sumOf { (it as ArticleBlock.Text).body.text.length } <= SHORT_ARTICLE
}

private const val SHORT_ARTICLE = 600

// Un testo con stili e link, come quello di un messaggio.
data class ArticleText(val text: String, val links: List<TextLink> = emptyList(), val styles: List<TextStyleSpan> = emptyList())

enum class ArticleTextKind { Title, Subtitle, Heading, Kicker, Paragraph, Footer, Code, PullQuote }

sealed interface ArticleBlock {
    data class Text(val kind: ArticleTextKind, val body: ArticleText) : ArticleBlock
    data object Divider : ArticleBlock
    data class Quote(val blocks: List<ArticleBlock>, val credit: ArticleText?) : ArticleBlock
    // checked: null se la voce non ha la casella da spuntare.
    data class Item(val label: String, val checked: Boolean?, val blocks: List<ArticleBlock>)
    data class Items(val items: List<Item>) : ArticleBlock
    data class Picture(val media: Media, val kind: ContentKind, val spoiler: Boolean, val caption: ArticleText?) : ArticleBlock
    // Più foto o video insieme.
    data class Gallery(val pictures: List<Picture>, val caption: ArticleText?) : ArticleBlock
    data class Cell(val body: ArticleText, val header: Boolean, val columns: Int, val rows: Int)
    data class Table(val rows: List<List<Cell>>, val caption: ArticleText?) : ArticleBlock
    data class Details(val header: ArticleText, val blocks: List<ArticleBlock>, val open: Boolean) : ArticleBlock
    // Qualcosa che si apre altrove: un'altra pagina, un canale, un contenuto incorporato.
    data class Link(val title: String, val url: String) : ArticleBlock
    // Audio, documenti, mappe e pulsanti: si dice che ci sono, senza farli sparire.
    data class Other(val kind: ContentKind, val name: String) : ArticleBlock
}

internal fun TdApi.RichMessage.toArticle() = Article(blocks.toBlocks(), isRtl, isFull)

private fun Array<TdApi.PageBlock>?.toBlocks(): List<ArticleBlock> = orEmpty().flatMap { it.toBlocks() }

private fun text(kind: ArticleTextKind, text: TdApi.RichText?): List<ArticleBlock> =
    text.toBody()?.let { listOf(ArticleBlock.Text(kind, it)) }.orEmpty()

private fun TdApi.PageBlock.toBlocks(): List<ArticleBlock> = when (this) {
    is TdApi.PageBlockTitle -> text(ArticleTextKind.Title, title)
    is TdApi.PageBlockSubtitle -> text(ArticleTextKind.Subtitle, subtitle)
    is TdApi.PageBlockAuthorDate -> text(ArticleTextKind.Footer, author)
    is TdApi.PageBlockHeader -> text(ArticleTextKind.Title, header)
    is TdApi.PageBlockSubheader -> text(ArticleTextKind.Heading, subheader)
    is TdApi.PageBlockSectionHeading -> text(if (size <= 1) ArticleTextKind.Title else ArticleTextKind.Heading, text)
    is TdApi.PageBlockKicker -> text(ArticleTextKind.Kicker, kicker)
    is TdApi.PageBlockParagraph -> text(ArticleTextKind.Paragraph, text)
    is TdApi.PageBlockPreformatted -> text(ArticleTextKind.Code, text)
    is TdApi.PageBlockFooter -> text(ArticleTextKind.Footer, footer)
    is TdApi.PageBlockMathematicalExpression -> text(ArticleTextKind.Code, TdApi.RichTextPlain(expression))
    is TdApi.PageBlockPullQuote -> text(ArticleTextKind.PullQuote, text) + text(ArticleTextKind.Footer, credit)
    is TdApi.PageBlockDivider -> listOf(ArticleBlock.Divider)
    is TdApi.PageBlockBlockQuote -> listOf(ArticleBlock.Quote(blocks.toBlocks(), credit.toBody()))
    is TdApi.PageBlockExpandableBlockQuote -> listOf(ArticleBlock.Quote(blocks.toBlocks(), credit.toBody()))
    is TdApi.PageBlockList -> listOf(
        ArticleBlock.Items(items.map { ArticleBlock.Item(it.label.orEmpty(), if (it.hasCheckbox) it.isChecked else null, it.blocks.toBlocks()) }),
    )
    is TdApi.PageBlockPhoto -> listOfNotNull(photo?.toMedia()?.let { ArticleBlock.Picture(it, ContentKind.Photo, hasSpoiler, caption.toBody()) })
    is TdApi.PageBlockVideo -> listOfNotNull(video?.toMedia()?.let { ArticleBlock.Picture(it, ContentKind.Video, hasSpoiler, caption.toBody()) })
    is TdApi.PageBlockAnimation -> listOfNotNull(animation?.toMedia()?.let { ArticleBlock.Picture(it, ContentKind.Gif, hasSpoiler, caption.toBody()) })
    is TdApi.PageBlockCover -> cover?.toBlocks().orEmpty()
    is TdApi.PageBlockCollage -> gallery(blocks, caption)
    is TdApi.PageBlockSlideshow -> gallery(blocks, caption)
    is TdApi.PageBlockTable -> listOf(
        ArticleBlock.Table(
            cells.map { row ->
                row.map { ArticleBlock.Cell(it.text.toBody() ?: ArticleText(""), it.isHeader, it.colspan.coerceAtLeast(1), it.rowspan.coerceAtLeast(1)) }
            },
            caption.toBody(),
        ),
    )
    is TdApi.PageBlockDetails -> listOf(ArticleBlock.Details(header.toBody() ?: ArticleText("…"), blocks.toBlocks(), isOpen))
    is TdApi.PageBlockChatLink -> listOf(ArticleBlock.Link(title, "https://t.me/$username"))
    is TdApi.PageBlockEmbedded -> if (url.isNullOrBlank()) emptyList() else listOf(ArticleBlock.Link(url, url))
    is TdApi.PageBlockEmbeddedPost -> listOf(ArticleBlock.Quote(blocks.toBlocks(), ArticleText(author.orEmpty())))
    is TdApi.PageBlockRelatedArticles ->
        text(ArticleTextKind.Heading, header) + articles.map { ArticleBlock.Link(it.title.orEmpty().ifBlank { it.url }, it.url) }
    is TdApi.PageBlockAudio -> listOf(ArticleBlock.Other(ContentKind.Audio, audio?.let { it.title.ifBlank { it.fileName } }.orEmpty()))
    is TdApi.PageBlockDocument -> listOf(ArticleBlock.Other(ContentKind.File, document?.fileName.orEmpty()))
    is TdApi.PageBlockVoiceNote -> listOf(ArticleBlock.Other(ContentKind.Voice, ""))
    is TdApi.PageBlockMap -> listOf(ArticleBlock.Other(ContentKind.Location, ""))
    // I segnaposto non si vedono.
    is TdApi.PageBlockAnchor -> emptyList()
    else -> listOf(ArticleBlock.Other(ContentKind.Other, ""))
}

private fun gallery(blocks: Array<TdApi.PageBlock>, caption: TdApi.PageBlockCaption?): List<ArticleBlock> {
    val inside = blocks.toBlocks()
    val pictures = inside.filterIsInstance<ArticleBlock.Picture>()
    if (pictures.isEmpty()) return inside
    return listOf(ArticleBlock.Gallery(pictures, caption.toBody())) + inside.filter { it !is ArticleBlock.Picture }
}

private fun TdApi.PageBlockCaption?.toBody(): ArticleText? = this?.let { it.text.toBody() ?: it.credit.toBody() }

private fun TdApi.RichText?.toBody(): ArticleText? =
    this?.toFormatted()?.takeIf { it.text.isNotBlank() }?.let { ArticleText(it.text, it.links(), it.styles()) }

// Il testo ricco è un albero (grassetto dentro un link dentro...): qui diventa un testo solo con i suoi tratti,
// come quello dei messaggi, così stili e link si trattano allo stesso modo.
internal fun TdApi.RichText.toFormatted(): TdApi.FormattedText {
    val out = StringBuilder()
    val entities = mutableListOf<TdApi.TextEntity>()
    fun add(rich: TdApi.RichText?) {
        val start = out.length
        fun span(inner: TdApi.RichText?, type: TdApi.TextEntityType?) {
            add(inner)
            if (type != null && out.length > start) entities += TdApi.TextEntity(start, out.length - start, type)
        }
        fun word(text: String?, type: TdApi.TextEntityType) {
            out.append(text.orEmpty())
            if (out.length > start) entities += TdApi.TextEntity(start, out.length - start, type)
        }
        when (rich) {
            null -> Unit
            is TdApi.RichTextPlain -> out.append(rich.text.orEmpty())
            is TdApi.RichTexts -> rich.texts.forEach(::add)
            is TdApi.RichTextBold -> span(rich.text, TdApi.TextEntityTypeBold())
            is TdApi.RichTextItalic -> span(rich.text, TdApi.TextEntityTypeItalic())
            is TdApi.RichTextUnderline -> span(rich.text, TdApi.TextEntityTypeUnderline())
            is TdApi.RichTextStrikethrough -> span(rich.text, TdApi.TextEntityTypeStrikethrough())
            is TdApi.RichTextSpoiler -> span(rich.text, TdApi.TextEntityTypeSpoiler())
            is TdApi.RichTextFixed -> span(rich.text, TdApi.TextEntityTypeCode())
            is TdApi.RichTextUrl -> span(rich.text, TdApi.TextEntityTypeTextUrl(rich.url))
            is TdApi.RichTextEmailAddress -> span(rich.text, TdApi.TextEntityTypeTextUrl("mailto:${rich.emailAddress}"))
            is TdApi.RichTextPhoneNumber -> span(rich.text, TdApi.TextEntityTypeTextUrl("tel:${rich.phoneNumber}"))
            is TdApi.RichTextMention -> span(rich.text, TdApi.TextEntityTypeMention())
            is TdApi.RichTextMentionName -> span(rich.text, TdApi.TextEntityTypeMentionName(rich.userId))
            is TdApi.RichTextHashtag -> span(rich.text, TdApi.TextEntityTypeHashtag())
            is TdApi.RichTextCustomEmoji -> word(rich.alternativeText, TdApi.TextEntityTypeCustomEmoji(rich.customEmojiId))
            is TdApi.RichTextMathematicalExpression -> word(rich.expression, TdApi.TextEntityTypeCode())
            // Questi non hanno un aspetto loro nell'app: resta il testo.
            is TdApi.RichTextSubscript -> add(rich.text)
            is TdApi.RichTextSuperscript -> add(rich.text)
            is TdApi.RichTextMarked -> add(rich.text)
            is TdApi.RichTextDateTime -> add(rich.text)
            is TdApi.RichTextCashtag -> add(rich.text)
            is TdApi.RichTextBankCardNumber -> add(rich.text)
            is TdApi.RichTextTonAddress -> add(rich.text)
            is TdApi.RichTextBotCommand -> add(rich.text)
            is TdApi.RichTextButton -> add(rich.button?.text)
            is TdApi.RichTextDiff -> add(rich.text)
            is TdApi.RichTextReference -> add(rich.text)
            is TdApi.RichTextReferenceLink -> add(rich.text)
            is TdApi.RichTextAnchorLink -> add(rich.text)
            else -> Unit
        }
    }
    add(this)
    return TdApi.FormattedText(out.toString(), entities.inOrder())
}

// Le parole di un articolo in un testo solo, un blocco per riga: per l'elenco delle chat, le risposte, le notifiche e Copia.
internal fun TdApi.RichMessage.plainText(): TdApi.FormattedText {
    val out = StringBuilder()
    val entities = mutableListOf<TdApi.TextEntity>()
    fun line(rich: TdApi.RichText?, prefix: String = "") {
        val part = rich?.toFormatted()?.takeIf { it.text.isNotBlank() } ?: return
        if (out.isNotEmpty()) out.append('\n')
        out.append(prefix)
        part.entities.forEach { entities += TdApi.TextEntity(it.offset + out.length, it.length, it.type) }
        out.append(part.text)
    }
    fun add(blocks: Array<TdApi.PageBlock>?) {
        blocks?.forEach { block ->
            when (block) {
                is TdApi.PageBlockTitle -> line(block.title)
                is TdApi.PageBlockSubtitle -> line(block.subtitle)
                is TdApi.PageBlockAuthorDate -> line(block.author)
                is TdApi.PageBlockHeader -> line(block.header)
                is TdApi.PageBlockSubheader -> line(block.subheader)
                is TdApi.PageBlockSectionHeading -> line(block.text)
                is TdApi.PageBlockKicker -> line(block.kicker)
                is TdApi.PageBlockParagraph -> line(block.text)
                is TdApi.PageBlockPreformatted -> line(block.text)
                is TdApi.PageBlockFooter -> line(block.footer)
                is TdApi.PageBlockPullQuote -> line(block.text)
                is TdApi.PageBlockMathematicalExpression -> line(TdApi.RichTextPlain(block.expression))
                is TdApi.PageBlockBlockQuote -> add(block.blocks)
                is TdApi.PageBlockExpandableBlockQuote -> add(block.blocks)
                is TdApi.PageBlockList -> block.items.forEach { item ->
                    // Il segno della voce sta davanti alla sua prima riga.
                    val first = item.blocks?.firstOrNull() as? TdApi.PageBlockParagraph
                    if (first != null) line(first.text, item.label.orEmpty().ifBlank { "•" } + " ")
                    add(if (first != null) item.blocks.drop(1).toTypedArray() else item.blocks)
                }
                is TdApi.PageBlockPhoto -> line(block.caption?.text)
                is TdApi.PageBlockVideo -> line(block.caption?.text)
                is TdApi.PageBlockAnimation -> line(block.caption?.text)
                is TdApi.PageBlockCover -> block.cover?.let { add(arrayOf(it)) }
                is TdApi.PageBlockCollage -> add(block.blocks)
                is TdApi.PageBlockSlideshow -> add(block.blocks)
                is TdApi.PageBlockEmbeddedPost -> add(block.blocks)
                is TdApi.PageBlockTable -> block.cells.forEach { row -> line(TdApi.RichTexts(row.flatMap { listOfNotNull(it.text, TdApi.RichTextPlain("  ")) }.dropLast(1).toTypedArray())) }
                is TdApi.PageBlockDetails -> {
                    line(block.header)
                    add(block.blocks)
                }
                else -> Unit
            }
        }
    }
    add(blocks)
    return TdApi.FormattedText(out.toString(), entities.inOrder())
}

// I file delle foto e dei video di un articolo.
internal fun TdApi.RichMessage.files(): List<TdApi.File?> {
    fun of(block: TdApi.PageBlock?): List<TdApi.File?> = when (block) {
        is TdApi.PageBlockPhoto -> block.photo?.sizes?.map { it.photo }.orEmpty()
        is TdApi.PageBlockVideo -> listOf(block.video?.thumbnail?.file, block.video?.video)
        is TdApi.PageBlockAnimation -> listOf(block.animation?.thumbnail?.file, block.animation?.animation)
        is TdApi.PageBlockCover -> of(block.cover)
        is TdApi.PageBlockCollage -> block.blocks.flatMap(::of)
        is TdApi.PageBlockSlideshow -> block.blocks.flatMap(::of)
        is TdApi.PageBlockDetails -> block.blocks.flatMap(::of)
        is TdApi.PageBlockBlockQuote -> block.blocks.flatMap(::of)
        is TdApi.PageBlockExpandableBlockQuote -> block.blocks.flatMap(::of)
        is TdApi.PageBlockEmbeddedPost -> block.blocks.flatMap(::of)
        is TdApi.PageBlockList -> block.items.flatMap { it.blocks.flatMap(::of) }
        else -> emptyList()
    }
    return blocks.flatMap(::of)
}
