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
// Una schermata la accende a tutti gli account; un push solo al suo, altrimenti gli altri risulterebbero collegati.
class NetworkGate(private val app: NtnGramApp) {

    private val handler = Handler(Looper.getMainLooper())

    // Chi tiene la rete di un account, o di tutti (slot null), e l'attesa prima di spegnerla.
    private class Hold {
        var holders = 0
        var switchOff: Runnable? = null
        val active get() = holders > 0 || switchOff != null
    }

    private val holds = HashMap<AccountSlot?, Hold>()
    private val on = HashMap<AccountSlot, Boolean>()
    private var anyOn: Boolean? = null

    // Parte spenta: la accende la prima schermata aperta o il primo push.
    @Synchronized
    fun start() {
        apply("avvio del processo")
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

    @Synchronized
    fun isOn(slot: AccountSlot): Boolean = holds[null]?.active == true || holds[slot]?.active == true

    @Synchronized
    fun acquire(reason: String, slot: AccountSlot? = null) {
        val hold = holds.getOrPut(slot) { Hold() }
        hold.holders++
        hold.switchOff?.let(handler::removeCallbacks)
        hold.switchOff = null
        apply(reason)
    }

    // Dopo graceMs, se nessun altro la tiene, la rete si spegne. Una breve attesa evita di
    // spegnerla tra una schermata e l'altra o ruotando il telefono.
    @Synchronized
    fun release(graceMs: Long, reason: String, slot: AccountSlot? = null) {
        val hold = holds[slot] ?: return
        hold.holders = (hold.holders - 1).coerceAtLeast(0)
        if (hold.holders > 0) return
        Diag.log("Rete: rilasciata ($reason), si spegne tra $graceMs ms")
        hold.switchOff?.let(handler::removeCallbacks)
        val off = object : Runnable {
            override fun run() = synchronized(this@NetworkGate) {
                if (hold.switchOff !== this) return@synchronized
                hold.switchOff = null
                if (slot != null) holds.remove(slot)
                apply("nessuno la usa")
            }
        }
        hold.switchOff = off
        handler.postDelayed(off, graceMs)
    }

    private fun apply(reason: String) {
        val slots = app.accounts.slots.value
        on.keys.retainAll(slots.toSet())
        slots.forEach { slot ->
            val value = isOn(slot)
            if (on.put(slot, value) != value) slot.telegram.setNetwork(value)
        }
        val any = on.values.any { it }
        if (any == anyOn) return
        anyOn = any
        MaintenanceInfo.network(any)
        if (any) Usage.networkOn() else Usage.networkOff()
        Diag.log("Rete: ${if (any) "accesa" else "spenta"} ($reason)")
    }

    companion object {
        const val SCREEN_GRACE_MS = 4_000L
        const val PUSH_GRACE_MS = 0L
    }
}
