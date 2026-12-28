package it.ntngram.app

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.SizeF
import android.widget.RemoteViews
import it.ntngram.app.tdlib.Diag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import it.ntngram.app.tdlib.Authorization

private const val ACTION_MUTE = "it.ntngram.app.SILENZIA"
private const val ACTION_UNMUTE = "it.ntngram.app.RIATTIVA"
private const val ACTION_EXPIRED = "it.ntngram.app.SILENZIO_FINITO"
private const val EXTRA_HOURS = "ore"

// "Silenzia" del widget: per un po' le notifiche di NTN-Gram non suonano né vibrano. Le notifiche
// si vedono comunque. Non cambia nulla su Telegram né nel "Non disturbare" di Android.
class MuteSetting(private val context: Context) {
    private val prefs = context.getSharedPreferences("silenzia", Context.MODE_PRIVATE)

    // Quando finisce il silenzio, in millisecondi; 0 se non è attivo.
    private val _until = MutableStateFlow(prefs.getLong(KEY, 0L))
    val until: StateFlow<Long> = _until.asStateFlow()

    fun isMuted(now: Long = System.currentTimeMillis()): Boolean = _until.value > now

    fun muteFor(hours: Int) {
        set(System.currentTimeMillis() + hours * 3_600_000L)
    }

    fun clear() = set(0L)

    private fun set(value: Long) {
        prefs.edit().putLong(KEY, value).apply()
        _until.value = value
        schedule(value)
    }

    // A fine silenzio il widget si ridisegna da solo (la sveglia può ritardare di poco: la regola
    // delle notifiche guarda comunque l'orario, non la sveglia).
    fun schedule(value: Long = _until.value) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, MuteWidget::class.java).setAction(ACTION_EXPIRED),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (value > System.currentTimeMillis()) {
            alarms.set(AlarmManager.RTC, value + 1000, intent)
        } else {
            alarms.cancel(intent)
        }
    }

    private companion object {
        const val KEY = "fino_a"
    }
}

// Il numero delle chat da leggere, riscritto a ogni cambio della lista chat: i widget leggono questo
// e non toccano mai TDLib.
private object WidgetData {
    fun prefs(context: Context) = context.getSharedPreferences("widget", Context.MODE_PRIVATE)
    fun toRead(context: Context) = prefs(context).getInt("da_leggere", 0)
    fun save(context: Context, toRead: Int) = prefs(context).edit().putInt("da_leggere", toRead).apply()

    // Dopo "Esci" i widget non mostrano più niente dell'account e dicono "Accedi".
    fun signedIn(context: Context) = prefs(context).getBoolean("accesso", true)
    fun setSignedIn(context: Context, value: Boolean) = prefs(context).edit().putBoolean("accesso", value).apply()
}

// Una chat come la vedono i widget: solo nome, numeri e foto, mai il testo dei messaggi.
data class WidgetChat(val id: Long, val title: String, val unread: Int, val mention: Boolean, val photoPath: String?)

// Le scelte fatte configurando i widget (chat preferite, destinazione di Scrivi veloce, tema), per
// numero di widget, e l'ultimo stato noto delle chat scelte.
object WidgetStore {
    const val THEME_AUTO = 0
    const val THEME_LIGHT = 1
    const val THEME_DARK = 2

    private fun prefs(context: Context) = context.getSharedPreferences("widget_scelte", Context.MODE_PRIVATE)

    fun favorites(context: Context, widgetId: Int): List<Long> =
        prefs(context).getString("preferiti_$widgetId", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    fun setFavorites(context: Context, widgetId: Int, ids: List<Long>) {
        prefs(context).edit().putString("preferiti_$widgetId", ids.joinToString(",")).apply()
    }

    fun theme(context: Context, widgetId: Int): Int = prefs(context).getInt("tema_$widgetId", THEME_AUTO)

    fun setTheme(context: Context, widgetId: Int, theme: Int) {
        prefs(context).edit().putInt("tema_$widgetId", theme).apply()
    }

    // Dove scrive Scrivi veloce: id 0 = Messaggi salvati.
    // L'account scelto configurando il widget; quelli già messi in Home restano al primo.
    fun account(context: Context, widgetId: Int): Int = prefs(context).getInt("account_$widgetId", 0)

    fun isSet(context: Context, widgetId: Int): Boolean =
        prefs(context).run { contains("account_$widgetId") || contains("preferiti_$widgetId") || contains("dest_$widgetId") }

    fun setAccount(context: Context, widgetId: Int, account: Int) {
        prefs(context).edit().putInt("account_$widgetId", account).apply()
    }

    fun target(context: Context, widgetId: Int): Pair<Long, String> {
        val raw = prefs(context).getString("dest_$widgetId", null) ?: return 0L to tr(R.string.salvati_2)
        val parts = raw.split('|', limit = 2)
        return (parts[0].toLongOrNull() ?: 0L) to parts.getOrElse(1) { tr(R.string.salvati_2) }
    }

    fun setTarget(context: Context, widgetId: Int, chatId: Long, title: String) {
        prefs(context).edit().putString("dest_$widgetId", "$chatId|$title").apply()
    }

    private fun chatKey(account: Int, id: Long) = if (account == 0) "chat_$id" else "chat$account/$id"

    fun chat(context: Context, account: Int, id: Long): WidgetChat? {
        val parts = prefs(context).getString(chatKey(account, id), null)?.split('|', limit = 4) ?: return null
        if (parts.size < 4) return null
        return WidgetChat(id, parts[3], parts[0].toIntOrNull() ?: 0, parts[1] == "1", parts[2].ifEmpty { null })
    }

    fun saveChat(context: Context, account: Int, chat: WidgetChat) {
        prefs(context).edit()
            .putString(chatKey(account, chat.id), "${chat.unread}|${if (chat.mention) 1 else 0}|${chat.photoPath.orEmpty()}|${chat.title}")
            .apply()
    }

    // Le chat di un account da tenere d'occhio: quelle preferite dei suoi widget.
    fun watched(context: Context, account: Int): Set<Long> {
        val manager = AppWidgetManager.getInstance(context)
        return manager.getAppWidgetIds(ComponentName(context, FavoritesWidget::class.java))
            .filter { account(context, it) == account }.flatMap { favorites(context, it) }.toSet()
    }

    // "Esci" da un account: i suoi widget restano in Home, senza chat.
    fun forget(context: Context, account: Int) {
        val all = prefs(context).all.keys
        val widgets = all.filter { it.startsWith("preferiti_") || it.startsWith("dest_") }
            .mapNotNull { it.substringAfter('_').toIntOrNull() }.filter { account(context, it) == account }
        val edit = prefs(context).edit()
        widgets.forEach { edit.remove("preferiti_$it").remove("dest_$it") }
        all.filter { it.startsWith(if (account == 0) "chat_" else "chat$account/") }.forEach { edit.remove(it) }
        edit.apply()
    }

    fun remove(context: Context, widgetId: Int) {
        prefs(context).edit().remove("preferiti_$widgetId").remove("tema_$widgetId").remove("dest_$widgetId").remove("account_$widgetId").apply()
    }
}

object Widgets {
    fun forget(context: Context, account: Int) {
        WidgetStore.forget(context, account)
        updateAll(context)
    }

    // "Esci": si dimenticano numeri, nomi delle chat e scelte dei widget; i widget dicono "Accedi".
    fun signOut(context: Context) {
        context.getSharedPreferences("widget", Context.MODE_PRIVATE).edit().clear().apply()
        context.getSharedPreferences("widget_scelte", Context.MODE_PRIVATE).edit().clear().apply()
        WidgetData.setSignedIn(context, false)
        updateAll(context)
    }

    fun updateAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        SystemThemeJob.watch(context)
        manager.getAppWidgetIds(ComponentName(context, UnreadWidget::class.java)).takeIf { it.isNotEmpty() }
            ?.let { manager.updateAppWidget(it, unreadViews(context)) }
        manager.getAppWidgetIds(ComponentName(context, MuteWidget::class.java)).takeIf { it.isNotEmpty() }
            ?.let { manager.updateAppWidget(it, muteViews(context)) }
        manager.getAppWidgetIds(ComponentName(context, FavoritesWidget::class.java)).forEach {
            manager.updateAppWidget(it, favoritesViews(context, it))
        }
        manager.getAppWidgetIds(ComponentName(context, WriteWidget::class.java)).forEach {
            manager.updateAppWidget(it, writeViews(context, it))
        }
    }

    // Colori fissi se nel widget si è scelto il tema chiaro o scuro; con "Automatico" decidono le risorse.
    private class Palette(val background: Int, val text: Int)

    private fun palette(context: Context, widgetId: Int): Palette? {
        val lucent = SystemTheme.isLucent(context)
        return when (WidgetStore.theme(context, widgetId)) {
            WidgetStore.THEME_LIGHT -> Palette(
                if (lucent) R.drawable.widget_veil_light else R.drawable.widget_background_light,
                context.getColor(android.R.color.system_neutral1_900),
            )
            WidgetStore.THEME_DARK -> Palette(
                if (lucent) R.drawable.widget_veil_dark else R.drawable.widget_background_dark,
                context.getColor(android.R.color.system_neutral1_10),
            )
            else -> null
        }
    }

    // Il fondo dei widget: il velo con il tema "Traslucido" di Nothing OS, tinta piena con gli altri.
    // Nei layout si chiama android:id/background e ha clipToOutline: così la Home lascia i nostri angoli
    // invece di arrotondarli per conto suo.
    private fun RemoteViews.setBackground(resource: Int) = setInt(android.R.id.background, "setBackgroundResource", resource)

    private fun background(context: Context) =
        if (SystemTheme.isLucent(context)) R.drawable.widget_veil else R.drawable.widget_background

    private fun circleBackground(context: Context) =
        if (SystemTheme.isLucent(context)) R.drawable.widget_veil_circle else R.drawable.widget_background_circle

    private fun favoritesViews(context: Context, widgetId: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_favorites)
        val colors = palette(context, widgetId)
        views.setBackground(colors?.background ?: background(context))
        val cells = intArrayOf(R.id.cell1, R.id.cell2, R.id.cell3, R.id.cell4, R.id.cell5)
        val dots = intArrayOf(R.id.dot1, R.id.dot2, R.id.dot3, R.id.dot4, R.id.dot5)
        val ids = intArrayOf(R.id.fav1, R.id.fav2, R.id.fav3, R.id.fav4, R.id.fav5)
        val account = WidgetStore.account(context, widgetId)
        val chats = WidgetStore.favorites(context, widgetId).take(ids.size)
        val size = (56 * context.resources.displayMetrics.density).toInt()
        ids.forEachIndexed { index, viewId ->
            val id = chats.getOrNull(index)
            if (id == null) {
                views.setViewVisibility(cells[index], android.view.View.GONE)
                return@forEachIndexed
            }
            val chat = WidgetStore.chat(context, account, id)
            views.setViewVisibility(cells[index], android.view.View.VISIBLE)
            views.setImageViewBitmap(viewId, favoriteBitmap(chat, size))
            if (chat != null && chat.unread > 0 && !chat.mention) {
                views.setViewVisibility(dots[index], android.view.View.VISIBLE)
                views.setImageViewBitmap(dots[index], dotBitmap(size))
                if (colors != null) {
                    views.setInt(dots[index], "setColorFilter", colors.text)
                } else {
                    views.setColor(dots[index], "setColorFilter", R.color.widget_text)
                }
            } else {
                views.setViewVisibility(dots[index], android.view.View.GONE)
            }
            views.setContentDescription(viewId, chat?.title ?: "Chat")
            views.setOnClickPendingIntent(
                viewId,
                PendingIntent.getActivity(
                    context,
                    1000 + (widgetId * 5 + index),
                    openChatIntent(context, id, account = account).setAction("it.ntngram.app.WIDGET_CHAT"),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        }
        return views
    }

    // La foto tonda. Con messaggi da leggere ha un incavo in alto a destra, da cui si vede il fondo del
    // widget: lì sta il puntino, rosso con una menzione, altrimenti del colore del testo (dotBitmap).
    private fun favoriteBitmap(chat: WidgetChat?, size: Int): Bitmap {
        val base = chat?.photoPath?.let { circleBitmap(it) } ?: badgeBitmap(chat?.title?.initial() ?: "?", dark = true)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(base, null, android.graphics.Rect(0, 0, size, size), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        if (chat != null && (chat.unread > 0 || chat.mention)) {
            canvas.drawDot(size, size * 0.04f, Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = BlendMode.CLEAR })
            if (chat.mention) canvas.drawDot(size, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(215, 25, 33) })
        }
        return out
    }

    // Il puntino da solo, grande quanto la foto per caderci sopra: il colore glielo dà il widget.
    private fun dotBitmap(size: Int): Bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawDot(size, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
    }

    private fun Canvas.drawDot(size: Int, extra: Float, paint: Paint) {
        val radius = size * 0.13f
        drawCircle(size - radius * 1.2f, radius * 1.2f, radius + extra, paint)
    }

    private fun writeViews(context: Context, widgetId: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_write)
        val palette = palette(context, widgetId)
        views.setBackground(palette?.background ?: background(context))
        palette?.let { colors ->
            views.setTextColor(R.id.label, colors.text)
            views.setTextColor(R.id.target, colors.text)
        }
        views.setTextViewText(R.id.target, WidgetStore.target(context, widgetId).second)
        val open = PendingIntent.getActivity(
            context,
            2000 + widgetId,
            Intent(context, QuickWriteActivity::class.java)
                .setAction("it.ntngram.app.SCRIVI_VELOCE")
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(android.R.id.background, open)
        views.setOnClickPendingIntent(R.id.pencil, open)
        return views
    }

    private fun openApp(context: Context, request: Int, toRead: Boolean): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction("it.ntngram.app.WIDGET")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (toRead) intent.putExtra(EXTRA_SHOW_UNREAD, true).putExtra(EXTRA_ACCOUNT, EXTRA_FIRST_ACCOUNT)
        return PendingIntent.getActivity(context, request, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun unreadViews(context: Context): RemoteViews {
        val signedIn = WidgetData.signedIn(context)
        val count = WidgetData.toRead(context)
        val dpi = context.resources.displayMetrics.density
        val number = dotNumber(if (signedIn) count.coerceAtMost(999).toString() else tr(R.string.accedi_widget), (36 * dpi).toInt())
        fun build(layout: Int, wide: Boolean) = RemoteViews(context.packageName, layout).apply {
            setBackground(background(context))
            setImageViewBitmap(R.id.number, number)
            if (wide) {
                setTextViewText(
                    R.id.chats,
                    if (!signedIn) tr(R.string.apri_ntn_gram) else if (count == 0) tr(R.string.nessuna_chat) else if (count == 1) tr(R.string.da_1_chat) else tr(R.string.da_chat, count),
                )
            }
            setOnClickPendingIntent(android.R.id.background, openApp(context, 10, toRead = true))
        }
        return RemoteViews(
            mapOf(
                SizeF(110f, 110f) to build(R.layout.widget_unread_small, wide = false),
                SizeF(250f, 110f) to build(R.layout.widget_unread_wide, wide = true),
            ),
        )
    }

    private fun broadcast(context: Context, request: Int, action: String, hours: Int = 0): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            request,
            Intent(context, MuteActionReceiver::class.java).setAction(action).putExtra(EXTRA_HOURS, hours),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    // Due forme: quadratino (1x1) con un tocco solo, e rettangolo (2x1) con le scelte 1 h / 8 h.
    private fun muteViews(context: Context): RemoteViews {
        val until = (context.applicationContext as NtnGramApp).mute.until.value
        val muted = until > System.currentTimeMillis()
        val label = if (muted) formatUntil(until) else ""
        val small = if (muted) {
            RemoteViews(context.packageName, R.layout.widget_mute_small_on).apply {
                setOnClickPendingIntent(android.R.id.background, broadcast(context, 20, ACTION_UNMUTE))
            }
        } else {
            RemoteViews(context.packageName, R.layout.widget_mute_small_off).apply {
                setBackground(circleBackground(context))
                setOnClickPendingIntent(android.R.id.background, broadcast(context, 21, ACTION_MUTE, 1))
            }
        }
        val wide = if (muted) {
            RemoteViews(context.packageName, R.layout.widget_mute_on).apply {
                setBackground(background(context))
                setTextViewText(R.id.until, label)
                setOnClickPendingIntent(android.R.id.background, broadcast(context, 20, ACTION_UNMUTE))
            }
        } else {
            RemoteViews(context.packageName, R.layout.widget_mute_off).apply {
                setBackground(background(context))
                setOnClickPendingIntent(R.id.toggle, broadcast(context, 21, ACTION_MUTE, 1))
                setOnClickPendingIntent(R.id.hour1, broadcast(context, 22, ACTION_MUTE, 1))
                setOnClickPendingIntent(R.id.hour8, broadcast(context, 23, ACTION_MUTE, 8))
            }
        }
        return RemoteViews(mapOf(SizeF(40f, 40f) to small, SizeF(180f, 40f) to wide))
    }

    // "fino alle 15:30", oppure "fino a domani alle 03:30" se il silenzio finisce dopo la mezzanotte.
    private fun formatUntil(until: Long): String {
        val time = java.time.Instant.ofEpochMilli(until).atZone(java.time.ZoneId.systemDefault())
        val hour = time.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ITALIAN))
        return if (time.toLocalDate() == LocalDate.now()) tr(R.string.fino_alle, hour) else tr(R.string.fino_a, tr(R.string.domani_alle, hour))
    }
}

// Un numero fatto di puntini, come i caratteri Ndot, disegnato come immagine perché i widget
// non possono usare caratteri propri. È bianco: il colore del testo glielo dà il widget, così segue il tema.
private fun dotNumber(text: String, heightPx: Int): Bitmap {
    val pitch = (heightPx / 7f).coerceAtLeast(2f)
    val gap = 1
    val columns = text.length * (5 + gap) - gap
    val bitmap = Bitmap.createBitmap((columns * pitch).toInt().coerceAtLeast(1), (7 * pitch).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    text.forEachIndexed { index, char ->
        val glyph = DotFont[char] ?: return@forEachIndexed
        glyph.forEachIndexed { row, line ->
            line.forEachIndexed { col, c ->
                if (c == '#') {
                    val x = (index * (5 + gap) + col + 0.5f) * pitch
                    val y = (row + 0.5f) * pitch
                    canvas.drawCircle(x, y, pitch * 0.38f, paint)
                }
            }
        }
    }
    return bitmap
}

class UnreadWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        // Si assicura che l'app sia viva per tenere aggiornato il numero, poi disegna con l'ultimo noto.
        (context.applicationContext as NtnGramApp).widgetHost.start()
        Widgets.updateAll(context)
    }
}

class MuteWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        Widgets.updateAll(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // Il widget è esposto ad Android: qui si ridisegna soltanto. I comandi stanno in MuteActionReceiver.
        if (intent.action == ACTION_EXPIRED) Widgets.updateAll(context)
    }
}

// I pulsanti del widget Silenzia. Non è esposto: le altre app non possono silenziare né riattivare.
class MuteActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val mute = (context.applicationContext as NtnGramApp).mute
        when (intent.action) {
            ACTION_MUTE -> mute.muteFor(intent.getIntExtra(EXTRA_HOURS, 1))
            ACTION_UNMUTE -> mute.clear()
            else -> return
        }
        Diag.log("Silenzia: ${if (mute.isMuted()) "acceso" else "spento"}")
        Widgets.updateAll(context)
    }
}

class FavoritesWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        (context.applicationContext as NtnGramApp).widgetHost.start()
        Widgets.updateAll(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetStore.remove(context, it) }
    }
}

class WriteWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        Widgets.updateAll(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetStore.remove(context, it) }
    }
}

// Tiene i widget allineati: a ogni cambio della lista chat riscrive il numero, a ogni cambio del
// silenzio ridisegna. Vive quanto il processo, come gli altri "host".
// Al posto del numero: il primo account ancora collegato.
internal const val EXTRA_FIRST_ACCOUNT = -2

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class WidgetHost(private val app: NtnGramApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false

    @Synchronized
    fun start() {
        if (started) return
        started = true
        scope.launch {
            // Il numero dei non letti è quello del primo account ancora collegato.
            app.accounts.shown.flatMapLatest { slots -> (slots.firstOrNull() ?: app.accounts.first).telegram.chats }
                .map { chats -> chats.count { it.isToRead() } }.distinctUntilChanged().collect { toRead ->
                    WidgetData.save(app, toRead)
                    Widgets.updateAll(app)
                }
        }
        scope.launch { app.mute.until.collect { Widgets.updateAll(app) } }
        // Entrati in Telegram i widget tornano a mostrare le chat.
        scope.launch {
            app.accounts.active.flatMapLatest { it.telegram.status }.map { it.authorization }.distinctUntilChanged().collect {
                if (it == Authorization.Ready && !WidgetData.signedIn(app)) {
                    WidgetData.setSignedIn(app, true)
                    Widgets.updateAll(app)
                }
            }
        }
        // Le chat preferite: nome, numero dei non letti e foto, tenuti per i widget.
        scope.launch {
            app.accounts.shown.collectLatest { slots ->
                coroutineScope {
                    slots.forEach { slot ->
                        launch {
                            kotlinx.coroutines.flow.combine(slot.telegram.chats, slot.telegram.archivedChats, slot.telegram.files) { _, _, _ -> }
                                .collect { refreshChats(slot) }
                        }
                    }
                }
            }
        }
    }

    // Foto richieste e non ancora arrivate: finché mancano si vede l'iniziale.
    private val requested = HashSet<Pair<Int, Int>>()

    // Riscrive lo stato delle chat scelte nei widget e, se è cambiato, ridisegna.
    fun refreshChats() = app.accounts.shown.value.forEach(::refreshChats)

    @Synchronized
    private fun refreshChats(slot: AccountSlot) {
        val watched = WidgetStore.watched(app, slot.number)
        if (watched.isEmpty()) return
        val telegram = slot.telegram
        val all = telegram.chats.value + telegram.archivedChats.value
        val files = telegram.files.value
        var changed = false
        watched.forEach { id ->
            val chat = all.firstOrNull { it.id == id } ?: return@forEach
            val photo = chat.photo
            val path = if (photo != null && app.avatars.photos.value) {
                files[photo.fileId]?.path.also { if (it == null && requested.add(slot.number to photo.fileId)) telegram.download(photo.fileId, 16) }
            } else {
                null
            }
            val now = WidgetChat(id, chat.title, chat.unreadCount, chat.mentionCount > 0, path)
            if (WidgetStore.chat(app, slot.number, id) != now) {
                WidgetStore.saveChat(app, slot.number, now)
                changed = true
            }
        }
        if (changed) Widgets.updateAll(app)
    }
}
