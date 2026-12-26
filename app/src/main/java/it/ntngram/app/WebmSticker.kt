package it.ntngram.app

import java.io.IOException

// Il contenuto di uno sticker video (WebM): i fotogrammi compressi e, a parte, quelli della trasparenza.
// I lettori video di Android ignorano la trasparenza dei WebM, quindi il file si legge qui.
class WebmSticker private constructor(
    val bytes: ByteArray,
    val mime: String,
    val width: Int,
    val height: Int,
    val frames: List<Frame>,
) {
    // Dove stanno nel file l'immagine e la sua trasparenza (alphaSize 0 se non c'è).
    class Frame(val timeUs: Long, val start: Int, val size: Int) {
        var alphaStart = 0
        var alphaSize = 0
    }

    val hasAlpha: Boolean get() = frames.all { it.alphaSize > 0 }

    companion object {
        private const val MAX_BYTES = 4 * 1024 * 1024
        private const val MAX_SIDE = 1024

        // Gli elementi che ne contengono altri: ci si entra; gli altri si leggono o si saltano.
        private val CONTAINERS = setOf(
            0x18538067L, 0x1F43B675L, 0x1549A966L, 0x1654AE6BL, 0xAEL, 0xE0L, 0xA0L, 0x75A1L, 0xA6L,
        )

        fun read(bytes: ByteArray): WebmSticker {
            if (bytes.size > MAX_BYTES) throw IOException("sticker troppo grande")
            val input = Reader(bytes)
            val frames = ArrayList<Frame>()
            var scale = 1_000_000L
            var cluster = 0L
            var width = 0
            var height = 0
            var mime = ""
            var addId = 1L
            while (input.position < bytes.size) {
                val id = input.id()
                val size = input.size()
                if (id in CONTAINERS) {
                    if (id == 0xA6L) addId = 1
                    continue
                }
                if (size < 0 || size > bytes.size - input.position) throw IOException("file incompleto")
                val start = input.position
                val end = start + size.toInt()
                when (id) {
                    0x2AD7B1L -> scale = input.number(size.toInt())
                    0xE7L -> cluster = input.number(size.toInt())
                    0xB0L -> width = input.number(size.toInt()).toInt()
                    0xBAL -> height = input.number(size.toInt()).toInt()
                    0x86L -> mime = when (String(bytes, start, size.toInt(), Charsets.US_ASCII).trimEnd('\u0000')) {
                        "V_VP9" -> "video/x-vnd.on2.vp9"
                        "V_VP8" -> "video/x-vnd.on2.vp8"
                        else -> throw IOException("formato non previsto")
                    }
                    0xA3L, 0xA1L -> {
                        input.size()
                        if (end - input.position < 3) throw IOException("blocco non valido")
                        val offset = ((bytes[input.position].toInt() shl 8) or (bytes[input.position + 1].toInt() and 255)).toShort()
                        val data = input.position + 3
                        frames += Frame((cluster + offset) * scale / 1000, data, end - data)
                    }
                    0xEEL -> addId = input.number(size.toInt())
                    // Il dato aggiunto numero 1 è la trasparenza del fotogramma appena letto.
                    0xA5L -> if (addId == 1L) frames.lastOrNull()?.let {
                        it.alphaStart = start
                        it.alphaSize = size.toInt()
                    }
                }
                input.position = end
            }
            if (mime.isEmpty() || frames.isEmpty() || width !in 1..MAX_SIDE || height !in 1..MAX_SIDE) throw IOException("sticker non valido")
            return WebmSticker(bytes, mime, width, height, frames)
        }
    }

    private class Reader(val bytes: ByteArray) {
        var position = 0

        private fun byte(): Int {
            if (position >= bytes.size) throw IOException("file incompleto")
            return bytes[position++].toInt() and 255
        }

        private fun length(first: Int): Int {
            val length = Integer.numberOfLeadingZeros(first) - 23
            if (length > 8) throw IOException("file non valido")
            return length
        }

        fun id(): Long {
            val first = byte()
            var value = first.toLong()
            repeat(length(first) - 1) { value = (value shl 8) or byte().toLong() }
            return value
        }

        // La lunghezza di un elemento; -1 se il file non la dice (succede nei file scritti in diretta).
        fun size(): Long {
            val first = byte()
            val length = length(first)
            var value = (first and ((1 shl (8 - length)) - 1)).toLong()
            var unknown = value == ((1 shl (8 - length)) - 1).toLong()
            repeat(length - 1) {
                val next = byte()
                if (next != 255) unknown = false
                value = (value shl 8) or next.toLong()
            }
            return if (unknown) -1 else value
        }

        fun number(size: Int): Long {
            var value = 0L
            repeat(size) { value = (value shl 8) or byte().toLong() }
            return value
        }
    }
}
