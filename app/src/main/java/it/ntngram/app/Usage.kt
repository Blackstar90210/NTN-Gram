package it.ntngram.app

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

// I numeri di oggi che Manutenzione mostra per capire cosa pesa sulla batteria: quanti push sono arrivati,
// quanto tempo la rete di TDLib è rimasta accesa e per quanto il telefono è stato tenuto sveglio.
// Solo contatori e durate, mai testi. Si azzerano a ogni nuovo giorno e si salvano sul telefono.
object Usage {
    data class Today(
        val pushes: Int,
        val pushDelayMs: Long,
        val wakeMs: Long,
        val networkMs: Long,
        val networkTimes: Int,
    ) {
        val averageDelayMs: Long get() = if (pushes == 0) 0 else pushDelayMs / pushes
    }

    private lateinit var prefs: android.content.SharedPreferences
    private var networkSince = 0L
    private val _version = MutableStateFlow(0)

    // Cambia a ogni aggiornamento: Manutenzione lo guarda per ridisegnarsi.
    val version: StateFlow<Int> = _version.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("consumo", Context.MODE_PRIVATE)
    }

    // Un push elaborato: ritardo tra Google e l'app, e quanto il telefono è rimasto sveglio per lui.
    @Synchronized
    fun push(delayMs: Long, wakeMs: Long) {
        roll()
        prefs.edit()
            .putInt(PUSHES, prefs.getInt(PUSHES, 0) + 1)
            .putLong(DELAY, prefs.getLong(DELAY, 0) + delayMs.coerceAtLeast(0))
            .putLong(WAKE, prefs.getLong(WAKE, 0) + wakeMs)
            .apply()
        _version.value++
    }

    @Synchronized
    fun networkOn() {
        roll()
        if (networkSince != 0L) return
        networkSince = SystemClock.elapsedRealtime()
        prefs.edit().putInt(TIMES, prefs.getInt(TIMES, 0) + 1).apply()
        _version.value++
    }

    @Synchronized
    fun networkOff() {
        if (networkSince == 0L) return
        roll()
        prefs.edit().putLong(NETWORK, prefs.getLong(NETWORK, 0) + (SystemClock.elapsedRealtime() - networkSince)).apply()
        networkSince = 0L
        _version.value++
    }

    @Synchronized
    fun today(): Today {
        roll()
        val running = if (networkSince != 0L) SystemClock.elapsedRealtime() - networkSince else 0L
        return Today(
            pushes = prefs.getInt(PUSHES, 0),
            pushDelayMs = prefs.getLong(DELAY, 0),
            wakeMs = prefs.getLong(WAKE, 0),
            networkMs = prefs.getLong(NETWORK, 0) + running,
            networkTimes = prefs.getInt(TIMES, 0),
        )
    }

    // Cambiato giorno: i contatori ripartono da zero.
    private fun roll() {
        val day = LocalDate.now().toString()
        if (prefs.getString(DAY, null) != day) {
            prefs.edit().clear().putString(DAY, day).apply()
            if (networkSince != 0L) {
                networkSince = SystemClock.elapsedRealtime()
                prefs.edit().putInt(TIMES, 1).apply()
            }
        }
    }

    private const val DAY = "giorno"
    private const val PUSHES = "push"
    private const val DELAY = "ritardo"
    private const val WAKE = "sveglio"
    private const val NETWORK = "rete"
    private const val TIMES = "accensioni"
}

// "Risparmio batteria", un interruttore per tutta l'app. Acceso: niente download automatici (AutoDownload),
// GIF e sticker fermi (MediaViews, StickerViews), Glyph Matrix spenta (NotificationHost), tema scuro
// (appInDarkTheme) e schermo a 60 Hz (MainActivity). Le scelte dell'utente non si toccano: tornano spegnendolo.
class BatterySaver(context: Context) {
    private val prefs = context.getSharedPreferences("risparmio", Context.MODE_PRIVATE)
    private val _on = MutableStateFlow(prefs.getBoolean(KEY, false))
    val on: StateFlow<Boolean> = _on.asStateFlow()

    fun set(value: Boolean) {
        prefs.edit().putBoolean(KEY, value).apply()
        _on.value = value
    }

    private companion object {
        const val KEY = "attivo"
    }
}
