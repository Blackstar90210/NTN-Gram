package it.ntngram.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.GifItem
import it.ntngram.app.tdlib.LocalFileState
import kotlinx.coroutines.delay

// Il selettore delle GIF: a schermo intero, con la ricerca in alto e le proprie GIF salvate
// finché non si scrive nulla. Toccando una GIF si invia.
@Composable
fun GifPicker(
    load: suspend (query: String) -> List<GifItem>,
    files: Map<Int, LocalFileState>,
    onDownload: (fileId: Int, priority: Int) -> Unit,
    onPick: (GifItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NtnTheme.colors
    var query by remember { mutableStateOf("") }
    var gifs by remember { mutableStateOf<List<GifItem>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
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
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FixDialogKeyboard()
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .safeDrawingPadding(),
        ) {
            Row(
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
            val list = gifs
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
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(list.orEmpty(), key = { it.key }) { gif -> GifCell(gif, files, onDownload) { onPick(gif) } }
            }
        }
    }
}

@Composable
private fun GifCell(gif: GifItem, files: Map<Int, LocalFileState>, onDownload: (Int, Int) -> Unit, onClick: () -> Unit) {
    val previewId = gif.media.previewFileId
    val preview = previewId?.let { files[it] }
    LaunchedEffect(previewId) {
        if (previewId != null && preview?.path == null) onDownload(previewId, 1)
    }
    val image = rememberImage(preview?.path, gif.media.miniThumbnail, 360)
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(NtnTheme.colors.raised)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        if (image != null) Image(image, contentDescription = "GIF", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
