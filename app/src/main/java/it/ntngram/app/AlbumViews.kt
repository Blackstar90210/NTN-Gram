package it.ntngram.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.Media
import it.ntngram.app.tdlib.MessageItem
import it.ntngram.app.tdlib.SharedMedia

// Da quante foto e video nello stesso album si disegna la galleria nel fumetto:
// 2 affiancate, 3 una grande più due, 4 o più in griglia 2 × 2.
const val ALBUM_MIN = 2

// Un album già raggruppato: i messaggi dal più vecchio al più recente.
class AlbumGroup(val members: List<MessageItem>) {
    val oldest: MessageItem get() = members.first()
    val newest: MessageItem get() = members.last()
    // Il messaggio che porta la didascalia, o il primo se nessuno ne ha: è quello a cui si riferiscono
    // risposta, reazioni, modifica ed eliminazione.
    val main: MessageItem get() = members.firstOrNull { it.text.isNotBlank() } ?: oldest
}

// Raggruppa i messaggi consecutivi con lo stesso numero di album (foto e video). La lista è dal più
// recente al più vecchio; il risultato lega ogni messaggio all'album a cui appartiene.
fun groupAlbums(messages: List<MessageItem>): Map<Long, AlbumGroup> {
    val result = HashMap<Long, AlbumGroup>()
    var i = 0
    while (i < messages.size) {
        val first = messages[i]
        if (first.albumId == 0L || first.media == null || (first.kind != ContentKind.Photo && first.kind != ContentKind.Video)) {
            i++
            continue
        }
        var j = i
        while (j + 1 < messages.size && messages[j + 1].albumId == first.albumId && messages[j + 1].media != null) j++
        val members = messages.subList(i, j + 1).reversed()
        if (members.size >= ALBUM_MIN) {
            val group = AlbumGroup(members)
            members.forEach { result[it.id] = group }
        }
        i = j + 1
    }
    return result
}

// La galleria nel fumetto, con 2 dp tra le celle: 2 foto affiancate e quadrate, 3 foto una grande a sinistra e due
// a destra, 4 o più in griglia 2 × 2. Con più di 4 elementi la quarta cella è velata e porta il + a punti
// con quanti ne mancano, in Doto. Il tocco su una cella apre il visualizzatore a quel punto.
@Composable
fun AlbumGrid(
    members: List<MessageItem>,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    onOpen: (Int) -> Unit,
    edge: Boolean,
    modifier: Modifier = Modifier,
) {
    val shown = members.take(4)
    val hidden = members.size - shown.size
    val gap = 2.dp
    fun cell(index: Int, m: Modifier) = @Composable {
        AlbumCell(shown[index], files, onDownload, hidden = if (hidden > 0 && index == 3) hidden else 0, m.clickable(role = Role.Button) { onOpen(index) })
    }
    Row(
        modifier
            .fillBubbleCells(shown.size)
            .clip(if (edge) RectangleShape else RoundedCornerShape(14.dp)),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        when (shown.size) {
            2 -> {
                cell(0, Modifier.weight(1f).fillMaxSize())()
                cell(1, Modifier.weight(1f).fillMaxSize())()
            }
            3 -> {
                cell(0, Modifier.weight(1f).fillMaxSize())()
                Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    cell(1, Modifier.weight(1f).fillMaxWidth())()
                    cell(2, Modifier.weight(1f).fillMaxWidth())()
                }
            }
            else -> {
                Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    cell(0, Modifier.weight(1f).fillMaxWidth())()
                    cell(2, Modifier.weight(1f).fillMaxWidth())()
                }
                Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    cell(1, Modifier.weight(1f).fillMaxWidth())()
                    cell(3, Modifier.weight(1f).fillMaxWidth())()
                }
            }
        }
    }
}

// Altezza della griglia dal numero di foto: celle larghe metà fumetto; quadrate con 2 foto, un po' più larghe
// che alte (177 × 150) con 3 e con 4 o più.
private fun Modifier.fillBubbleCells(count: Int): Modifier = layout { measurable, constraints ->
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 272.dp.roundToPx()
    val gap = 2.dp.roundToPx()
    val cellWidth = (width - gap) / 2
    val height = if (count == 2) cellWidth else (cellWidth * 0.85f).toInt() * 2 + gap
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) { placeable.place(0, 0) }
}

// hidden > 0: è la quarta cella di un album più lungo, velata, con il + e quante foto restano.
@Composable
internal fun AlbumCell(item: MessageItem, files: Map<Int, LocalFileState>, onDownload: (Int, Int) -> Unit, hidden: Int, modifier: Modifier) {
    val media = item.media ?: return
    AutoDownload(item.kind, media, files[media.fileId], onDownload)
    val image = rememberImage(previewPath(item.kind, media, files, true, onDownload), media.miniThumbnail, 640)
    Box(modifier.background(NtnTheme.colors.raised)) {
        if (image != null) Image(image, contentDescription = item.kind.label(), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (item.kind == ContentKind.Video && hidden == 0) {
            NtnText(
                formatDuration(media.duration),
                NtnTheme.type.label.copy(fontSize = 11.sp, letterSpacing = 0.sp),
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                color = Color.White,
            )
        }
        if (hidden > 0) {
            Row(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DotPlus(Color.White)
                NtnText(hidden.toString(), NtnTheme.type.number.copy(fontSize = 38.sp, lineHeight = 38.sp), color = Color.White, maxLines = 1)
            }
        }
    }
}

// Foto e video di un album nella forma che serve alla galleria.
fun List<MessageItem>.toShared(): List<SharedMedia> = mapNotNull { item -> item.media?.let { SharedMedia(item.id, item.kind, it) } }

// Oltre questo numero i punti in basso non starebbero nello schermo: resta solo "3 di 120".
private const val MAX_DOTS = 10

// Galleria a tutto schermo: si scorre tra foto e video di un album o della scheda. Il video parte dentro la
// sua pagina, così si continua a scorrere; cambiando pagina si ferma. total: quanti sono in tutto, se se ne stanno
// ancora caricando; onNearEnd li chiede.
@Composable
fun AlbumViewer(
    members: List<SharedMedia>,
    start: Int,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    canSave: suspend (Long) -> Boolean,
    onClose: () -> Unit,
    total: Int = members.size,
    onNearEnd: suspend () -> Unit = {},
    // Dalla scheda di una chat: porta al messaggio di origine.
    onShowMessage: ((SharedMedia) -> Unit)? = null,
    // Sopra il video in riproduzione: gli annunci di Telegram.
    videoLayer: (@Composable BoxScope.(item: SharedMedia, playing: Boolean, bottom: Dp, close: () -> Unit) -> Unit)? = null,
) {
    val pager = rememberPagerState(initialPage = start.coerceIn(0, members.lastIndex)) { members.size }
    var zoomed by remember { mutableStateOf(false) }
    // Il messaggio del video avviato.
    var watching by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(pager.currentPage) {
        if (members[pager.currentPage].messageId != watching) watching = null
    }
    LaunchedEffect(pager.currentPage, members.size) {
        if (pager.currentPage >= members.size - 5) onNearEnd()
    }
    // Indietro ferma prima il video e poi chiude la galleria.
    ViewerDialog(onClose = { if (watching != null) watching = null else onClose() }) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed) { page ->
                val item = members[page]
                val media = item.media
                Box(Modifier.fillMaxSize()) {
                    if (item.kind == ContentKind.Video && item.messageId == watching) {
                        val close = { watching = null }
                        VideoScreen(
                            media,
                            files,
                            onDownload,
                            onClose = close,
                            layer = videoLayer?.let { layer -> { playing, bottom -> layer(item, playing, bottom, close) } },
                            save = { ViewerActions(item.messageId, item.kind, media, files, canSave, onShowMessage?.let { show -> { show(item) } }) },
                        )
                    } else if (item.kind == ContentKind.Video) {
                        val previewPath = media.previewFileId?.let { files[it]?.path }
                        LaunchedEffect(media.previewFileId) {
                            media.previewFileId?.let { if (previewPath == null) onDownload(it, 16) }
                        }
                        val image = rememberImage(previewPath, media.miniThumbnail, 1600)
                        if (image != null) Image(image, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        Box(
                            Modifier
                                .align(Alignment.Center)
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.92f))
                                .clickable(role = Role.Button) { watching = item.messageId },
                            contentAlignment = Alignment.Center,
                        ) {
                            DotPlay(Color.Black)
                        }
                    } else {
                        PhotoPage(media, files, onDownload, onZoomed = { if (pager.currentPage == page) zoomed = it })
                    }
                }
            }
            // Il video ha già i suoi comandi, che si nascondono da soli.
            if (watching != null) return@Box
            ViewerClose(onClose)
            members[pager.currentPage].let { shown ->
                ViewerActions(shown.messageId, shown.kind, shown.media, files, canSave, onShowMessage?.let { show -> { show(shown) } })
            }
            NtnText(
                tr(R.string.n_di_m, pager.currentPage + 1, total),
                NtnTheme.type.label,
                Modifier
                    .align(Alignment.TopCenter)
                    .viewerPadding()
                    .padding(top = 24.dp),
                color = Color.White,
            )
            // Un punto per foto: acceso quello della foto aperta.
            if (total <= MAX_DOTS) Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .viewerPadding()
                    .padding(24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                members.indices.forEach { i ->
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (i == pager.currentPage) Color.White else Color.White.copy(alpha = 0.35f)),
                    )
                }
            }
        }
    }
}
