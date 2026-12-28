package it.ntngram.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.CheckIcon
import it.ntngram.app.designsystem.ChevronIcon
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.Article
import it.ntngram.app.tdlib.ArticleBlock
import it.ntngram.app.tdlib.ArticleText
import it.ntngram.app.tdlib.ArticleTextKind
import it.ntngram.app.tdlib.LinkKind
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.TextLink
import kotlinx.coroutines.CancellationException

private val TitleKinds = setOf(ArticleTextKind.Title, ArticleTextKind.Heading)

// Il titolo della scheda in chat: il primo dell'articolo. Vuoto se non ne ha.
internal fun Article.cardTitle(): String =
    blocks.firstNotNullOfOrNull { (it as? ArticleBlock.Text)?.takeIf { text -> text.kind in TitleKinds } }?.body?.masked().orEmpty()

// Le prime righe: sottotitolo e paragrafi, finché bastano.
internal fun Article.cardText(): String {
    val out = StringBuilder()
    for (block in blocks) {
        if (block !is ArticleBlock.Text || block.kind !in setOf(ArticleTextKind.Subtitle, ArticleTextKind.Paragraph)) continue
        if (out.isNotEmpty()) out.append(' ')
        out.append(block.body.masked())
        if (out.length > 300) break
    }
    return out.toString()
}

// La prima foto o il primo video, mai uno coperto.
internal fun Article.cardPicture(): ArticleBlock.Picture? = blocks.asSequence()
    .flatMap { if (it is ArticleBlock.Gallery) it.pictures else listOf(it) }
    .filterIsInstance<ArticleBlock.Picture>()
    .firstOrNull { !it.spoiler }

// Un sito, un'email o un telefono si aprono in un'altra app: tornando si ritrova l'articolo.
internal fun TextLink.staysOnPage(): Boolean = when (kind) {
    LinkKind.Url -> !isTelegramLink(target)
    LinkKind.Email, LinkKind.Phone -> true
    LinkKind.Mention, LinkKind.Hashtag -> false
}

private fun ArticleText.masked() = maskSpoilers(text, styles)

// La scheda dell'articolo in chat: foto, titolo, tre righe e "Leggi l'articolo".
@Composable
internal fun ArticleCard(
    article: Article,
    foreground: Color,
    secondary: Color,
    button: Color,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
) {
    val type = NtnTheme.type
    val title = remember(article) { article.cardTitle() }
    val text = remember(article) { article.cardText() }
    val picture = remember(article) { article.cardPicture() }
    Column(modifier.fillMaxWidth()) {
        if (picture != null) {
            MediaPreview(picture.kind, picture.media, files, onDownload, onClick = onOpen, fill = true)
            Spacer(Modifier.height(12.dp))
        }
        Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onOpen)) {
            if (title.isNotBlank()) {
                NtnText(title, type.title.copy(fontSize = 22.sp, lineHeight = 27.sp), color = foreground, maxLines = 3)
                Spacer(Modifier.height(4.dp))
            }
            if (text.isNotBlank()) {
                NtnText(text, type.body.copy(lineHeight = 21.sp), color = if (title.isBlank()) foreground else secondary, maxLines = 3)
            }
            Box(
                Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 48.dp).background(button, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                NtnText(tr(R.string.leggi_articolo), type.body.copy(fontWeight = FontWeight.Medium), color = foreground, maxLines = 1)
            }
        }
    }
}

// Ciò che serve ai blocchi per disegnarsi, uguale per tutti.
private class ArticleScope(
    val files: Map<Int, LocalFileState>,
    val onDownload: (Int, Int) -> Unit,
    val onLink: (TextLink) -> Unit,
    val onPicture: (ArticleBlock.Picture) -> Unit,
)

// L'articolo a tutto schermo. Se in chat ne è arrivato solo l'inizio, load chiede il resto a Telegram.
@Composable
internal fun ArticlePage(
    messageId: Long,
    article: Article,
    title: String,
    date: Int,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    load: suspend () -> Article,
    canSave: suspend (Long) -> Boolean,
    onLink: (TextLink) -> Unit,
    onBack: () -> Unit,
) {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    var loaded by remember(messageId) { mutableStateOf<Article?>(null) }
    var failed by remember(messageId) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    // Il messaggio cambia anche solo per una reazione: il resto si richiede se cambia il testo, e intanto
    // l'articolo già caricato resta dov'è.
    val beginning = remember(article) { Triple(article.blocks.size, article.cardTitle(), article.cardText()) }
    LaunchedEffect(beginning, article.complete, attempt) {
        if (article.complete) return@LaunchedEffect
        failed = false
        try {
            loaded = load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }
    var viewing by remember { mutableStateOf<OpenedMedia?>(null) }
    val scope = ArticleScope(files, onDownload, onLink) { viewing = OpenedMedia(messageId, it.kind, it.media, it.kind) }
    val full = if (article.complete) article else loaded
    val shown = full ?: article
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    BackHandler(onBack = onBack)
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            // I tocchi non passano alla chat che sta sotto.
            .pointerInput(Unit) {}
            .padding(
                start = insets.calculateLeftPadding(direction),
                end = insets.calculateRightPadding(direction),
                top = insets.calculateTopPadding(),
            ),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onBack), contentAlignment = Alignment.Center) { BackIcon() }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                NtnText(title, type.title.copy(fontSize = 22.sp, lineHeight = 28.sp), maxLines = 1)
                NtnText("${formatDay(date)}, ${formatHour(date)}", type.bodySmall.copy(fontSize = 12.sp), color = colors.textSecondary, maxLines = 1)
            }
            Spacer(Modifier.size(48.dp))
        }
        CompositionLocalProvider(LocalLayoutDirection provides if (shown.rightToLeft) LayoutDirection.Rtl else direction) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = insets.calculateBottomPadding() + 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                itemsIndexed(shown.blocks) { index, block ->
                    Box(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(top = if (index == 0) 0.dp else block.space())) { Block(block, scope) }
                }
                if (full == null) {
                    item(key = "resto") {
                        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(top = 20.dp)) {
                            NtnText(tr(if (failed) R.string.articolo_incompleto else R.string.caricamento), type.bodySmall, color = colors.textSecondary)
                            if (failed) {
                                Box(
                                    Modifier.padding(top = 12.dp).heightIn(min = 48.dp).clip(CircleShape).background(colors.raised)
                                        .clickable(role = Role.Button) { attempt++ }.padding(horizontal = 20.dp),
                                    contentAlignment = Alignment.Center,
                                ) { NtnText(tr(R.string.riprova), type.body) }
                            }
                        }
                    }
                }
            }
        }
    }
    viewing?.let { MediaViewer(it, files, onDownload, canSave = canSave, onClose = { viewing = null }) }
}

// L'articolo sopra un'altra finestra, come il box aperto dei Messaggi salvati.
@Composable
internal fun ArticleDialog(onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        val light = NtnTheme.colors.background.luminance() > 0.5f
        // Ora e batteria scure sul tema chiaro: una finestra nuova non lo eredita dall'app.
        LaunchedEffect(view, light) {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light
            }
        }
        content()
    }
}

private fun ArticleBlock.space(): Dp = if (this is ArticleBlock.Text && kind in TitleKinds) 22.dp else 12.dp

@Composable
private fun Blocks(blocks: List<ArticleBlock>, scope: ArticleScope, modifier: Modifier = Modifier) {
    Column(modifier) {
        blocks.forEachIndexed { index, block ->
            Box(Modifier.padding(top = if (index == 0) 0.dp else block.space())) { Block(block, scope) }
        }
    }
}

@Composable
private fun Block(block: ArticleBlock, scope: ArticleScope) {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    when (block) {
        is ArticleBlock.Text -> TextBlock(block, scope)
        ArticleBlock.Divider -> Box(Modifier.padding(vertical = 10.dp).fillMaxWidth().height(1.dp).background(colors.divider))
        is ArticleBlock.Quote -> Column(
            Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Blocks(block.blocks, scope)
            Caption(block.credit, scope)
        }
        is ArticleBlock.Items -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            block.items.forEach { item ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (item.checked != null) CheckMark(item.checked == true) else NtnText(item.label.ifBlank { "•" }, ReadingText())
                    Blocks(item.blocks, scope, Modifier.weight(1f))
                }
            }
        }
        is ArticleBlock.Picture -> Column {
            PictureBlock(block, scope, fill = true)
            Caption(block.caption, scope)
        }
        is ArticleBlock.Gallery -> Column {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                block.pictures.forEach { PictureBlock(it, scope, fill = false) }
            }
            Caption(block.caption, scope)
        }
        is ArticleBlock.Table -> Column {
            TableBlock(block, scope)
            Caption(block.caption, scope)
        }
        is ArticleBlock.Details -> DetailsBlock(block, scope)
        is ArticleBlock.Link -> Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .clickable(role = Role.Button) { scope.onLink(TextLink(0, 0, LinkKind.Url, block.url)) }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NtnText(block.title.ifBlank { block.url }, type.body, Modifier.weight(1f), maxLines = 3)
            ChevronIcon()
        }
        is ArticleBlock.Other -> NtnText(
            listOf(block.kind.label() ?: tr(R.string.messaggio), block.name).filter { it.isNotBlank() }.joinToString(" · "),
            type.bodySmall,
            Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun ReadingText(): TextStyle = NtnTheme.type.body.copy(lineHeight = 23.sp)

@Composable
private fun TextBlock(block: ArticleBlock.Text, scope: ArticleScope) {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    when (block.kind) {
        ArticleTextKind.Title -> Rich(block.body, type.title.copy(fontSize = 28.sp, lineHeight = 33.sp), scope, Modifier.semantics { heading() })
        ArticleTextKind.Heading -> Rich(block.body, type.title.copy(fontSize = 21.sp, lineHeight = 26.sp), scope, Modifier.semantics { heading() })
        ArticleTextKind.Subtitle -> Rich(block.body, type.body.copy(fontSize = 18.sp, lineHeight = 25.sp), scope, color = colors.textSecondary)
        ArticleTextKind.Kicker, ArticleTextKind.Footer -> Rich(block.body, type.bodySmall, scope, color = colors.textSecondary)
        ArticleTextKind.Paragraph -> Rich(block.body, ReadingText(), scope)
        ArticleTextKind.PullQuote -> Rich(block.body, type.title.copy(fontSize = 22.sp, lineHeight = 30.sp), scope, Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
        // Le righe di codice non vanno a capo: si scorre di lato.
        ArticleTextKind.Code -> Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.surface).horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) { Rich(block.body, type.bodySmall.copy(fontFamily = FontFamily.Monospace), scope) }
    }
}

@Composable
private fun Rich(body: ArticleText, style: TextStyle, scope: ArticleScope, modifier: Modifier = Modifier, color: Color = NtnTheme.colors.text) {
    var revealed by remember(body) { mutableStateOf(emptySet<Int>()) }
    BasicText(
        styledText(body.text, body.links, body.styles, color, revealed, { revealed = revealed + it }, scope.onLink),
        modifier,
        style = style.copy(color = color),
        inlineContent = customEmojiContent(body.styles, color, style.fontSize, moving = true),
    )
}

@Composable
private fun Caption(caption: ArticleText?, scope: ArticleScope) {
    if (caption == null || caption.text.isBlank()) return
    Rich(caption, NtnTheme.type.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp), scope, Modifier.padding(top = 6.dp), NtnTheme.colors.textSecondary)
}

// Una foto coperta si scopre al primo tocco, e solo dal secondo si apre.
@Composable
private fun PictureBlock(picture: ArticleBlock.Picture, scope: ArticleScope, fill: Boolean) {
    var covered by rememberSaveable(picture.media.uniqueId) { mutableStateOf(picture.spoiler) }
    Box {
        Box(if (covered) Modifier.clip(RoundedCornerShape(14.dp)).blur(48.dp) else Modifier) {
            MediaPreview(picture.kind, picture.media, scope.files, scope.onDownload, onClick = { scope.onPicture(picture) }, fill = fill)
        }
        if (covered) {
            Box(
                Modifier.matchParentSize().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) { covered = false },
                contentAlignment = Alignment.Center,
            ) {
                NtnText(
                    tr(R.string.formato_spoiler),
                    NtnTheme.type.bodySmall,
                    Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 14.dp, vertical = 8.dp),
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun CheckMark(checked: Boolean) {
    val colors = NtnTheme.colors
    val shape = RoundedCornerShape(6.dp)
    val state = tr(if (checked) R.string.casella_fatta else R.string.casella_da_fare)
    Box(
        Modifier
            .padding(top = 2.dp)
            .size(20.dp)
            .background(if (checked) colors.text else colors.textSecondary, shape)
            .clearAndSetSemantics { contentDescription = state },
        contentAlignment = Alignment.Center,
    ) {
        if (checked) CheckIcon(read = false, colors.background, Modifier.size(14.dp)) else Box(Modifier.size(16.dp).background(colors.background, RoundedCornerShape(4.dp)))
    }
}

@Composable
private fun DetailsBlock(block: ArticleBlock.Details, scope: ArticleScope) {
    var open by rememberSaveable { mutableStateOf(block.open) }
    val turn by animateFloatAsState(if (open) 270f else 90f, label = "apri")
    val state = tr(if (open) R.string.sezione_aperta else R.string.sezione_chiusa)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(NtnTheme.colors.surface)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) { open = !open }
                .semantics { stateDescription = state }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Il titolo è un pulsante: i suoi link non si aprono da qui.
            NtnText(remember(block) { block.header.masked() }, NtnTheme.type.body.copy(fontWeight = FontWeight.Medium), Modifier.weight(1f))
            ChevronIcon(modifier = Modifier.rotate(turn))
        }
        AnimatedVisibility(open) { Blocks(block.blocks, scope, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) }
    }
}

// Una casella al suo posto nella griglia, contando quelle unite.
internal data class PlacedCell(val cell: ArticleBlock.Cell, val row: Int, val column: Int, val rows: Int, val columns: Int)

internal fun placeCells(rows: List<List<ArticleBlock.Cell>>): List<PlacedCell> {
    val taken = HashSet<Pair<Int, Int>>()
    return rows.flatMapIndexed { row, cells ->
        var column = 0
        cells.map { cell ->
            while (row to column in taken) column++
            // Un numero esagerato di caselle unite non deve bloccare la pagina.
            val placed = PlacedCell(cell, row, column, cell.rows.coerceIn(1, rows.size - row), cell.columns.coerceIn(1, 40))
            for (r in row until row + placed.rows) for (c in column until column + placed.columns) taken += r to c
            column += placed.columns
            placed
        }
    }
}

// La tabella: le colonne si allargano fino a riempire la pagina, e se non ci stanno si scorre di lato.
@Composable
private fun TableBlock(table: ArticleBlock.Table, scope: ArticleScope) {
    val placed = remember(table) { placeCells(table.rows) }
    if (placed.isEmpty()) return
    val colors = NtnTheme.colors
    val style = NtnTheme.type.bodySmall
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.surface)) {
        val room = constraints.maxWidth
        Layout(
            content = {
                placed.forEach { item ->
                    val line = if (item.row > 0) Modifier.drawBehind { drawRect(colors.divider, Offset.Zero, size.copy(height = 1.dp.toPx())) } else Modifier
                    Box(line.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Rich(item.cell.body, if (item.cell.header) style.copy(fontWeight = FontWeight.SemiBold) else style, scope)
                    }
                }
            },
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) { measurables, _ ->
            val columns = IntArray(placed.maxOf { it.column + it.columns })
            val limit = 240.dp.roundToPx()
            // Prima le caselle singole, poi quelle unite aggiungono solo quel che manca.
            placed.indices.sortedBy { placed[it].columns }.forEach { index ->
                val item = placed[index]
                val wanted = measurables[index].maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(limit)
                val missing = wanted - (item.column until item.column + item.columns).sumOf { columns[it] }
                if (missing > 0) for (c in 0 until item.columns) columns[item.column + c] += missing / item.columns + if (c < missing % item.columns) 1 else 0
            }
            val spare = room - columns.sum()
            if (spare > 0) for (c in columns.indices) columns[c] += spare / columns.size + if (c < spare % columns.size) 1 else 0
            val widths = placed.map { item -> (item.column until item.column + item.columns).sumOf { columns[it] } }
            val heights = IntArray(placed.maxOf { it.row + it.rows })
            placed.indices.sortedBy { placed[it].rows }.forEach { index ->
                val item = placed[index]
                val missing = measurables[index].minIntrinsicHeight(widths[index]) - (item.row until item.row + item.rows).sumOf { heights[it] }
                if (missing > 0) heights[item.row + item.rows - 1] += missing
            }
            val cells = placed.mapIndexed { index, item ->
                measurables[index].measure(Constraints.fixed(widths[index], (item.row until item.row + item.rows).sumOf { heights[it] }))
            }
            layout(columns.sum(), heights.sum()) {
                cells.forEachIndexed { index, cell ->
                    val item = placed[index]
                    cell.placeRelative((0 until item.column).sumOf { columns[it] }, (0 until item.row).sumOf { heights[it] })
                }
            }
        }
    }
}
