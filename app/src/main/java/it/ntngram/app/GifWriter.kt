package it.ntngram.app

import java.io.OutputStream
import kotlin.math.abs

// Scrive una GIF animata che si ripete. Ogni fotogramma ha i suoi 255 colori migliori; i punti che non
// cambiano rispetto a prima restano trasparenti, così il file pesa meno.
class GifWriter(private val out: OutputStream, private val width: Int, private val height: Int) {
    private val count = width * height
    private val shown = IntArray(count)
    private val indices = ByteArray(count)
    private val palette = ByteArray(256 * 3)
    private var first = true

    // Per ogni gruppo di colori simili (5 bit per canale): quanti punti, la loro somma e il colore scelto.
    private val hits = IntArray(BINS)
    private val red = LongArray(BINS)
    private val green = LongArray(BINS)
    private val blue = LongArray(BINS)
    private val chosen = ByteArray(BINS)

    init {
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        short(width)
        short(height)
        out.write(byteArrayOf(0x70, 0, 0))
        // Ripetizione senza fine.
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 11))
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(3, 1, 0, 0, 0))
    }

    // delay è in centesimi di secondo.
    fun frame(pixels: IntArray, delay: Int) {
        hits.fill(0)
        red.fill(0)
        green.fill(0)
        blue.fill(0)
        for (i in 0 until count) {
            val color = pixels[i]
            if (!first && similar(color, shown[i])) {
                indices[i] = TRANSPARENT
                continue
            }
            shown[i] = color
            indices[i] = 0
            val bin = bin(color)
            hits[bin]++
            red[bin] += (color shr 16 and 255).toLong()
            green[bin] += (color shr 8 and 255).toLong()
            blue[bin] += (color and 255).toLong()
        }
        choosePalette()
        for (i in 0 until count) if (indices[i] != TRANSPARENT) indices[i] = chosen[bin(pixels[i])]

        out.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 0x05))
        short(delay)
        out.write(byteArrayOf(TRANSPARENT, 0))
        out.write(0x2C)
        short(0)
        short(0)
        short(width)
        short(height)
        out.write(0x87)
        out.write(palette)
        compress()
        first = false
    }

    fun finish() {
        out.write(0x3B)
        out.flush()
    }

    private fun bin(color: Int) = (color shr 9 and 0x7C00) or (color shr 6 and 0x3E0) or (color shr 3 and 0x1F)

    private fun similar(a: Int, b: Int) =
        abs((a shr 16 and 255) - (b shr 16 and 255)) <= SAME &&
            abs((a shr 8 and 255) - (b shr 8 and 255)) <= SAME &&
            abs((a and 255) - (b and 255)) <= SAME

    // Divide i colori presenti in 255 gruppi (taglio mediano): ognuno diventa la media dei suoi punti.
    private fun choosePalette() {
        palette.fill(0)
        val used = IntArray(hits.count { it > 0 })
        var n = 0
        for (bin in 0 until BINS) if (hits[bin] > 0) used[n++] = bin
        if (n == 0) return
        val boxes = ArrayList<Box>(255)
        boxes += Box(used, 0, n)
        while (boxes.size < 255) {
            val box = boxes.maxBy { it.weight }
            if (box.weight == 0L) break
            boxes.remove(box)
            boxes += box.split()
        }
        boxes.forEachIndexed { index, box ->
            var total = 0L
            var r = 0L
            var g = 0L
            var b = 0L
            for (i in box.from until box.to) {
                val bin = used[i]
                total += hits[bin]
                r += red[bin]
                g += green[bin]
                b += blue[bin]
                chosen[bin] = index.toByte()
            }
            palette[index * 3] = (r / total).toByte()
            palette[index * 3 + 1] = (g / total).toByte()
            palette[index * 3 + 2] = (b / total).toByte()
        }
    }

    private inner class Box(val used: IntArray, val from: Int, val to: Int) {
        private var shift = 0
        private var points = 0L

        // Quanto conviene dividerlo: molti punti con colori lontani tra loro. 0 se è un colore solo.
        val weight: Long

        init {
            val low = intArrayOf(31, 31, 31)
            val high = intArrayOf(0, 0, 0)
            for (i in from until to) {
                points += hits[used[i]]
                for (channel in 0..2) {
                    val value = used[i] shr (channel * 5) and 31
                    if (value < low[channel]) low[channel] = value
                    if (value > high[channel]) high[channel] = value
                }
            }
            val widest = (0..2).maxBy { high[it] - low[it] }
            shift = widest * 5
            weight = points * (high[widest] - low[widest])
        }

        fun split(): List<Box> {
            for (i in from until to) used[i] = used[i] or ((used[i] shr shift and 31) shl 15)
            used.sort(from, to)
            for (i in from until to) used[i] = used[i] and 0x7FFF
            var sum = 0L
            var cut = from
            while (cut < to - 1) {
                sum += hits[used[cut++]]
                if (sum * 2 >= points) break
            }
            return listOf(Box(used, from, cut), Box(used, cut, to))
        }
    }

    // La compressione LZW delle GIF.
    private val keys = IntArray(HASH)
    private val codes = IntArray(HASH)
    private val block = ByteArray(255)
    private var blockSize = 0
    private var bits = 0
    private var bitCount = 0

    private fun compress() {
        out.write(8)
        keys.fill(-1)
        var size = 9
        var next = 258
        put(256, size)
        var prefix = indices[0].toInt() and 255
        for (i in 1 until count) {
            val value = indices[i].toInt() and 255
            val key = (prefix shl 8) or value
            var slot = (key * -1640531527 ushr 19) % HASH
            while (keys[slot] != -1 && keys[slot] != key) slot = (slot + 1) % HASH
            if (keys[slot] == key) {
                prefix = codes[slot]
                continue
            }
            put(prefix, size)
            if (next < 4096) {
                keys[slot] = key
                codes[slot] = next
                if (next == 1 shl size && size < 12) size++
                next++
            } else {
                put(256, size)
                keys.fill(-1)
                size = 9
                next = 258
            }
            prefix = value
        }
        put(prefix, size)
        if (next == 1 shl size && size < 12) size++
        put(257, size)
        if (bitCount > 0) byte(bits and 255)
        bits = 0
        bitCount = 0
        flushBlock()
        out.write(0)
    }

    private fun put(code: Int, size: Int) {
        bits = bits or (code shl bitCount)
        bitCount += size
        while (bitCount >= 8) {
            byte(bits and 255)
            bits = bits ushr 8
            bitCount -= 8
        }
    }

    private fun byte(value: Int) {
        block[blockSize++] = value.toByte()
        if (blockSize == 255) flushBlock()
    }

    private fun flushBlock() {
        if (blockSize == 0) return
        out.write(blockSize)
        out.write(block, 0, blockSize)
        blockSize = 0
    }

    private fun short(value: Int) {
        out.write(value and 255)
        out.write(value shr 8 and 255)
    }

    private companion object {
        const val BINS = 32768
        const val HASH = 8192
        const val TRANSPARENT = 255.toByte()
        // Sotto questa differenza due colori si considerano uguali: è il disturbo della compressione del video.
        const val SAME = 5
    }
}
