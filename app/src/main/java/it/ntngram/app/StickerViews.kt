package it.ntngram.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.media.MediaFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieConstants
import it.ntngram.app.tdlib.Diag
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.Media
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream

// Uno sticker: fermo (WebP), a disegni animati (TGS) o come video trasparente (WebM). Si scarica da solo, pesa poco.
// moving: gli animati si muovono (in chat); altrimenti si vede il primo fotogramma (nel pannello).
// onReady: il disegno c'è; non arriva se il file è rovinato.
@Composable
fun StickerView(media: Media, files: Map<Int, LocalFileState>, onDownload: (Int, Int) -> Unit, modifier: Modifier, moving: Boolean, onReady: () -> Unit = {}) {
    // Nel pannello, per gli sticker video basta l'anteprima di Telegram: decodificarne decine costerebbe batteria.
    val shownId = stickerFileId(media, moving)
    val previewOnly = shownId != media.fileId
    val path = files[shownId]?.path
    LaunchedEffect(shownId, path == null) {
        if (path == null) onDownload(shownId, if (moving) 16 else 1)
    }
    val side = if (moving) 512 else 256
    val still = rememberSticker(path, if (previewOnly) Media.STICKER_WEBP else media.mimeType, side)
    LaunchedEffect(still != null) { if (still != null) onReady() }
    // Con "Risparmio batteria" gli sticker restano fermi, come le GIF.
    val saver by (LocalContext.current.applicationContext as NtnGramApp).saver.on.collectAsState()
    val animate = moving && !saver && path != null
    Box(modifier) {
        when {
            animate && media.mimeType == Media.STICKER_TGS -> {
                val composition by produceState<LottieComposition?>(null, path) {
                    value = withContext(Dispatchers.Default) { runCatching { readTgs(path) }.getOrNull() }
                }
                if (composition != null) {
                    LottieAnimation(composition, Modifier.fillMaxSize(), iterations = LottieConstants.IterateForever)
                } else {
                    Still(still)
                }
            }
            animate && media.mimeType == Media.STICKER_WEBM -> WebmPlayback(path, still)
            else -> Still(still)
        }
    }
}

@Composable
private fun Still(image: ImageBitmap?) {
    if (image != null) Image(image, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
}

// Il file che serve per mostrare lo sticker: quello completo o, per un video fermo, l'anteprima.
internal fun stickerFileId(media: Media, moving: Boolean): Int =
    media.previewFileId?.takeIf { !moving && media.mimeType == Media.STICKER_WEBM } ?: media.fileId

// L'immagine ferma dello sticker, preparata fuori dal thread dell'interfaccia e tenuta in memoria.
@Composable
private fun rememberSticker(path: String?, type: String, side: Int): ImageBitmap? {
    val key = path?.let { "sticker:$it@$side" }
    val image by produceState(key?.let(bitmapCache::get), key) {
        value = key?.let(bitmapCache::get)
        if (key == null || path == null || value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                when (type) {
                    Media.STICKER_TGS -> tgsStill(path, side)
                    Media.STICKER_WEBM -> decoders.withPermit { webmStill(path) }
                    else -> BitmapFactory.decodeFile(path)?.asImageBitmap()
                }?.also { bitmapCache.put(key, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.log("Sticker non leggibile: ${e.javaClass.simpleName}")
                null
            }
        }
    }
    return image
}

// Un TGS è un'animazione Lottie compressa. Telegram accetta al massimo 64 KB compressi: oltre 8 MB aperto non è uno sticker.
private const val TGS_MAX = 8 * 1024 * 1024

private fun readTgs(path: String): LottieComposition {
    val json = ByteArrayOutputStream()
    GZIPInputStream(File(path).inputStream().buffered()).use { input ->
        val block = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(block)
            if (read < 0) break
            json.write(block, 0, read)
            if (json.size() > TGS_MAX) throw IOException("sticker troppo grande")
        }
    }
    val result = LottieCompositionFactory.fromJsonInputStreamSync(ByteArrayInputStream(json.toByteArray()), "tgs:$path")
    return result.value ?: throw IOException("sticker non valido", result.exception)
}

private fun tgsStill(path: String, side: Int): ImageBitmap {
    val drawable = LottieDrawable().apply { composition = readTgs(path) }
    drawable.setBounds(0, 0, side, side)
    drawable.progress = 0f
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    drawable.draw(Canvas(bitmap))
    return bitmap.asImageBitmap()
}

// Quanti sticker video si decodificano insieme: gli altri restano sul primo fotogramma.
private val decoders = Semaphore(2)
private val players = Semaphore(3)

private fun webmStill(path: String): ImageBitmap? = WebmPlayer(WebmSticker.read(File(path).readBytes())).use { player ->
    var image: ImageBitmap? = null
    player.next { pixels, width, height, _ -> image = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap() }
    image
}

// I due video di uno sticker WebM (immagine e trasparenza) decodificati insieme.
private class WebmPlayer(private val sticker: WebmSticker) : AutoCloseable {
    private val reader = YuvReader()
    private var colorIndex = 0
    private var alphaIndex = 0
    private val color = FrameDecoder(format()) { buffer ->
        sticker.frames.getOrNull(colorIndex++)?.let {
            buffer.put(sticker.bytes, it.start, it.size)
            it.timeUs
        }
    }
    private val alpha = if (!sticker.hasAlpha) {
        null
    } else {
        try {
            FrameDecoder(format()) { buffer ->
                sticker.frames.getOrNull(alphaIndex++)?.let {
                    buffer.put(sticker.bytes, it.alphaStart, it.alphaSize)
                    it.timeUs
                }
            }
        } catch (e: Exception) {
            color.close()
            throw e
        }
    }

    private fun format() = MediaFormat.createVideoFormat(sticker.mime, sticker.width, sticker.height).apply {
        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, sticker.frames.maxOf { maxOf(it.size, it.alphaSize) } + 64)
    }

    fun next(use: (pixels: IntArray, width: Int, height: Int, timeUs: Long) -> Unit): Boolean {
        var time = 0L
        val more = color.next { image, timeUs, format ->
            reader.read(image, format)
            time = timeUs
        }
        if (!more) return false
        alpha?.next { image, _, _ -> reader.applyAlpha(image) }
        use(reader.pixels, reader.width, reader.height, time)
        return true
    }

    fun restart() {
        colorIndex = 0
        alphaIndex = 0
        color.restart()
        alpha?.restart()
    }

    override fun close() {
        color.close()
        alpha?.close()
    }
}

// Lo sticker video in ripetizione. Si ferma con l'app in secondo piano o a schermo spento.
@Composable
private fun WebmPlayback(path: String, still: ImageBitmap?) {
    var frame by remember(path) { mutableStateOf<ImageBitmap?>(null) }
    val context = LocalContext.current
    val owner = remember(context) { context.lifecycleOwner() }
    LaunchedEffect(path) {
        val play: suspend () -> Unit = {
            players.withPermit {
                withContext(Dispatchers.Default) {
                    try {
                        WebmPlayer(WebmSticker.read(File(path).readBytes())).use { player -> loop(player) { frame = it } }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Diag.log("Sticker video non riprodotto: ${e.javaClass.simpleName}")
                    }
                }
            }
        }
        if (owner != null) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { play() } else play()
    }
    Still(frame ?: still)
}

private suspend fun loop(player: WebmPlayer, show: (ImageBitmap) -> Unit) {
    // Tre immagini a rotazione: su quella mostrata non si scrive mai.
    val bitmaps = arrayOfNulls<Bitmap>(3)
    var turn = 0
    while (currentlyActive()) {
        val start = System.nanoTime() / 1000
        var last = 0L
        var frames = 0
        while (currentlyActive()) {
            var due = 0L
            var ready: Bitmap? = null
            val more = player.next { pixels, width, height, time ->
                val bitmap = bitmaps[turn] ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmaps[turn] = it }
                bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
                turn = (turn + 1) % bitmaps.size
                ready = bitmap
                due = time
            }
            if (!more) break
            val wait = (start + due - System.nanoTime() / 1000) / 1000
            if (wait > 0) delay(wait)
            ready?.let { show(it.asImageBitmap()) }
            frames++
            last = due
        }
        // Un solo fotogramma: è un'immagine ferma, non serve ripeterla.
        if (frames < 2) return
        delay((last / (frames - 1) / 1000).coerceIn(10, 200))
        player.restart()
    }
}

private suspend fun currentlyActive() = kotlin.coroutines.coroutineContext.isActive
