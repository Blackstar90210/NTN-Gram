package it.ntngram.app

import android.content.ComponentName
import it.ntngram.app.tdlib.Diag
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphMatrixManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.Normalizer

// Le chat di un account che, quando scrivono, accendono la loro iniziale sulla Glyph Matrix.
class GlyphChats(context: Context, suffix: String) {
    private val prefs = context.getSharedPreferences("glyph", Context.MODE_PRIVATE)
    private val key = "chat$suffix"

    private val _ids = MutableStateFlow(prefs.getStringSet(key, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet())
    val ids: StateFlow<Set<Long>> = _ids.asStateFlow()

    fun set(chatId: Long, on: Boolean) {
        val updated = if (on) _ids.value + chatId else _ids.value - chatId
        prefs.edit().putStringSet(key, updated.map { it.toString() }.toSet()).apply()
        _ids.value = updated
    }

    fun clear() {
        prefs.edit().remove(key).apply()
        _ids.value = emptySet()
    }
}

// Come si accende la Glyph Matrix: vale per tutti gli account.
class GlyphSetting(context: Context) {
    private val prefs = context.getSharedPreferences("glyph", Context.MODE_PRIVATE)

    // Per quanti secondi resta accesa l'iniziale; 0 = finché c'è la notifica.
    private val _seconds = MutableStateFlow(prefs.getInt(KEY_SECONDS, 6))
    val seconds: StateFlow<Int> = _seconds.asStateFlow()

    fun setSeconds(value: Int) {
        prefs.edit().putInt(KEY_SECONDS, value).apply()
        _seconds.value = value
    }

    // Cosa si accende sul retro: l'iniziale a punti o la foto di profilo ridotta a 25x25.
    private val _photo = MutableStateFlow(prefs.getBoolean(KEY_PHOTO, false))
    val photo: StateFlow<Boolean> = _photo.asStateFlow()

    fun setPhoto(value: Boolean) {
        prefs.edit().putBoolean(KEY_PHOTO, value).apply()
        _photo.value = value
    }

    // Contrasto della foto, da 0 a 100 (50 = normale): contro l'effetto macchie dei LED.
    private val _contrast = MutableStateFlow(prefs.getInt(KEY_CONTRAST, 60).coerceIn(0, 100))
    val contrast: StateFlow<Int> = _contrast.asStateFlow()

    fun setContrast(value: Int) {
        val clamped = value.coerceIn(0, 100)
        prefs.edit().putInt(KEY_CONTRAST, clamped).apply()
        _contrast.value = clamped
    }

    private companion object {
        const val KEY_SECONDS = "secondi"
        const val KEY_PHOTO = "foto"
        const val KEY_CONTRAST = "contrasto"
    }
}

// Le durate tra cui scegliere in Impostazioni › Glyph Matrix.
val GlyphDurations: List<Pair<String, Int>>
    get() = listOf(
        tr(R.string.secondi, 3) to 3,
        tr(R.string.secondi, 6) to 6,
        tr(R.string.secondi, 15) to 15,
        tr(R.string.secondi, 30) to 30,
        tr(R.string.un_minuto) to 60,
        tr(R.string.finche_notifica) to 0,
    )

fun glyphDurationLabel(seconds: Int): String =
    GlyphDurations.firstOrNull { it.second == seconds }?.first ?: tr(R.string.secondi, seconds)

// Solo i telefoni con la matrice sul retro: Phone (3) e Phone (4a) Pro.
val glyphMatrixSupported: Boolean
    get() = runCatching { Common.is23112() || Common.is25111p() }.getOrDefault(false)

// Collegamento alla Glyph Matrix, aperto da NotificationHost.
// L'iniziale resta accesa per il tempo scelto in Impostazioni, poi la matrice torna a Nothing OS.
class GlyphDisplay(context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val manager = if (glyphMatrixSupported) GlyphMatrixManager.getInstance(context.applicationContext) else null
    private var connected = false
    // La chat di cui è accesa l'iniziale, null se la matrice è libera.
    @Volatile
    private var shownChat: Long? = null
    // Un'iniziale chiesta prima che il collegamento con la matrice fosse pronto: se il processo
    // è appena partito per un push, il collegamento arriva dopo il messaggio. Si mostra appena c'è.
    private var waiting: Request? = null

    private class Request(val chatId: Long, val title: String, val seconds: Int, val photoPath: String?)

    private val setting = (context.applicationContext as NtnGramApp).glyph
    private val close = Runnable {
        shownChat = null
        runCatching { manager?.closeAppMatrix() }
    }

    private val callback = object : GlyphMatrixManager.Callback {
        override fun onServiceConnected(name: ComponentName?) {
            val device = if (Common.is25111p()) Glyph.DEVICE_25111p else Glyph.DEVICE_23112
            connected = runCatching { manager?.register(device) == true }.getOrDefault(false)
            Diag.log("Glyph: collegata ($connected)")
            handler.post {
                val request = waiting ?: return@post
                waiting = null
                if (connected) showInitial(request.chatId, request.title, request.seconds, request.photoPath)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            connected = false
            Diag.log("Glyph: scollegata")
        }
    }

    fun start() {
        handler.post { runCatching { manager?.init(callback) } }
    }

    // seconds 0: resta accesa finché non si chiama hide() per quella chat.
    // photoPath: la foto di profilo già scaricata, usata al posto dell'iniziale se l'utente lo ha scelto.
    fun showInitial(chatId: Long, title: String, seconds: Int, photoPath: String? = null) {
        handler.post {
            val glyphs = manager ?: return@post
            if (!connected) {
                waiting = Request(chatId, title, seconds, photoPath)
                Diag.log("Glyph: non ancora collegata, l'iniziale aspetta")
                return@post
            }
            val size = runCatching { Common.getDeviceMatrixLength() }.getOrDefault(25).takeIf { it > 0 } ?: 25
            val photo = if (setting.photo.value && photoPath != null) runCatching { photoFrame(photoPath, size, setting.contrast.value) }.getOrNull() else null
            val frame = photo ?: initialFrame(title, size)
            if (runCatching { glyphs.setAppMatrixFrame(frame) }.isFailure) {
                Diag.log("Glyph: iniziale non mostrata")
                return@post
            }
            Diag.log("Glyph: iniziale mostrata")
            MaintenanceInfo.glyph(title, frame, photo != null)
            shownChat = chatId
            handler.removeCallbacks(close)
            if (seconds > 0) handler.postDelayed(close, seconds * 1000L)
        }
    }

    // Spegne l'iniziale se è quella della chat indicata.
    fun hide(chatId: Long) {
        handler.post {
            if (shownChat != chatId) return@post
            handler.removeCallbacks(close)
            close.run()
        }
    }

    // Spegne qualunque iniziale, anche quella che aspettava il collegamento.
    fun clear() {
        handler.post {
            waiting = null
            if (shownChat == null) return@post
            handler.removeCallbacks(close)
            close.run()
        }
    }

    fun shown(): Long? = shownChat

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        handler.post {
            runCatching { manager?.closeAppMatrix() }
            runCatching { manager?.unInit() }
            connected = false
        }
    }
}

// Luminosità dei punti accesi: la matrice va da 0 a 4095.
private const val LIT = 2048

// L'iniziale disegnata a punti, come le lettere Ndot: ogni punto della lettera
// da 5x7 diventa un quadratino separato dagli altri da un LED spento.
internal fun initialFrame(title: String, size: Int): IntArray {
    val glyph = DotFont[initialOf(title)] ?: DotFont.getValue('•')
    val pitch = if (size >= 25) 3 else 2
    val dot = pitch - 1
    val width = 5 * pitch - 1
    val height = 7 * pitch - 1
    val left = (size - width) / 2
    val top = (size - height) / 2
    val frame = IntArray(size * size)
    glyph.forEachIndexed { row, line ->
        line.forEachIndexed { col, c ->
            if (c != '#') return@forEachIndexed
            for (dy in 0 until dot) {
                for (dx in 0 until dot) {
                    val x = left + col * pitch + dx
                    val y = top + row * pitch + dy
                    if (x in 0 until size && y in 0 until size) frame[y * size + x] = LIT
                }
            }
        }
    }
    return frame
}

// La foto di profilo come la vede la matrice: ritaglio quadrato, ridotta a size x size, in grigi,
// dentro un cerchio. Prima si allarga la scala dei grigi (così le foto scure o chiare non diventano
// una macchia), poi si applica il contrasto scelto con una curva a S. Restituisce null se la foto non si legge.
internal fun photoFrame(path: String, size: Int, contrast: Int): IntArray? {
    val source = android.graphics.BitmapFactory.decodeFile(path) ?: return null
    val side = minOf(source.width, source.height)
    val square = android.graphics.Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
    val small = android.graphics.Bitmap.createScaledBitmap(square, size, size, true)
    val pixels = IntArray(size * size)
    small.getPixels(pixels, 0, size, 0, 0, size, size)
    val centre = (size - 1) / 2f
    val radius = size / 2f
    val luma = FloatArray(size * size) { index ->
        val x = index % size - centre
        val y = index / size - centre
        if (x * x + y * y > radius * radius) {
            -1f
        } else {
            val c = pixels[index]
            (0.299f * android.graphics.Color.red(c) + 0.587f * android.graphics.Color.green(c) + 0.114f * android.graphics.Color.blue(c)) / 255f
        }
    }
    return toLeds(luma, contrast)
}

// Da grigi (0 a 1, -1 = fuori dal cerchio) a luminosità dei LED.
internal fun toLeds(luma: FloatArray, contrast: Int): IntArray {
    val inside = luma.filter { it >= 0f }.sorted()
    if (inside.isEmpty()) return IntArray(luma.size)
    // Scala dei grigi allargata tra il 4° e il 96° percentile.
    val low = inside[(inside.size * 0.04f).toInt()]
    val high = inside[((inside.size - 1) * 0.96f).toInt()]
    val range = (high - low).coerceAtLeast(0.15f)
    // Contrasto: 50 = nessun cambio oltre all'allargamento, 100 = curva molto ripida, 0 = dolce.
    val strength = 1f + (contrast - 50) / 50f * 2f
    return IntArray(luma.size) { index ->
        val value = luma[index]
        if (value < 0f) return@IntArray 0
        val stretched = ((value - low) / range).coerceIn(0f, 1f)
        val curved = (0.5f + (stretched - 0.5f) * strength.coerceAtLeast(0.2f)).coerceIn(0f, 1f)
        // I LED molto fiochi sembrano macchie: sotto una soglia si spengono.
        if (curved < 0.06f) 0 else (PHOTO_MIN + curved * (PHOTO_MAX - PHOTO_MIN)).toInt()
    }
}

private const val PHOTO_MIN = 300
private const val PHOTO_MAX = 3200

// Prima lettera o cifra del nome, senza accenti: "Élodie" -> 'E'.
private fun initialOf(title: String): Char {
    val first = title.firstOrNull { it.isLetterOrDigit() } ?: return '•'
    val plain = Normalizer.normalize(first.toString(), Normalizer.Form.NFD).firstOrNull() ?: return '•'
    return plain.uppercaseChar()
}

internal val DotFont: Map<Char, List<String>> = mapOf(
    'A' to listOf(".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
    'B' to listOf("####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."),
    'C' to listOf(".###.", "#...#", "#....", "#....", "#....", "#...#", ".###."),
    'D' to listOf("####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."),
    'E' to listOf("#####", "#....", "#....", "####.", "#....", "#....", "#####"),
    'F' to listOf("#####", "#....", "#....", "####.", "#....", "#....", "#...."),
    'G' to listOf(".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".###."),
    'H' to listOf("#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
    'I' to listOf(".###.", "..#..", "..#..", "..#..", "..#..", "..#..", ".###."),
    'J' to listOf("..###", "...#.", "...#.", "...#.", "...#.", "#..#.", ".##.."),
    'K' to listOf("#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"),
    'L' to listOf("#....", "#....", "#....", "#....", "#....", "#....", "#####"),
    'M' to listOf("#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"),
    'N' to listOf("#...#", "#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#"),
    'O' to listOf(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
    'P' to listOf("####.", "#...#", "#...#", "####.", "#....", "#....", "#...."),
    'Q' to listOf(".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#"),
    'R' to listOf("####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"),
    'S' to listOf(".####", "#....", "#....", ".###.", "....#", "....#", "####."),
    'T' to listOf("#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."),
    'U' to listOf("#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
    'V' to listOf("#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#.."),
    'W' to listOf("#...#", "#...#", "#...#", "#.#.#", "#.#.#", "#.#.#", ".#.#."),
    'X' to listOf("#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#"),
    'Y' to listOf("#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."),
    'Z' to listOf("#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"),
    '0' to listOf(".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###."),
    '1' to listOf("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."),
    '2' to listOf(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"),
    '3' to listOf("#####", "...#.", "..#..", "...#.", "....#", "#...#", ".###."),
    '4' to listOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."),
    '5' to listOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
    '6' to listOf("..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###."),
    '7' to listOf("#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."),
    '8' to listOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
    '9' to listOf(".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##.."),
    // Per nomi senza lettere latine (emoji, altri alfabeti): un pallino.
    '•' to listOf(".....", ".....", ".###.", ".###.", ".###.", ".....", "....."),
)
