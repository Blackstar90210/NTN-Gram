package it.ntngram.app

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import it.ntngram.app.designsystem.ForwardIcon
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SaveIcon
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.Media
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// Una foto, un video o una GIF aperti a tutto schermo. viewer dice con quale visualizzatore.
class OpenedMedia(val messageId: Long, val kind: ContentKind, val media: Media, val viewer: ContentKind)

// Il visualizzatore dei media dentro l'app, lo stesso per le chat e per la scheda della chat.
@Composable
fun MediaViewer(
    item: OpenedMedia,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    // Se la chat permette di salvare il contenuto del messaggio.
    canSave: suspend (Long) -> Boolean,
    onClose: () -> Unit,
    // Dalla scheda di una chat: porta al messaggio di origine.
    onShowMessage: (() -> Unit)? = null,
    // Solo per i video: quello che sta sopra i comandi (gli annunci di Telegram).
    layer: (@Composable BoxScope.(playing: Boolean, bottom: Dp) -> Unit)? = null,
) {
    val save: @Composable BoxScope.() -> Unit = { ViewerActions(item.messageId, item.viewer, item.media, files, canSave, onShowMessage) }
    when (item.viewer) {
        ContentKind.Video -> VideoViewer(item.media, files, onDownload, onClose, layer, save)
        ContentKind.Gif -> GifViewer(item.media, files, onDownload, onClose, save)
        else -> PhotoViewer(item.media, files, onDownload, onClose, save)
    }
}

// La GIF a tutto schermo, in ripetizione e senza audio.
@Composable
private fun GifViewer(
    media: Media,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    onClose: () -> Unit,
    save: @Composable BoxScope.() -> Unit,
) {
    val file = files[media.fileId]
    val path = file?.path
    LaunchedEffect(media.fileId) {
        if (path == null) onDownload(media.fileId, USER_DOWNLOAD)
    }
    val preview = rememberImage(media.previewFileId?.let { files[it]?.path }, media.miniThumbnail, 1024)
    var ratio by remember { mutableFloatStateOf(if (media.width > 0 && media.height > 0) media.width.toFloat() / media.height else 1f) }
    var failed by remember { mutableStateOf(false) }
    ViewerDialog(onClose) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val fitted = if (ratio >= maxWidth / maxHeight) {
                    Modifier.width(maxWidth).height(maxWidth / ratio)
                } else {
                    Modifier.height(maxHeight).width(maxHeight * ratio)
                }
                if (preview != null) androidx.compose.foundation.Image(preview, contentDescription = null, fitted)
                when {
                    path == null || failed -> {}
                    mediaType(ContentKind.File, media) == "image/gif" -> GifImage(path, Modifier.fillMaxSize()) { failed = true }
                    else -> GifPlayback(path, fitted, first = true, onRatio = { ratio = it }, onError = { failed = true })
                }
            }
            when {
                failed -> OpenElsewhere(tr(R.string.media_non_mostrato), path, media)
                path == null -> NtnText(
                    if (file?.downloading == true) "${(file.progress * 100).toInt()}%" else "…",
                    NtnTheme.type.label,
                    Modifier.align(Alignment.BottomCenter).viewerPadding().padding(24.dp),
                    color = Color.White,
                )
            }
            ViewerClose(onClose)
            save()
        }
    }
}

// Un vero file .gif (inviato come documento): lo anima Android.
@Composable
private fun GifImage(path: String, modifier: Modifier, onError: () -> Unit) {
    val drawable by produceState<Drawable?>(null, path) {
        value = withContext(Dispatchers.IO) { runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(File(path))) }.getOrNull() }
        if (value == null) onError()
    }
    AndroidView(
        factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
        modifier = modifier,
        update = { view ->
            view.setImageDrawable(drawable)
            (drawable as? AnimatedImageDrawable)?.start()
        },
    )
}

// Il formato non si riesce a mostrare qui: resta la strada di un'altra app.
@Composable
fun BoxScope.OpenElsewhere(text: String, path: String?, media: Media) {
    val context = LocalContext.current
    Column(
        Modifier.align(Alignment.Center).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NtnText(text, NtnTheme.type.body, color = Color.White)
        Spacer(Modifier.height(12.dp))
        NtnText(
            tr(R.string.aprilo_con_un_altra_app),
            NtnTheme.type.label,
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.18f))
                .clickable(role = Role.Button) { if (path != null) openFile(context, path, media.mimeType) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            color = Color.White,
        )
    }
}

// I tasti in alto a destra, di fronte alla X: "Vai al messaggio" (solo dalla scheda di una chat) e Salva, che compare
// quando il file è scaricato e la chat lo permette.
@Composable
fun BoxScope.ViewerActions(
    messageId: Long,
    kind: ContentKind,
    media: Media,
    files: Map<Int, LocalFileState>,
    canSave: suspend (Long) -> Boolean,
    onShowMessage: (() -> Unit)? = null,
) {
    val path = files[media.fileId]?.path
    val allowed by produceState(false, messageId) {
        value = false
        value = runCatching { canSave(messageId) }.getOrDefault(false)
    }
    val savable = path != null && allowed
    if (!savable && onShowMessage == null) return
    val saver = (LocalContext.current.applicationContext as NtnGramApp).mediaSaver
    val states by saver.states.collectAsState()
    val state = if (savable) states[path] else null
    val label = when (state) {
        is SaveState.Working -> if (kind == ContentKind.Gif) tr(R.string.creo_la_gif, (state.progress * 100).toInt()) else tr(R.string.salvataggio)
        SaveState.Done -> tr(R.string.salvato_2)
        SaveState.Failed -> tr(R.string.non_riesco_a_salvare)
        null -> null
    }
    Row(
        Modifier.align(Alignment.TopEnd).viewerPadding().padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (label != null) {
            NtnText(
                label,
                NtnTheme.type.bodySmall.copy(fontSize = 13.sp),
                Modifier.weight(1f, fill = false).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                color = Color.White,
                maxLines = 1,
            )
        }
        if (onShowMessage != null) {
            ViewerAction(tr(R.string.vai_al_messaggio), onClick = onShowMessage) { ForwardIcon(Color.White) }
        }
        if (savable) {
            ViewerAction(tr(R.string.salva), enabled = state == null || state == SaveState.Failed, onClick = { saver.save(path!!, kind, media) }) {
                SaveIcon(Color.White)
            }
        }
    }
}

@Composable
private fun ViewerAction(label: String, enabled: Boolean = true, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}
