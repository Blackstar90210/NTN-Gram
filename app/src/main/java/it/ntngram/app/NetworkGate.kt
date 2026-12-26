package it.ntngram.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import it.ntngram.app.tdlib.Diag

// Decide quando TDLib può usare la rete. Telegram manda i push solo ai telefoni che non
// risultano collegati: se TDLib resta connessa mentre l'app è in background, i push dopo il
// primo non arrivano più e le notifiche escono solo riaprendo l'app.
// La rete resta accesa finché c'è chi la tiene: una schermata aperta, o un push in elaborazione.
class NetworkGate(private val app: NtnGramApp) {

    private val handler = Handler(Looper.getMainLooper())
    private var holders = 0
    private var on: Boolean? = null
    private val switchOff = Runnable {
        synchronized(this) { if (holders == 0) apply(false, "nessuno la usa") }
    }

    // Parte spenta: la accende la prima schermata aperta o il primo push.
    fun start() {
        synchronized(this) { apply(false, "avvio del processo") }
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) = acquire("schermata aperta")
            override fun onActivityStopped(activity: Activity) = release(SCREEN_GRACE_MS, "schermata chiusa")
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    fun acquire(reason: String) {
        synchronized(this) {
            holders++
            handler.removeCallbacks(switchOff)
            apply(true, reason)
        }
    }

    // Dopo graceMs, se nessun altro la tiene, la rete si spegne. Una breve attesa evita di
    // spegnerla tra una schermata e l'altra o ruotando il telefono.
    fun release(graceMs: Long, reason: String) {
        synchronized(this) {
            holders = (holders - 1).coerceAtLeast(0)
            if (holders == 0) {
                Diag.log("Rete: rilasciata ($reason), si spegne tra $graceMs ms")
                handler.removeCallbacks(switchOff)
                handler.postDelayed(switchOff, graceMs)
            }
        }
    }

    private fun apply(value: Boolean, reason: String) {
        if (on == value) return
        on = value
        MaintenanceInfo.network(value)
        if (value) Usage.networkOn() else Usage.networkOff()
        Diag.log("Rete: ${if (value) "accesa" else "spenta"} ($reason)")
        app.telegram.setNetwork(value)
    }

    companion object {
        const val SCREEN_GRACE_MS = 4_000L
        const val PUSH_GRACE_MS = 0L
    }
}
