package it.ntngram.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.ExifInterface
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import it.ntngram.app.designsystem.CloseIcon
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.Media
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

// Immagini già decodificate, per non rifarlo a ogni scorrimento della lista.
internal val bitmapCache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}

private fun decode(path: String, maxSide: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    val bitmap = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    // Le foto inviate come file possono essere salvate "di lato", con scritto a parte come girarle.
    // Quelle normali di Telegram no: si controlla solo a tutto schermo.
    val turn = if (maxSide >= FULL_SIDE) runCatching { ExifInterface(path).turn() }.getOrDefault(0f) else 0f
    if (turn == 0f) return bitmap.asImageBitmap()
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(turn) }, true).asImageBitmap()
}

// Il lato massimo delle foto a tutto schermo.
internal const val FULL_SIDE = 2560

private fun ExifInterface.turn(): Float = when (getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
    else -> 0f
}

// Carica l'immagine dal file scaricato, fuori dal thread dell'interfaccia.
// Finché il file non c'è, mostra l'anteprima minuscola arrivata con il messaggio.
@Composable
fun rememberImage(path: String?, mini: ByteArray?, maxSide: Int): ImageBitmap? {
    val key = path?.let { "$it@$maxSide" }
    val placeholder = remember(mini) {
        mini?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }
    val image by produceState(key?.let(bitmapCache::get), key) {
        if (key == null || path == null || value != null) return@produceState
        value = withContext(Dispatchers.IO) { decode(path, maxSide)?.also { bitmapCache.put(key, it) } }
    }
    return image ?: placeholder
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024))
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

// Proporzioni di foto e video nel fumetto, entro certi limiti, come nelle app ufficiali.
fun mediaRatio(media: Media): Float =
    if (media.width > 0 && media.height > 0) (media.width.toFloat() / media.height).coerceIn(0.6f, 1.9f) else 1f

// Altezza massima di una foto nel fumetto: le molto alte si ritagliano al centro.
private val MAX_MEDIA_HEIGHT = 420.dp

// Larghezza piena del fumetto e altezza dalle proporzioni (con tetto): l'immagine ritagliata riempie
// sempre il fumetto, senza bande ai lati.
fun Modifier.fillBubbleWidth(ratio: Float): Modifier = layout { measurable, constraints ->
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 272.dp.roundToPx()
    val height = minOf((width / ratio).toInt(), MAX_MEDIA_HEIGHT.roundToPx())
    val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(width, height))
    layout(width, height) { placeable.place(0, 0) }
}

// "3:07", oppure "1:15:03" oltre l'ora.
fun formatDuration(seconds: Int): String =
    if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)

// Foto, video o GIF nel fumetto: l'immagine occupa la larghezza del fumetto,
// con le proporzioni originali (entro certi limiti, come nelle app ufficiali).
@Composable
fun MediaPreview(
    kind: ContentKind,
    media: Media,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    onClick: () -> Unit,
    // Foto da bordo a bordo nel fumetto: senza angoli propri (li dà il fumetto), 272 dp se verticale
    // e 364 dp se orizzontale. overlay disegna qualcosa sopra l'immagine, per esempio l'ora.
    edge: Boolean = false,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    // Il tasto di download a punti sul fumetto (foto e video non ancora scaricati).
    downloadButton: Boolean = false,
    // Larghezza uguale a quella del fumetto (che la decide BubbleColumn), con ritaglio al centro.
    fill: Boolean = false,
) {
    val offerDownload = downloadButton && (kind == ContentKind.Photo || kind == ContentKind.Video)
    val image = rememberImage(previewPath(kind, media, files, offerDownload, onDownload), media.miniThumbnail, 1024)
    // Le GIF si muovono in silenzio, in ripetizione.
    val full = files[media.fileId]
    // Con "Risparmio batteria" le GIF si muovono solo dopo un tocco e non si scaricano da sole.
    val saver by (LocalContext.current.applicationContext as NtnGramApp).saver.on.collectAsState()
    var tapped by remember(media.fileId) { mutableStateOf(false) }
    val playing = kind == ContentKind.Gif && full?.path != null && (!saver || tapped)
    if (offerDownload || kind == ContentKind.Gif) AutoDownload(kind, media, full, onDownload)
    val done = full?.path != null
    val running = full?.downloading == true
    val cancel = LocalCancelDownload.current
    val blurRadius by animateDpAsState(if (offerDownload && !done) 16.dp else 0.dp, tween(250), label = "sfocatura")
    val pop by animateFloatAsState(if (done) 1f else 0.6f, spring(dampingRatio = 0.45f, stiffness = 380f), label = "play")
    val ratio = mediaRatio(media)
    Box(
        (if (fill) Modifier.fillBubbleWidth(ratio) else Modifier.width(if (edge && ratio >= 1f) 364.dp else 272.dp).aspectRatio(ratio))
            .clip(if (edge) RectangleShape else RoundedCornerShape(14.dp))
            .background(NtnTheme.colors.raised)
            .clickable(role = Role.Button) {
                if (saver && kind == ContentKind.Gif && full?.path != null && !tapped) tapped = true else onClick()
            },
    ) {
        if (image != null) {
            Image(image, contentDescription = kind.label(), Modifier.fillMaxSize().blur(blurRadius), contentScale = ContentScale.Crop)
        }
        if (playing) GifPlayback(full?.path.orEmpty(), Modifier.fillMaxSize())
        if (kind == ContentKind.Video || kind == ContentKind.Gif) {
            val label = when {
                running && offerDownload -> "${(full!!.progress * 100).toInt()} % · ${formatDuration(media.duration)}"
                running -> "${(full!!.progress * 100).toInt()}%"
                kind == ContentKind.Gif -> "GIF"
                else -> formatDuration(media.duration)
            }
            NtnText(
                label,
                NtnTheme.type.label.copy(fontSize = 11.sp, letterSpacing = 0.sp),
                Modifier
                    .align(if (offerDownload) Alignment.TopStart else Alignment.BottomStart)
                    .padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                color = Color.White,
            )
            if (!playing && offerDownload) {
                // Scaricato: il tasto sparisce e compare il play a punti con una piccola comparsa.
                if (done) {
                    Box(
                        Modifier
                            .align(Alignment.Center)
                            .graphicsLayer { scaleX = pop; scaleY = pop }
                            .size(48.dp)
                            .background(Color.White.copy(alpha = 0.92f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        DotPlay(Color.Black)
                    }
                }
            } else if (!playing) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(48.dp)
                        .background(Color.Black.copy(alpha = 0.6f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    PlayTriangle()
                }
            }
        }
        if (offerDownload) {
            AnimatedVisibility(visible = !done, modifier = Modifier.align(Alignment.Center), exit = fadeOut(tween(200))) {
                DownloadCapsule(
                    running = running || done,
                    progress = if (done) 1f else full?.progress ?: 0f,
                    size = media.size,
                    onClick = { if (running) cancel(media.fileId) else onDownload(media.fileId, USER_DOWNLOAD) },
                )
            }
        }
        overlay?.invoke(this)
    }
}

// Quante GIF si muovono insieme: oltre il tetto le altre restano sul primo fotogramma, perché ogni
// GIF in movimento tiene acceso un decodificatore video.
object GifPlayers {
    private const val MAX = 3
    private val _count = kotlinx.coroutines.flow.MutableStateFlow(0)

    // Quante GIF si muovono adesso (lo mostra Manutenzione).
    val count: kotlinx.coroutines.flow.StateFlow<Int> = _count

    @Synchronized
    fun tryAcquire(): Boolean {
        if (_count.value >= MAX) return false
        _count.value++
        return true
    }

    @Synchronized
    fun release() {
        _count.value = (_count.value - 1).coerceAtLeast(0)
    }
}

internal fun Context.lifecycleOwner(): LifecycleOwner? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is LifecycleOwner) return current
        current = current.baseContext
    }
    return null
}

// La GIF in movimento: il video della GIF in ripetizione e senza audio, su una TextureView.
// Si ferma (e libera il decodificatore) quando la schermata non è più in primo piano: app in
// background o schermo spento; riparte da sola al ritorno. Esce di scena anche con la chat.
// first: la GIF aperta a tutto schermo si muove sempre, senza contare quelle ferme dietro nella chat.
@Composable
internal fun GifPlayback(path: String, modifier: Modifier, first: Boolean = false, onRatio: (Float) -> Unit = {}, onError: () -> Unit = {}) {
    val context = LocalContext.current
    val owner = remember(context) { context.lifecycleOwner() }
    val state = remember(path) { GifState(first, onRatio, onError) }
    DisposableEffect(path, owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> state.stop()
                Lifecycle.Event.ON_START -> state.start(path)
                else -> {}
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose {
            owner?.lifecycle?.removeObserver(observer)
            state.stop()
        }
    }
    AndroidView(
        modifier = modifier,
        factory = { viewContext ->
            TextureView(viewContext).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        state.texture = texture
                        if (owner == null || owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) state.start(path)
                    }

                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {}

                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                        state.stop()
                        state.texture = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {}
                }
            }
        },
    )
}

// Il lettore di una GIF e il suo schermo; tiene il conto delle GIF in movimento.
private class GifState(private val first: Boolean, private val onRatio: (Float) -> Unit, private val onError: () -> Unit) {
    var texture: SurfaceTexture? = null
    private var player: MediaPlayer? = null
    private var counted = false

    @Synchronized
    fun start(path: String) {
        val surface = texture ?: return
        if (player != null || (!first && !GifPlayers.tryAcquire())) return
        counted = !first
        val created = MediaPlayer()
        try {
            created.setDataSource(path)
            created.setSurface(Surface(surface))
            created.isLooping = true
            created.setVolume(0f, 0f)
            created.setOnPreparedListener { it.start() }
            created.setOnVideoSizeChangedListener { _, w, h -> if (w > 0 && h > 0) onRatio(w.toFloat() / h) }
            created.setOnErrorListener { _, _, _ ->
                onError()
                true
            }
            created.prepareAsync()
            player = created
        } catch (e: Exception) {
            created.release()
            uncount()
            onError()
        }
    }

    @Synchronized
    fun stop() {
        player?.release()
        player = null
        uncount()
    }

    private fun uncount() {
        if (counted) {
            counted = false
            GifPlayers.release()
        }
    }
}

@Composable
private fun PlayTriangle() {
    androidx.compose.foundation.Canvas(Modifier.size(16.dp)) {
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.2f, 0f)
            lineTo(size.width, size.height / 2)
            lineTo(size.width * 0.2f, size.height)
            close()
        }
        drawPath(path, Color.White)
    }
}

// Un documento nel fumetto: estensione nel quadrato, nome, peso e stato.
@Composable
fun FileRow(media: Media, files: Map<Int, LocalFileState>, mine: Boolean, onDownload: (Int, Int) -> Unit, onClick: () -> Unit) {
    val colors = NtnTheme.colors
    val file = files[media.fileId]
    val cancel = LocalCancelDownload.current
    val secondary = if (mine) colors.onInverseSecondary else colors.textSecondary
    val extension = media.fileName.substringAfterLast('.', "").take(4).uppercase().ifEmpty { "FILE" }
    val done = file?.path != null
    val running = file?.downloading == true
    val status = when {
        done -> tr(R.string.tocca_per_aprire, formatSize(media.size))
        running -> "${(file!!.progress * 100).toInt()} % · ${formatSize(file.downloadedSize)} / ${formatSize(media.size)}"
        else -> "$extension · ${formatSize(media.size)}"
    }
    Row(
        Modifier
            .widthIn(max = 272.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (done) {
            Box(
                Modifier
                    .size(48.dp)
                    .background(if (mine) colors.onInverseSecondary.copy(alpha = 0.25f) else colors.quote, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                NtnText(extension, NtnTheme.type.label.copy(fontSize = 11.sp, letterSpacing = 0.sp), color = if (mine) colors.onInverse else colors.text)
            }
        } else {
            DownloadCircle(
                running = running,
                progress = file?.progress ?: 0f,
                circle = if (mine) colors.onInverse else colors.text,
                dots = if (mine) colors.inverse else colors.surface,
                onClick = { if (running) cancel(media.fileId) else onDownload(media.fileId, USER_DOWNLOAD) },
            )
        }
        Spacer(Modifier.width(12.dp))
        Column {
            NtnText(media.fileName.ifEmpty { "File" }, NtnTheme.type.body, color = if (mine) colors.onInverse else colors.text, maxLines = 1)
            NtnText(status, NtnTheme.type.bodySmall.copy(fontSize = 12.sp), color = secondary, maxLines = 1)
        }
    }
}

internal fun readableImage(path: String): Boolean =
    BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(path, it) }.outWidth > 0

// Foto a tutto schermo su nero, con zoom a due dita. Si chiude con la X o con il gesto indietro.
@Composable
fun PhotoViewer(
    media: Media,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    onClose: () -> Unit,
    save: @Composable BoxScope.() -> Unit,
) {
    val path = files[media.fileId]?.path
    // Un file immagine può avere un formato che Android non legge.
    val unreadable by produceState(false, path) {
        value = path != null && withContext(Dispatchers.IO) { !readableImage(path) }
    }
    ViewerDialog(onClose) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            PhotoPage(media, files, onDownload)
            if (unreadable) OpenElsewhere(tr(R.string.media_non_mostrato), path, media)
            ViewerClose(onClose)
            save()
        }
    }
}

// La X rotonda in alto a sinistra dei visualizzatori.
@Composable
fun ViewerClose(onClose: () -> Unit) {
    Box(
        Modifier
            .viewerPadding()
            .padding(12.dp)
            .size(48.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(role = Role.Button, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        CloseIcon(Color.White)
    }
}

// Una foto a tutto schermo con lo zoom; onZoomed dice se è ingrandita (nella galleria, allora, non si scorre).
@Composable
fun BoxScope.PhotoPage(media: Media, files: Map<Int, LocalFileState>, onDownload: (Int, Int) -> Unit, onZoomed: (Boolean) -> Unit = {}) {
    val full = files[media.fileId]
    LaunchedEffect(media.fileId) {
        if (full?.path == null) onDownload(media.fileId, USER_DOWNLOAD)
    }
    val previewPath = media.previewFileId?.let { files[it]?.path }
    val image = rememberImage(full?.path ?: previewPath, media.miniThumbnail, FULL_SIDE)
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transform = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        offset = if (scale == 1f) Offset.Zero else offset + pan
        onZoomed(scale > 1f)
    }
    if (image != null) {
        Image(
            image,
            contentDescription = null,
            Modifier
                .fillMaxSize()
                .transformable(transform, canPan = { scale > 1f })
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            contentScale = ContentScale.Fit,
        )
    }
    if (full?.downloading == true) {
        NtnText(
            "${(full.progress * 100).toInt()}%",
            NtnTheme.type.label,
            Modifier
                .align(Alignment.BottomCenter)
                .viewerPadding()
                .padding(24.dp),
            color = Color.White,
        )
    }
}

// Apre i documenti scaricati con l'app adatta del telefono (foto, video e GIF si aprono in MediaViewer.kt).
// Un APK non si apre subito: prima l'avviso di ApkInstall.kt.
fun openFile(context: Context, path: String, mimeType: String): Boolean {
    if (isApk(path, mimeType)) {
        ApkRequest.ask(path)
        return true
    }
    return viewFile(context, path, mimeType)
}

fun viewFile(context: Context, path: String, mimeType: String): Boolean {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(path))
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, mimeType.ifEmpty { "*/*" })
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}
