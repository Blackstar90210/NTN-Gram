package it.ntngram.app.tdlib

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

// Nei gruppi molto attivi TDLib manda decine di aggiornamenti al secondo: invece di
// ricalcolare lo stato a ognuno, si aspetta un attimo e lo si ricalcola una volta sola.
internal class Coalescer(private val delayMillis: Long, private val action: () -> Unit) {
    private var scheduled = false

    @Synchronized
    fun request() {
        if (scheduled) return
        scheduled = true
        timer.schedule({
            synchronized(this) { scheduled = false }
            action()
        }, delayMillis, TimeUnit.MILLISECONDS)
    }

    private companion object {
        val timer: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "ntngram-aggiornamenti").apply { isDaemon = true }
        }
    }
}
