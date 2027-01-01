package it.ntngram.app

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.Diag
import it.ntngram.app.tdlib.GifItem
import it.ntngram.app.tdlib.LocalFileState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Fuori dalle schermate: chiudendo la chat, le GIF appena tolte si tolgono lo stesso.
private val removalScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

// Il selettore delle GIF: a schermo intero, con la ricerca in alto e le proprie GIF salvate
// finché non si scrive nulla. Le GIF sullo schermo si muovono, tranne con "Risparmio batteria". Toccandone una si invia;
// tenendo premuta una delle proprie si scelgono quelle da togliere.
@Composable
fun GifPicker(
    load: suspend (query: String) -> List<GifItem>,
    files: Map<Int, LocalFileState>,
    onDownload: (fileId: Int, priority: Int) -> Unit,
    onRemove: suspend (List<GifItem>) -> Unit,
    onPick: (GifItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NtnTheme.colors
    val app = LocalContext.current.applicationContext as NtnGramApp
    val saver by app.saver.on.collectAsState()
    // Non passa da Transfers: lì un file fermato non si scarica più da solo nemmeno in chat.
    val telegram = app.telegram
    var query by remember { mutableStateOf("") }
    var gifs by remember { mutableStateOf<List<GifItem>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val removeNow by rememberUpdatedState(onRemove)
    val removal = remember {
        GifRemoval<GifItem> { items, onFailed ->
            val remove = removeNow
            removalScope.launch {
                try {
                    remove(items)
                } catch (e: Exception) {
                    Diag.log("GIF non tolte: ${e.javaClass.simpleName}")
                    Toast.makeText(app, tr(R.string.non_riesco_a_togliere_gif), Toast.LENGTH_LONG).show()
                    onFailed()
                    reload++
                }
            }
        }
    }
    CommitGifRemoval(removal)
    LaunchedEffect(query, reload) {
        // Mentre si scrive si aspetta un attimo, per non cercare a ogni lettera.
        if (query.isNotBlank()) delay(400)
        failed = false
        gifs = try {
            load(query.trim())
        } catch (e: Exception) {
            failed = true
            emptyList()
        }
    }
    // Indietro lascia prima la selezione.
    Dialog(onDismissRequest = { if (removal.selecting) removal.clear() else onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FixDialogKeyboard()
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .safeDrawingPadding(),
        ) {
            val chosen = removal.selected.size
            if (removal.selecting) {
                SelectionHeader(if (chosen == 1) tr(R.string.gif_una) else tr(R.string.gif_n, chosen), onClose = removal::clear)
            } else Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    BackIcon()
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = NtnTheme.type.body.copy(color = colors.text),
                    cursorBrush = SolidColor(colors.text),
                    modifier = Modifier.weight(1f),
                    decorationBox = { field ->
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .background(colors.raised, RoundedCornerShape(24.dp))
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (query.isEmpty()) NtnText(tr(R.string.cerca_gif), NtnTheme.type.body, color = colors.textSecondary)
                            field()
                        }
                    },
                )
            }
            val list = gifs?.filterNot { removal.hidden(it.key) }
            val note = when {
                list == null -> tr(R.string.carico_le_gif)
                failed -> tr(R.string.non_riesco_a_caricare_le)
                list.isEmpty() && query.isBlank() -> tr(R.string.non_hai_gif_salvate_scrivi)
                list.isEmpty() -> tr(R.string.nessuna_gif_trovata)
                else -> null
            }
            if (note != null) {
                NtnText(note, NtnTheme.type.body, Modifier.padding(horizontal = 28.dp, vertical = 24.dp), color = colors.textSecondary)
            }
            val waiting = removal.waiting.size
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    // Con l'avviso in basso, scorrendo fino in fondo si raggiungono anche le ultime.
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = if (waiting > 0) 80.dp else 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(list.orEmpty(), key = { it.key }) { gif ->
                        GifCell(
                            gif, files[gif.media.previewFileId]?.path, files[gif.media.fileId]?.path, moving = !saver,
                            checked = if (removal.selecting) gif.key in removal.selected else null,
                            onDownload, onCancel = telegram::cancelDownload,
                            onToggle = if (gif.saved && query.isBlank()) ({ removal.toggle(gif.key, gif) }) else null,
                        ) { onPick(gif) }
                    }
                }
                UndoPill(
                    when (waiting) {
                        0 -> null
                        1 -> tr(R.string.gif_tolta)
                        else -> tr(R.string.gif_tolte, waiting)
                    },
                    removal::undo,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                )
            }
            if (removal.selecting) GifRemoveBar(removal::remove)
        }
    }
}

// Passato il tempo per ripensarci, uscendo dall'app o chiudendo la schermata, le GIF si tolgono davvero.
@Composable
private fun CommitGifRemoval(removal: GifRemoval<GifItem>) {
    val time = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(UNDO_MS, containsText = true, containsControls = true) ?: UNDO_MS
    val waiting = removal.waiting
    LaunchedEffect(waiting) {
        if (waiting.isNotEmpty()) {
            delay(time)
            removal.commit()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { removal.commit() }
    DisposableEffect(removal) { onDispose { removal.commit() } }
}

@Composable
internal fun GifRemoveBar(onRemove: () -> Unit, action: Modifier = Modifier) {
    val colors = NtnTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NtnText(
            tr(R.string.togli_gif_nota),
            NtnTheme.type.bodySmall.copy(textAlign = TextAlign.Center),
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            color = colors.textSecondary,
        )
        Box(action.heightIn(min = 56.dp).clip(RoundedCornerShape(28.dp)).background(colors.surface).padding(4.dp)) {
            SelectionAction(tr(R.string.togli_gif), colors.danger, enabled = true, onRemove)
        }
    }
}

// La casella su un'immagine: il fondo la fa leggere su qualunque GIF.
@Composable
internal fun GifCheck(checked: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.padding(6.dp).background(NtnTheme.colors.background.copy(alpha = 0.8f), RoundedCornerShape(8.dp)).padding(3.dp)) {
        CheckBox(checked)
    }
}

// preview e full: i percorsi dell'anteprima e della GIF intera, null finché non sono scaricate.
// checked: null fuori dalla selezione. onToggle: null se la GIF non è tra le proprie, e quindi non si può togliere.
@Composable
private fun GifCell(
    gif: GifItem,
    preview: String?,
    full: String?,
    moving: Boolean,
    checked: Boolean?,
    onDownload: (Int, Int) -> Unit,
    onCancel: (Int) -> Unit,
    onToggle: (() -> Unit)?,
    onClick: () -> Unit,
) {
    val previewId = gif.media.previewFileId
    LaunchedEffect(previewId) {
        // Prima le anteprime di tutte, poi le GIF intere.
        if (previewId != null && preview == null) onDownload(previewId, 3)
    }
    val fullId = gif.media.fileId
    val done by rememberUpdatedState(full != null)
    LaunchedEffect(fullId, moving) {
        if (!moving || done) return@LaunchedEffect
        // Scorrendo in fretta non si scarica tutto quello che passa, e quello che esce dallo schermo si ferma.
        delay(300)
        onDownload(fullId, 1)
        try {
            awaitCancellation()
        } finally {
            if (!done) onCancel(fullId)
        }
    }
    val image = rememberImage(preview, gif.media.miniThumbnail, 360)
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(NtnTheme.colors.raised)
            .then(
                if (checked != null && onToggle != null) {
                    Modifier.toggleable(value = checked, role = Role.Checkbox) { onToggle() }
                } else {
                    Modifier.combinedClickable(
                        role = Role.Button,
                        onLongClickLabel = if (onToggle != null) tr(R.string.seleziona) else null,
                        // Senza, tenere premuto un risultato della ricerca lo invierebbe.
                        onLongClick = onToggle ?: {},
                        onClick = onClick,
                    )
                },
            ),
    ) {
        if (image != null) Image(image, contentDescription = "GIF", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (moving && full != null) GridGif(full, Modifier.fillMaxSize())
        if (checked != null && onToggle != null) {
            if (checked) Box(Modifier.fillMaxSize().background(NtnTheme.colors.background.copy(alpha = 0.45f)))
            GifCheck(checked, Modifier.align(Alignment.TopEnd))
        }
    }
}
