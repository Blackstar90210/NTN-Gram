package it.ntngram.app

import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import it.ntngram.app.tdlib.StyledText
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTextField
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SendIcon
import it.ntngram.app.designsystem.SwitchRow
import it.ntngram.app.tdlib.SEND_NORMAL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import it.ntngram.app.designsystem.Doto

// Un file scelto dall'utente e non ancora inviato. document = si invia come documento, senza ricompressione.
class OutgoingFile(val uri: Uri, val document: Boolean)

// Quanti elementi stanno in un album di Telegram.
const val ALBUM_MAX = 10

// Anteprima prima dell'invio. Foto e video: immagine grande, striscia di miniature con il +,
// «Come album / Una per una», «Qualità originale», didascalia. Documenti: elenco con la X a punti, «Aggiungi un file»,
// nota e didascalia. `items` è la lista che sta nella chat: l'anteprima ne toglie gli elementi e ci si aggiungono i nuovi.
@Composable
fun SendPreview(
    items: androidx.compose.runtime.snapshots.SnapshotStateList<OutgoingFile>,
    initialCaption: StyledText,
    // Se in questa chat si possono inviare foto e video che si autodistruggono.
    canTime: Boolean,
    onClose: () -> Unit,
    onAdd: () -> Unit,
    onSend: (items: List<OutgoingFile>, caption: StyledText, asAlbum: Boolean, original: Boolean, timer: Int) -> Unit,
) {
    val colors = NtnTheme.colors
    val caption = remember { MessageField(initialCaption) }
    var asAlbum by remember { mutableStateOf(true) }
    var original by remember { mutableStateOf(false) }
    var timer by remember { mutableStateOf(SEND_NORMAL) }
    var current by remember { mutableStateOf(0) }
    val documents = items.firstOrNull()?.document == true
    val context = LocalContext.current
    val picked = items.toList()
    val types by produceState(emptyMap<Uri, String>(), picked) {
        value = withContext(Dispatchers.IO) { picked.associate { it.uri to context.contentResolver.getType(it.uri).orEmpty() } }
    }
    // Un tipo non ancora letto passa: se fosse una GIF la ferma sendFiles.
    val timeable = canTime && !documents && picked.all { item -> types[item.uri]?.let(::canExpire) != false }
    // Aggiunta una GIF, il timer si toglie dicendolo: sparire in silenzio farebbe inviare foto che restano.
    LaunchedEffect(timeable) {
        if (!timeable && timer != SEND_NORMAL) {
            timer = SEND_NORMAL
            Toast.makeText(context, tr(R.string.timer_tolto), Toast.LENGTH_LONG).show()
        }
    }
    val timed = timer != SEND_NORMAL
    val index = current.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        FixDialogKeyboard()
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .safeDrawingPadding()
                .imePadding(),
        ) {
            val one = items.size == 1
            val title = when {
                documents -> if (one) tr(R.string.n1_file) else tr(R.string.n_file, items.size)
                else -> if (one) tr(R.string.n1_foto) else tr(R.string.n_foto, items.size)
            }
            PreviewHeader(title, timerSummary(timer, items.size), timed, onClose)
            if (documents) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Spacer(Modifier.height(6.dp))
                    items.forEachIndexed { i, item -> FileLine(item, i, items.lastIndex) { items.remove(item) } }
                    if (items.size < ALBUM_MAX) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp)
                                .clip(RoundedCornerShape(4.dp, 4.dp, 16.dp, 16.dp))
                                .background(colors.surface)
                                .clickable(role = Role.Button, onClick = onAdd)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { DotPlus(colors.text, arm = 1) }
                            Spacer(Modifier.width(12.dp))
                            NtnText(tr(R.string.aggiungi_un_file), NtnTheme.type.body)
                        }
                    }
                    NtnText(
                        tr(R.string.si_inviano_come_documenti),
                        NtnTheme.type.bodySmall,
                        Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        color = colors.textSecondary,
                    )
                }
            } else {
                Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    items.getOrNull(index)?.let { item ->
                        PickedPreview(item)
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .clickable(role = Role.Button) { items.remove(item) }
                                .semantics { contentDescription = tr(R.string.togli_dall_invio) },
                            contentAlignment = Alignment.Center,
                        ) { DotCross(Color.White) }
                    }
                }
                LazyRow(
                    Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(items, key = { _, it -> it.uri.toString() }) { i, item ->
                        Box(
                            Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.raised)
                                .then(if (i == index) Modifier.border(2.dp, colors.text, RoundedCornerShape(10.dp)) else Modifier)
                                .clickable(role = Role.Button) { current = i },
                        ) { PickedThumb(item, 160) }
                    }
                    if (items.size < ALBUM_MAX) {
                        item {
                            Box(
                                Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(colors.raised)
                                    .clickable(role = Role.Button, onClick = onAdd)
                                    .semantics { contentDescription = tr(R.string.aggiungi) },
                                contentAlignment = Alignment.Center,
                            ) { DotPlus(colors.text, arm = 1) }
                        }
                    }
                }
                if (items.size > 1) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf(true to tr(R.string.come_album), false to tr(R.string.una_per_una)).forEachIndexed { i, (value, label) ->
                            val on = (asAlbum && !timed) == value
                            Box(
                                Modifier
                                    .weight(1f)
                                    .alpha(if (timed && value) 0.45f else 1f)
                                    .height(48.dp)
                                    .clip(if (i == 0) RoundedCornerShape(24.dp, 4.dp, 4.dp, 24.dp) else RoundedCornerShape(4.dp, 24.dp, 24.dp, 4.dp))
                                    .background(if (on) colors.chipSelected else colors.surface)
                                    .clickable(enabled = !timed, role = Role.RadioButton) { asAlbum = value },
                                contentAlignment = Alignment.Center,
                            ) {
                                NtnText(label, NtnTheme.type.body.copy(fontSize = 15.sp), color = if (on) colors.onChipSelected else colors.textSecondary)
                            }
                        }
                    }
                }
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    SwitchRow(
                        label = tr(R.string.qualita_originale),
                        checked = original,
                        onCheckedChange = { original = it },
                        subtitle = tr(if (timed) R.string.non_disponibile_con_il_timer else R.string.come_file_senza_compressione),
                        enabled = !timed,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val showTimer = timeable && !original
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    CaptionField(caption, endPadding = if (showTimer) 60.dp else 24.dp)
                    if (showTimer) TimerButton(timer) { timer = it }
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(colors.inverse)
                        .clickable(role = Role.Button) {
                            if (items.isNotEmpty()) onSend(items.toList(), caption.styled, asAlbum && !timed, original && !documents && !timed, timer)
                        }
                        .semantics { contentDescription = tr(R.string.invia) },
                    contentAlignment = Alignment.Center,
                ) { SendIcon(colors.onInverse) }
            }
        }
    }
}

// Testa dell'anteprima: freccia indietro, titolo («3 foto», «3 file») e sotto «Anteprima», o cosa farà il timer.
@Composable
private fun PreviewHeader(title: String, subtitle: String, strong: Boolean, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClose),
            contentAlignment = Alignment.Center,
        ) { BackIcon() }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            NtnText(title, NtnTheme.type.title.copy(fontSize = 20.sp, lineHeight = 26.sp), maxLines = 1)
            NtnText(
                subtitle,
                NtnTheme.type.bodySmall.copy(fontSize = 12.sp, fontWeight = if (strong) FontWeight.SemiBold else null),
                color = if (strong) NtnTheme.colors.text else NtnTheme.colors.textSecondary,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(48.dp))
    }
}

// Una riga dell'elenco dei file: tipo, nome, tipo · peso e la X a punti per toglierlo.
@Composable
internal fun FileLine(item: OutgoingFile, index: Int, last: Int, onRemove: () -> Unit) {
    val context = LocalContext.current
    val colors = NtnTheme.colors
    val meta by produceState<Pair<String, Long>?>(null, item.uri) { value = withContext(Dispatchers.IO) { fileInfo(context, item.uri) } }
    val name = meta?.first.orEmpty()
    val extension = name.substringAfterLast('.', "").take(4).uppercase().ifEmpty { "FILE" }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(if (index == 0) 16.dp else 4.dp, if (index == 0) 16.dp else 4.dp, 4.dp, 4.dp))
            .background(colors.surface)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(colors.raised), contentAlignment = Alignment.Center) {
            NtnText(extension, NtnTheme.type.label.copy(fontFamily = Doto, fontSize = 13.sp, letterSpacing = 0.sp), maxLines = 1)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            NtnText(name.ifEmpty { "File" }, NtnTheme.type.body, maxLines = 1)
            NtnText(
                extension + (meta?.second?.takeIf { it > 0 }?.let { " · " + formatSize(it) } ?: ""),
                NtnTheme.type.bodySmall.copy(fontSize = 12.sp),
                color = colors.textSecondary,
                maxLines = 1,
            )
        }
        Box(
            Modifier
                .size(56.dp)
                .clickable(role = Role.Button, onClick = onRemove)
                .semantics { contentDescription = tr(R.string.togli_dall_invio) },
            contentAlignment = Alignment.Center,
        ) { DotCross(colors.text) }
    }
}

@Composable
internal fun PickedThumb(item: OutgoingFile, maxSide: Int) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, item.uri) {
        value = if (item.document) null else withContext(Dispatchers.IO) { loadThumbnail(context, item.uri, maxSide) }
    }
    image?.let { Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

// La foto grande (o il primo fotogramma del video), con angoli da 20 dp.
@Composable
private fun PickedPreview(item: OutgoingFile) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, item.uri) {
        value = withContext(Dispatchers.IO) { loadThumbnail(context, item.uri, 1600) }
    }
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(NtnTheme.colors.surface)) {
        image?.let { Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

// Nome e peso del file scelto, senza copiarlo.
private fun fileInfo(context: Context, uri: Uri): Pair<String, Long>? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0).orEmpty() to (if (cursor.isNull(1)) 0L else cursor.getLong(1)) else null
    }

// Miniatura di una foto o del primo fotogramma di un video. Va chiamata fuori dal thread dell'interfaccia.
private fun loadThumbnail(context: Context, uri: Uri, maxSide: Int): ImageBitmap? = runCatching {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri).orEmpty()
    if (mime.startsWith("video/")) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.getFrameAtTime(0)?.asImageBitmap()
        } finally {
            retriever.release()
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }?.asImageBitmap()
    }
}.getOrNull()

// Il campo della didascalia, uguale agli altri ma con la formattazione.
@Composable
private fun CaptionField(field: MessageField, endPadding: Dp) {
    val colors = NtnTheme.colors
    val style = NtnTheme.type.body
    FormatMenu(field.state) { menu -> BasicTextField(
        state = field.state,
        modifier = menu.fillMaxWidth(),
        inputTransformation = ReplacedFormat,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = style.copy(color = colors.text),
        cursorBrush = SolidColor(colors.text),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        decorator = TextFieldDecorator { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(colors.raised, RoundedCornerShape(28.dp))
                    .padding(start = 24.dp, end = endPadding),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (field.state.text.isEmpty()) NtnText(tr(R.string.aggiungi_didascalia), style, color = colors.textSecondary, maxLines = 1)
                inner()
            }
        },
    ) }
}
