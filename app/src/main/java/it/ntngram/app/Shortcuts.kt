package it.ntngram.app

import it.ntngram.app.tdlib.TelegramEngine
import kotlinx.coroutines.flow.collectLatest
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Icon
import it.ntngram.app.tdlib.ChatSummary
import it.ntngram.app.tdlib.Diag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

const val EXTRA_SHOW_UNREAD = "chat_da_leggere"
private const val ACTION_UNREAD = "it.ntngram.app.CHAT_DA_LEGGERE"
private const val ID_UNREAD = "da-leggere"
private const val ID_PINNED = "fissata-"
private const val PINNED_COUNT = 3

// Quali scorciatoie compaiono tenendo premuta l'icona (Impostazioni › Scorciatoie).
class ShortcutsSetting(context: Context) {
    private val prefs = context.getSharedPreferences("scorciatoie", Context.MODE_PRIVATE)

    private val _toRead = MutableStateFlow(prefs.getBoolean(KEY_TO_READ, true))
    val toRead: StateFlow<Boolean> = _toRead.asStateFlow()

    private val _pinned = MutableStateFlow(prefs.getBoolean(KEY_PINNED, true))
    val pinned: StateFlow<Boolean> = _pinned.asStateFlow()

    fun setToRead(value: Boolean) {
        prefs.edit().putBoolean(KEY_TO_READ, value).apply()
        _toRead.value = value
    }

    fun setPinned(value: Boolean) {
        prefs.edit().putBoolean(KEY_PINNED, value).apply()
        _pinned.value = value
    }

    private companion object {
        const val KEY_TO_READ = "da_leggere"
        const val KEY_PINNED = "fissate"
    }
}

// Il filtro "chat da leggere" chiesto da fuori, per esempio dalla scorciatoia dell'icona.
object ListRequest {
    private val _toRead = MutableStateFlow(false)
    val toRead: StateFlow<Boolean> = _toRead.asStateFlow()

    fun showToRead() {
        _toRead.value = true
    }

    fun consume() {
        _toRead.value = false
    }
}

// Tiene aggiornate le scorciatoie dinamiche dell'icona: "Chat da leggere" (con il numero) e le prime
// chat fissate (con la foto). Come le notifiche, vive quanto il processo.
class ShortcutHost(private val app: NtnGramApp) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val manager = app.getSystemService(ShortcutManager::class.java)
    private var signature: List<Any?>? = null
    // Foto richieste a TDLib e non ancora arrivate: appena arrivano si rifanno le scorciatoie.
    private val wanted = HashSet<Int>()

    fun start() {
        scope.launch {
            app.accounts.active.collectLatest { slot ->
                combine(slot.telegram.chats, app.shortcuts.toRead, app.shortcuts.pinned, app.avatars.photos) { _, _, _, _ -> }
                    .collect { refresh() }
            }
        }
        scope.launch {
            app.accounts.active.collectLatest { slot ->
                synchronized(this@ShortcutHost) { wanted.clear() }
                slot.telegram.files.collect { files ->
                    synchronized(this@ShortcutHost) {
                        if (wanted.isEmpty() || wanted.none { id -> files[id]?.path != null }) return@collect
                        wanted.clear()
                        signature = null
                    }
                    refresh()
                }
            }
        }
    }

    @Synchronized
    private fun refresh() {
        val slot = app.accounts.active.value
        val chats = slot.telegram.chats.value
        val wantToRead = app.shortcuts.toRead.value
        val wantPinned = app.shortcuts.pinned.value
        val photos = app.avatars.photos.value
        val unread = chats.count { it.isToRead() }
        val pinned = if (wantPinned) chats.filter { it.pinned && it.secret == null }.take(PINNED_COUNT) else emptyList()
        val files = slot.telegram.files.value
        val state = listOf(
            slot.number,
            wantToRead.takeIf { it }?.let { unread },
            pinned.map { Triple(it.id, it.title, photos && it.photo?.fileId?.let { id -> files[id]?.path != null } == true) },
        )
        if (state == signature) return
        signature = state
        try {
            val ours = manager.dynamicShortcuts.map { it.id }.filter { it == ID_UNREAD || it.startsWith(ID_PINNED) }
            val keep = HashSet<String>()
            if (wantToRead) {
                keep += ID_UNREAD
                manager.pushDynamicShortcut(unreadShortcut(unread))
            }
            pinned.forEachIndexed { index, chat ->
                keep += pinnedId(slot, chat)
                manager.pushDynamicShortcut(pinnedShortcut(slot, chat, index + 1, photos))
            }
            (ours - keep).takeIf { it.isNotEmpty() }?.let { manager.removeDynamicShortcuts(it) }
        } catch (e: Exception) {
            // Troppe scorciatoie in poco tempo: si riprova al prossimo cambiamento.
            signature = null
            Diag.log("Scorciatoie: non aggiornate (${e.javaClass.simpleName})")
        }
    }

    private fun unreadShortcut(count: Int): ShortcutInfo =
        ShortcutInfo.Builder(app, ID_UNREAD)
            .setShortLabel(tr(R.string.chat_da_leggere))
            .setLongLabel(if (count == 1) tr(R.string.n1_chat_da_leggere) else tr(R.string.chat_da_leggere_2, count))
            .setIcon(Icon.createWithBitmap(badgeBitmap(count.toString())))
            .setRank(0)
            .setIntent(
                Intent(app, MainActivity::class.java)
                    .setAction(ACTION_UNREAD)
                    .putExtra(EXTRA_SHOW_UNREAD, true),
            )
            .build()

    private fun pinnedId(slot: AccountSlot, chat: ChatSummary) = ID_PINNED + (if (slot.number == 0) "" else "account${slot.number}-") + chat.id

    private fun pinnedShortcut(slot: AccountSlot, chat: ChatSummary, rank: Int, photos: Boolean): ShortcutInfo {
        val icon = chatIcon(slot.telegram, chat, photos)
        return ShortcutInfo.Builder(app, pinnedId(slot, chat))
            .setShortLabel(chat.title)
            .setIcon(icon)
            .setRank(rank)
            .setIntent(openChatIntent(app, chat.id, account = slot.number).setAction(Intent.ACTION_VIEW))
            .build()
    }

    // La foto tonda; se è spenta o non è ancora scaricata, l'iniziale.
    private fun chatIcon(telegram: TelegramEngine, chat: ChatSummary, photos: Boolean): Icon {
        val photo = chat.photo
        if (photos && photo != null) {
            val path = telegram.files.value[photo.fileId]?.path
            if (path != null) circleBitmap(path)?.let { return Icon.createWithBitmap(it) }
            if (wanted.add(photo.fileId)) telegram.download(photo.fileId, 16)
        }
        return Icon.createWithBitmap(badgeBitmap(chat.title.initial(), dark = true))
    }
}

// La foto ritagliata a cerchio.
internal fun circleBitmap(path: String): Bitmap? {
    val source = BitmapFactory.decodeFile(path) ?: return null
    val side = minOf(source.width, source.height)
    val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = BitmapShader(
        Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side),
        Shader.TileMode.CLAMP,
        Shader.TileMode.CLAMP,
    )
    Canvas(out).drawCircle(side / 2f, side / 2f, side / 2f, paint)
    return out
}

// Un cerchio con una scritta al centro: il numero delle chat da leggere o l'iniziale di una chat.
internal fun badgeBitmap(text: String, dark: Boolean = false): Bitmap {
    val side = 192
    val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (dark) Color.rgb(60, 60, 64) else Color.WHITE }
    canvas.drawCircle(side / 2f, side / 2f, side / 2f, fill)
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (dark) Color.WHITE else Color.BLACK
        textSize = if (text.length > 2) side * 0.34f else side * 0.5f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText(text, side / 2f, side / 2f - (ink.descent() + ink.ascent()) / 2f, ink)
    return out
}
