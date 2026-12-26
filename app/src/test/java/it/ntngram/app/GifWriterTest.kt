package it.ntngram.app

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// La GIF scritta dall'app si rilegge con un altro programma (quello di Java) e i colori tornano.
class GifWriterTest {
    private fun write(width: Int, height: Int, frames: List<IntArray>): ByteArray {
        val out = ByteArrayOutputStream()
        val gif = GifWriter(out, width, height)
        frames.forEach { gif.frame(it, 5) }
        gif.finish()
        return out.toByteArray()
    }

    private fun read(bytes: ByteArray) = ImageIO.getImageReadersByFormatName("gif").next().let { reader ->
        reader.input = ImageIO.createImageInputStream(ByteArrayInputStream(bytes))
        List(reader.getNumImages(true)) { reader.read(it) }
    }

    @Test
    fun colorsComeBack() {
        val pixels = IntArray(64 * 48) { if (it % 64 < 32) 0xFFFF5030.toInt() else 0xFF204080.toInt() }
        val images = read(write(64, 48, listOf(pixels)))
        assertEquals(1, images.size)
        assertEquals(0xFFFF5030.toInt(), images[0].getRGB(3, 3))
        assertEquals(0xFF204080.toInt(), images[0].getRGB(60, 40))
    }

    @Test
    fun noisyPictureStaysReadable() {
        // Molti colori e molti punti: la tabella della compressione si riempie e riparte più volte.
        val random = java.util.Random(7)
        val first = IntArray(200 * 150) { (255 shl 24) or random.nextInt(1 shl 24) }
        val second = first.copyOf().also { for (i in 0 until 5_000) it[i] = 0xFF000000.toInt() }
        val images = read(write(200, 150, listOf(first, second)))
        assertEquals(2, images.size)
        var error = 0L
        for (i in first.indices) {
            val color = images[0].getRGB(i % 200, i / 200)
            for (shift in listOf(0, 8, 16)) error += abs((color shr shift and 255) - (first[i] shr shift and 255))
        }
        assertTrue("differenza media ${error / first.size / 3}", error / first.size / 3 < 25)
        // Quello che non è cambiato resta trasparente.
        assertEquals(0, images[1].getRGB(199, 149) ushr 24)
        assertEquals(0xFF000000.toInt(), images[1].getRGB(0, 0))
    }

    @Test
    fun durationsWithHours() {
        assertEquals("0:06", formatDuration(6))
        assertEquals("59:59", formatDuration(3599))
        assertEquals("1:15:03", formatDuration(4503))
    }
}
