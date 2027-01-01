package it.ntngram.app

import android.graphics.Bitmap
import android.graphics.Rect
import android.media.Image as VideoImage
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import it.ntngram.app.tdlib.Diag
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

// Quante GIF si muovono insieme nella griglia: una schermata piena. Il lettore delle GIF in chat (GifPlayback)
// si ferma a tre, perché usa i decodificatori del chip; qui si usa quello software, come per gli sticker video.
private val moving = Semaphore(18)

// Pochi thread: se il telefono non sta dietro si saltano fotogrammi, invece di bloccare il resto dell'app.
private val decoding = Dispatchers.Default.limitedParallelism(4)

// Al massimo circa 20 immagini al secondo: nei riquadri piccoli di più non si nota.
private const val FRAME_US = 48_000L

// Oltre questo ritardo un fotogramma si salta, ma almeno uno ogni tanto si mostra sempre.
private const val LATE_US = 80_000L
private const val STUCK_US = 250_000L

// Se un fotogramma va mostrato: due non devono essere troppo vicini, e chi è in ritardo recupera saltando.
// Tempi in microsecondi; lastShown e lastShownAt sono null finché non se n'è mostrato nessuno.
internal fun showsFrame(time: Long, now: Long, lastShown: Long?, lastShownAt: Long?): Boolean = when {
    lastShown == null || lastShownAt == null -> true
    time - lastShown < FRAME_US -> false
    now - time > LATE_US -> now - lastShownAt > STUCK_US
    else -> true
}

// Il quadrato al centro del video, l'unica parte che si vede in un riquadro della griglia. I bordi sono pari
// perché nei video il colore vale per due punti.
internal fun centerSquare(left: Int, top: Int, width: Int, height: Int): IntArray {
    val side = minOf(width, height)
    val x = left + (width - side) / 2 / 2 * 2
    val y = top + (height - side) / 2 / 2 * 2
    return intArrayOf(x, y, x + side, y + side)
}

// Una GIF che si muove in un riquadro quadrato, in ripetizione e senza audio. Si ferma quando esce dallo
// schermo, con l'app in secondo piano o a schermo spento. Finché non parte non disegna niente.
@Composable
internal fun GridGif(path: String, modifier: Modifier) {
    var frame by remember(path) { mutableStateOf<ImageBitmap?>(null) }
    val context = LocalContext.current
    val owner = remember(context) { context.lifecycleOwner() }
    LaunchedEffect(path) {
        val play: suspend () -> Unit = {
            moving.withPermit {
                withContext(decoding) {
                    try {
                        GifVideo(path).use { video -> loop(video) { frame = it } }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Diag.log("GIF della griglia non riprodotta: ${e.javaClass.simpleName}")
                    }
                }
            }
        }
        if (owner != null) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { play() } else play()
    }
    frame?.let { Image(it, contentDescription = null, modifier, contentScale = ContentScale.Crop) }
}

// Il video di una GIF, letto un fotogramma alla volta.
private class GifVideo(path: String) : AutoCloseable {
    private val extractor = MediaExtractor()
    private val decoder: FrameDecoder

    init {
        try {
            extractor.setDataSource(path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: throw IOException("nessun video")
            extractor.selectTrack(track)
            decoder = FrameDecoder(extractor.getTrackFormat(track)) { buffer ->
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) {
                    null
                } else {
                    buffer.position(size)
                    extractor.sampleTime.also { extractor.advance() }
                }
            }
        } catch (e: Exception) {
            extractor.release()
            throw e
        }
    }

    fun next(use: (VideoImage, Long, MediaFormat) -> Unit): Boolean = decoder.next(use)

    fun restart() {
        decoder.restart()
        extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
    }

    override fun close() {
        decoder.close()
        extractor.release()
    }
}

private suspend fun loop(video: GifVideo, show: (ImageBitmap) -> Unit) {
    val reader = YuvReader()
    // Tre immagini a rotazione: su quella mostrata non si scrive mai.
    val bitmaps = arrayOfNulls<Bitmap>(3)
    var turn = 0
    while (true) {
        val start = System.nanoTime() / 1000
        var first: Long? = null
        var last = 0L
        var frames = 0
        var lastShown: Long? = null
        var lastShownAt: Long? = null
        while (true) {
            coroutineContext.ensureActive()
            var ready: Bitmap? = null
            val more = video.next { image, time, format ->
                val from = first ?: time.also { first = it }
                last = time - from
                val now = System.nanoTime() / 1000 - start
                if (showsFrame(last, now, lastShown, lastShownAt)) {
                    val crop = image.cropRect
                    val (left, top, right, bottom) = centerSquare(crop.left, crop.top, crop.width(), crop.height())
                    reader.read(image, format, Rect(left, top, right, bottom))
                    val bitmap = bitmaps[turn] ?: Bitmap.createBitmap(reader.width, reader.height, Bitmap.Config.ARGB_8888).also { bitmaps[turn] = it }
                    bitmap.setPixels(reader.pixels, 0, reader.width, 0, 0, reader.width, reader.height)
                    turn = (turn + 1) % bitmaps.size
                    ready = bitmap
                }
            }
            if (!more) break
            frames++
            val picture = ready ?: continue
            val wait = (start + last - System.nanoTime() / 1000) / 1000
            if (wait > 0) delay(wait)
            show(picture.asImageBitmap())
            lastShown = last
            lastShownAt = System.nanoTime() / 1000 - start
        }
        // Un solo fotogramma: è un'immagine ferma, non serve ripeterla.
        if (frames < 2) return
        delay((last / (frames - 1) / 1000).coerceIn(10, 200))
        video.restart()
    }
}
