package it.ntngram.app

import android.graphics.Rect
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.SystemClock
import java.io.IOException
import java.nio.ByteBuffer

// Decodifica un video un fotogramma alla volta, per gli usi in cui servono le immagini e non uno schermo:
// gli sticker animati con lo sfondo trasparente, le GIF della griglia e la conversione in GIF.
// read mette nel buffer il prossimo pezzo compresso e ne dà il tempo in microsecondi, o null alla fine.
class FrameDecoder(format: MediaFormat, private val read: (ByteBuffer) -> Long?) : AutoCloseable {
    private val codec: MediaCodec
    private val info = MediaCodec.BufferInfo()
    private var inputDone = false
    private var outputDone = false

    init {
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: throw IOException("formato senza tipo")
        // Per i video piccoli il decodificatore software di Android basta, e lascia liberi quelli del chip.
        // Quelli del chip, poi, non sempre sanno dare le immagini senza uno schermo su cui disegnarle.
        codec = SOFTWARE[mime]?.let { runCatching { MediaCodec.createByCodecName(it) }.getOrNull() } ?: MediaCodec.createDecoderByType(mime)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
        } catch (e: Exception) {
            codec.release()
            throw e
        }
    }

    // Passa a use il prossimo fotogramma con il suo tempo; false quando il video è finito.
    fun next(use: (image: Image, timeUs: Long, format: MediaFormat) -> Unit): Boolean {
        val limit = SystemClock.elapsedRealtime() + 5_000
        while (!outputDone) {
            if (!inputDone) {
                val input = codec.dequeueInputBuffer(0)
                if (input >= 0) {
                    val buffer = codec.getInputBuffer(input) ?: throw IOException("buffer mancante")
                    buffer.clear()
                    val time = read(buffer)
                    if (time == null) {
                        inputDone = true
                        codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        codec.queueInputBuffer(input, 0, buffer.position(), time, 0)
                    }
                }
            }
            val output = codec.dequeueOutputBuffer(info, 4_000)
            if (output < 0) {
                if (SystemClock.elapsedRealtime() > limit) throw IOException("il decodificatore non risponde")
                continue
            }
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            val image = if (info.size > 0) codec.getOutputImage(output) else null
            try {
                if (image != null) {
                    use(image, info.presentationTimeUs, codec.outputFormat)
                    return true
                }
            } finally {
                image?.close()
                codec.releaseOutputBuffer(output, false)
            }
        }
        return false
    }

    // Per ricominciare il video da capo senza creare un altro decodificatore.
    fun restart() {
        codec.flush()
        inputDone = false
        outputDone = false
    }

    override fun close() {
        runCatching { codec.stop() }
        codec.release()
    }

    private companion object {
        val SOFTWARE = mapOf(
            "video/avc" to "c2.android.avc.decoder",
            "video/hevc" to "c2.android.hevc.decoder",
            "video/x-vnd.on2.vp9" to "c2.android.vp9.decoder",
            "video/x-vnd.on2.vp8" to "c2.android.vp8.decoder",
        )
    }
}

// Da YUV (come escono i video) ai colori dello schermo. Tiene i suoi spazi di memoria tra un fotogramma e l'altro.
class YuvReader {
    var width = 0
        private set
    var height = 0
        private set
    var pixels = IntArray(0)
        private set
    private var y = ByteArray(0)
    private var u = ByteArray(0)
    private var v = ByteArray(0)

    // crop: la parte dell'immagine che serve, con angolo in alto a sinistra pari.
    fun read(image: Image, format: MediaFormat, crop: Rect = image.cropRect) {
        width = crop.width()
        height = crop.height()
        if (pixels.size != width * height) pixels = IntArray(width * height)
        val planes = image.planes
        val halfWidth = (width + 1) / 2
        val halfHeight = (height + 1) / 2
        y = planes[0].copy(y, crop.left, crop.top, width, height)
        u = planes[1].copy(u, crop.left / 2, crop.top / 2, halfWidth, halfHeight)
        v = planes[2].copy(v, crop.left / 2, crop.top / 2, halfWidth, halfHeight)

        val full = format.number(MediaFormat.KEY_COLOR_RANGE) == MediaFormat.COLOR_RANGE_FULL
        val hd = when (format.number(MediaFormat.KEY_COLOR_STANDARD)) {
            MediaFormat.COLOR_STANDARD_BT709 -> true
            MediaFormat.COLOR_STANDARD_BT601_PAL, MediaFormat.COLOR_STANDARD_BT601_NTSC -> false
            else -> height >= 720
        }
        // Coefficienti moltiplicati per 1024, per fare i conti con i numeri interi.
        val gain = if (full) 1024 else 1192
        val black = if (full) 0 else 16
        val (rv, gu, gv, bu) = when {
            full && hd -> Matrix(1613, 192, 479, 1900)
            full -> Matrix(1436, 352, 731, 1815)
            hd -> Matrix(1836, 218, 546, 2163)
            else -> Matrix(1634, 401, 832, 2066)
        }
        var i = 0
        for (row in 0 until height) {
            val chroma = row / 2 * halfWidth
            for (column in 0 until width) {
                val luma = ((y[i].toInt() and 255) - black).coerceAtLeast(0) * gain + 512
                val cb = (u[chroma + column / 2].toInt() and 255) - 128
                val cr = (v[chroma + column / 2].toInt() and 255) - 128
                val r = ((luma + rv * cr) shr 10).coerceIn(0, 255)
                val g = ((luma - gu * cb - gv * cr) shr 10).coerceIn(0, 255)
                val b = ((luma + bu * cb) shr 10).coerceIn(0, 255)
                pixels[i++] = (255 shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    // La trasparenza degli sticker è un secondo video in bianco e nero: bianco si vede, nero no.
    fun applyAlpha(image: Image) {
        val crop = image.cropRect
        if (crop.width() != width || crop.height() != height) return
        y = image.planes[0].copy(y, crop.left, crop.top, width, height)
        for (i in 0 until width * height) {
            // La compressione sporca il nero: senza questo limite attorno allo sticker resta un alone.
            val alpha = (y[i].toInt() and 255).let { if (it < CLEAR) 0 else it }
            pixels[i] = (pixels[i] and 0xFFFFFF) or (alpha shl 24)
        }
    }

    private companion object {
        const val CLEAR = 16
    }

    private data class Matrix(val rv: Int, val gu: Int, val gv: Int, val bu: Int)

    private fun MediaFormat.number(key: String): Int = if (containsKey(key)) getInteger(key) else 0

    // Copia un piano dell'immagine senza gli spazi vuoti che il decodificatore lascia tra righe e valori.
    private fun Image.Plane.copy(old: ByteArray, left: Int, top: Int, width: Int, height: Int): ByteArray {
        val out = if (old.size >= width * height) old else ByteArray(width * height)
        val source = buffer
        val line = ByteArray((width - 1) * pixelStride + 1)
        for (row in 0 until height) {
            source.position((top + row) * rowStride + left * pixelStride)
            if (pixelStride == 1) {
                source.get(out, row * width, width)
            } else {
                source.get(line)
                for (column in 0 until width) out[row * width + column] = line[column * pixelStride]
            }
        }
        return out
    }
}
