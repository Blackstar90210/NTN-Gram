package it.ntngram.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import it.ntngram.app.designsystem.ClockIcon
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.StarIcon
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.Media
import it.ntngram.app.tdlib.StickerItem
import it.ntngram.app.tdlib.StickerPack
import it.ntngram.app.tdlib.Stickers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val COLUMNS = 4

// Una parte del pannello: recenti, preferiti o un pacchetto. Gli sticker dei pacchetti si caricano quando servono.
private class Section(val key: String, val title: String, val size: Int, val cover: Media?, val packId: Long, val items: List<StickerItem>?)

// Il pannello per scegliere uno sticker, al posto della barra di scrittura: metà schermo, con la chat sopra.
// Trascinandolo in alto si allarga, in basso si chiude. Resta aperto dopo l'invio.
@Composable
fun StickerPanel(
    stickers: Stickers,
    chatId: Long,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    onPick: (StickerItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NtnTheme.colors
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val screen = LocalWindowInfo.current.containerSize.height.toFloat()
    val half = screen * 0.5f
    val full = screen * 0.85f
    val height = remember(screen) { Animatable(half) }
    val settle = spring<Float>(dampingRatio = 0.9f, stiffness = 500f)

    var query by remember { mutableStateOf("") }
    var sections by remember { mutableStateOf<List<Section>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<StickerItem>?>(null) }
    val loaded = remember { mutableStateMapOf<Long, List<StickerItem>>() }
    val recentTitle = tr(R.string.recenti)
    val favoriteTitle = tr(R.string.preferiti)

    BackHandler(onBack = onDismiss)

    LaunchedEffect(Unit) {
        val recent = orNull { stickers.recent() }
        val favorites = orNull { stickers.favorites() }
        val packs = orNull { stickers.packs() }
        failed = recent == null && favorites == null && packs == null
        sections = buildList {
            if (!recent.isNullOrEmpty()) add(Section("recenti", recentTitle, recent.size, null, 0, recent))
            if (!favorites.isNullOrEmpty()) add(Section("preferiti", favoriteTitle, favorites.size, null, 0, favorites))
            packs.orEmpty().forEach { add(Section("pacchetto-${it.id}", it.title, it.size, it.cover, it.id, null)) }
        }
    }
    LaunchedEffect(query) {
        if (query.isBlank()) {
            found = null
            return@LaunchedEffect
        }
        // Mentre si scrive si aspetta un attimo, per non cercare a ogni lettera.
        delay(300)
        val result = orNull { stickers.search(query.trim(), chatId) }
        failed = result == null
        found = result.orEmpty()
    }

    fun release(velocity: Float) {
        val target = when {
            velocity > 1500f || height.value < half * 0.7f -> 0f
            velocity < -800f || height.value > (half + full) / 2 -> full
            else -> half
        }
        scope.launch {
            height.animateTo(target, settle)
            if (target == 0f) onDismiss()
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                // Con la tastiera aperta lo spazio può essere meno dell'altezza voluta.
                val wanted = height.value.roundToInt().coerceIn(0, constraints.maxHeight)
                val placeable = measurable.measure(constraints.copy(minHeight = wanted, maxHeight = wanted))
                layout(placeable.width, wanted) { placeable.place(0, 0) }
            }
            // Lo sfondo continua sotto, fino al bordo dello schermo.
            .drawBehind { drawRoundRect(colors.surface, size = Size(size.width, size.height + 400f), cornerRadius = CornerRadius(28.dp.toPx())) }
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
    ) {
        Column(
            Modifier.fillMaxWidth().draggable(
                rememberDraggableState { delta -> scope.launch { height.snapTo((height.value - delta).coerceIn(0f, full)) } },
                Orientation.Vertical,
                onDragStopped = { release(it) },
            ),
        ) {
            Handle()
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = NtnTheme.type.body.copy(color = colors.text),
                cursorBrush = SolidColor(colors.text),
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)
                    .onFocusChanged { if (it.isFocused) scope.launch { height.animateTo(full, settle) } },
                decorationBox = { field ->
                    Box(
                        Modifier.fillMaxWidth().height(48.dp).background(colors.raised, RoundedCornerShape(24.dp)).padding(horizontal = 20.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (query.isEmpty()) NtnText(tr(R.string.cerca_sticker), NtnTheme.type.body, color = colors.textSecondary, maxLines = 1)
                        field()
                    }
                },
            )
        }
        val list = sections
        val results = found
        val note = when {
            query.isNotBlank() && results == null -> null
            failed -> tr(R.string.non_riesco_a_caricare_gli_sticker)
            query.isNotBlank() -> tr(R.string.nessuno_sticker_trovato).takeIf { results!!.isEmpty() }
            list == null -> tr(R.string.carico_gli_sticker)
            list.isEmpty() -> tr(R.string.non_hai_sticker)
            else -> null
        }
        if (note != null) NtnText(note, NtnTheme.type.body, Modifier.padding(horizontal = 28.dp, vertical = 16.dp), color = colors.textSecondary)
        if (results != null) {
            LazyVerticalGrid(GridCells.Fixed(COLUMNS), Modifier.fillMaxSize(), contentPadding = GridPadding) {
                itemsIndexed(results, key = { _, item -> item.media.fileId }) { _, item -> Cell(item, files, onDownload) { onPick(item) } }
            }
        } else if (!list.isNullOrEmpty()) {
            Sections(stickers, list, loaded, files, onDownload, onPick)
        }
    }
}

private val GridPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)

// La riga dei pacchetti e la griglia: toccando un pacchetto si salta alla sua parte.
@Composable
private fun ColumnScope.Sections(
    stickers: Stickers,
    sections: List<Section>,
    loaded: MutableMap<Long, List<StickerItem>>,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    onPick: (StickerItem) -> Unit,
) {
    val colors = NtnTheme.colors
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    val tabs = rememberLazyListState()
    fun count(section: Section) = section.items?.size ?: loaded[section.packId]?.size ?: section.size

    // Dove comincia ogni parte nella griglia: il titolo più i suoi sticker.
    val starts by remember(sections) {
        derivedStateOf { sections.runningFold(0) { at, section -> at + 1 + count(section) } }
    }
    val current by remember(sections) {
        derivedStateOf { starts.indexOfLast { it <= grid.firstVisibleItemIndex }.coerceIn(0, sections.lastIndex) }
    }
    LaunchedEffect(current) { tabs.animateScrollToItem((current - 2).coerceAtLeast(0)) }

    LazyRow(
        Modifier.fillMaxWidth().padding(bottom = 8.dp),
        state = tabs,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(sections.size, key = { sections[it].key }) { index ->
            val section = sections[index]
            val selected = index == current
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    // Bianca sul tema scuro; su quello chiaro il pannello è già bianco, quindi grigia.
                    .background(if (!selected) Color.Transparent else if (colors.surface == colors.chipSelected) colors.raised else colors.chipSelected)
                    .clickable(role = Role.Tab) { scope.launch { grid.scrollToItem(starts[index]) } }
                    .semantics { contentDescription = section.title },
                contentAlignment = Alignment.Center,
            ) {
                val tint = if (selected) colors.onChipSelected else colors.idle
                when {
                    section.key == "recenti" -> ClockIcon(tint)
                    section.key == "preferiti" -> StarIcon(tint)
                    section.cover != null -> StickerView(section.cover, files, onDownload, Modifier.size(30.dp), moving = false)
                    else -> NtnText(section.title.take(1).uppercase(), NtnTheme.type.body, color = tint)
                }
            }
        }
    }
    LazyVerticalGrid(GridCells.Fixed(COLUMNS), Modifier.fillMaxWidth().weight(1f), state = grid, contentPadding = GridPadding) {
        sections.forEach { section ->
            item(key = section.key, span = { GridItemSpan(maxLineSpan) }, contentType = "titolo") {
                NtnText(
                    section.title.uppercase(),
                    NtnTheme.type.label,
                    Modifier.padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
            items(count(section), key = { "${section.key}-$it" }, contentType = { "sticker" }) { index ->
                val items = section.items ?: loaded[section.packId]
                if (items == null) {
                    // Il pacchetto è arrivato sullo schermo: solo adesso se ne chiedono gli sticker.
                    LaunchedEffect(section.packId) {
                        if (index % COLUMNS == 0 && section.packId !in loaded) orNull { stickers.pack(section.packId) }?.let { loaded[section.packId] = it.stickers }
                    }
                    Box(Modifier.aspectRatio(1f))
                } else {
                    items.getOrNull(index)?.let { item -> Cell(item, files, onDownload) { onPick(item) } }
                }
            }
        }
    }
}

@Composable
private fun Cell(item: StickerItem, files: Map<Int, LocalFileState>, onDownload: (Int, Int) -> Unit, onClick: () -> Unit) {
    val name = "Sticker " + item.emoji
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name }
            .padding(8.dp),
    ) {
        StickerView(item.media, files, onDownload, Modifier.fillMaxSize(), moving = false)
    }
}

@Composable
private fun ColumnScope.Handle() {
    Box(
        Modifier
            .align(Alignment.CenterHorizontally)
            .padding(top = 10.dp, bottom = 6.dp)
            .size(36.dp, 4.dp)
            .background(NtnTheme.colors.divider, CircleShape),
    )
}

// Il pacchetto di uno sticker toccato in chat: si vedono tutti, se ne può inviare uno o aggiungere il pacchetto.
@Composable
fun StickerPackSheet(
    stickers: Stickers,
    setId: Long,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    // null se in questa chat non si può scrivere.
    onPick: ((StickerItem) -> Unit)?,
    onDismiss: () -> Unit,
) {
    val colors = NtnTheme.colors
    val scope = rememberCoroutineScope()
    var pack by remember { mutableStateOf<StickerPack?>(null) }
    var failed by remember { mutableStateOf(false) }
    var installed by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    LaunchedEffect(setId) {
        pack = orNull { stickers.pack(setId) }
        failed = pack == null
        installed = pack?.installed == true
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier.fillMaxSize().clickable(indication = null, interactionSource = remember { MutableInteractionSource() }, onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(colors.surface)
                    // Il tocco sul foglio non lo chiude.
                    .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
                    .navigationBarsPadding(),
            ) {
                Handle()
                val shown = pack
                NtnText(
                    shown?.title ?: if (failed) tr(R.string.non_riesco_a_caricare_gli_sticker) else tr(R.string.carico_gli_sticker),
                    if (shown != null) NtnTheme.type.title.copy(fontSize = 26.sp, lineHeight = 32.sp) else NtnTheme.type.body,
                    Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 2.dp),
                    maxLines = 2,
                )
                if (shown != null) {
                    NtnText(if (shown.size == 1) tr(R.string.n1_sticker) else tr(R.string.n_sticker, shown.size), NtnTheme.type.bodySmall, Modifier.padding(horizontal = 24.dp), color = colors.textSecondary)
                    LazyVerticalGrid(GridCells.Fixed(COLUMNS), Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(max = 380.dp), contentPadding = GridPadding) {
                        itemsIndexed(shown.stickers, key = { index, _ -> index }) { _, item ->
                            Cell(item, files, onDownload) { onPick?.invoke(item) }
                        }
                    }
                    val label = when {
                        failed -> tr(R.string.non_riesco_ad_aggiungerlo)
                        installed -> tr(R.string.nei_tuoi_pacchetti)
                        else -> tr(R.string.aggiungi_ai_miei_pacchetti)
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                            .height(56.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(if (installed) colors.raised else colors.inverse)
                            .clickable(enabled = !installed && !working, role = Role.Button) {
                                working = true
                                scope.launch {
                                    failed = orNull { stickers.install(setId) } == null
                                    installed = !failed
                                    working = false
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        NtnText(label, NtnTheme.type.body.copy(fontSize = 17.sp), color = if (installed) colors.textSecondary else colors.onInverse, maxLines = 1)
                    }
                } else {
                    Box(Modifier.height(48.dp))
                }
            }
        }
    }
}

// Il risultato, o null se Telegram risponde con un errore.
private suspend fun <T> orNull(action: suspend () -> T): T? = try {
    action()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
