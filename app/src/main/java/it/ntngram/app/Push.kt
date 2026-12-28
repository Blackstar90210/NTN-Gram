package it.ntngram.app

import it.ntngram.app.tdlib.pushReceiver
import android.os.PowerManager
import android.os.SystemClock
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import it.ntngram.app.tdlib.Diag
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// Le notifiche push di Firebase. Telegram avvisa Google, Google sveglia l'app, e l'app
// passa il push a TDLib, che lo decifra e prepara le notifiche.
object Push {

    // I dati di Firebase arrivano da google-services.json, che la compilazione prende dai
    // segreti di GitHub. Senza quel file i push restano spenti e l'app funziona come prima.
    val configured: Boolean get() = BuildConfig.FIREBASE_APP_ID.isNotEmpty()

    fun start(app: NtnGramApp) {
        if (!configured) {
            Diag.log("Push: Firebase non configurato in questa build")
            return
        }
        try {
            if (FirebaseApp.getApps(app).isEmpty()) {
                FirebaseApp.initializeApp(
                    app,
                    FirebaseOptions.Builder()
                        .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                        .setApiKey(BuildConfig.FIREBASE_API_KEY)
                        .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                        .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                        .build(),
                )
            }
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { token ->
                    Diag.log("Push: token ottenuto")
                    app.accounts.registerPush(token)
                }
                .addOnFailureListener { Diag.log("Push: token non ottenuto (${it.javaClass.simpleName})") }
        } catch (e: Exception) {
            Diag.log("Push: avvio non riuscito (${e.javaClass.simpleName})")
        }
    }
}

class PushService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        Diag.log("Push: nuovo token")
        (application as NtnGramApp).accounts.registerPush(token)
    }

    // Android dà una ventina di secondi a questo metodo: finché non ritorna il processo resta
    // sveglio. Se ritornasse subito, Android lo metterebbe in pausa mentre TDLib sta ancora
    // preparando la notifica, che arriverebbe in ritardo.
    override fun onMessageReceived(message: RemoteMessage) {
        val app = application as NtnGramApp
        val started = SystemClock.elapsedRealtime()
        val delay = if (message.sentTime > 0) System.currentTimeMillis() - message.sentTime else 0L
        Diag.log("Push: ricevuto, partito da Google $delay ms fa")
        val lock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ntngram:push")
        lock.acquire(WAIT_MS + 5_000)
        val payload = JSONObject()
        message.data.forEach { (key, value) -> payload.put(key, value) }
        payload.put("google.sent_time", message.sentTime)
        val text = payload.toString()
        // Con più account Telegram dice a quale è destinato; gli altri non si svegliano.
        val here = app.accounts.shown.value
        val signedIn = here.filter { it.userId != 0L }.ifEmpty { here }
        val slots = if (signedIn.size > 1) pushTargets(signedIn, pushReceiver(text)) { it.pushReceiver } else signedIn
        // La rete si accende per elaborare il push e si spegne subito dopo.
        slots.forEach { app.network.acquire("push in arrivo", it) }
        try {
            app.notificationHost.start()
            val done = CountDownLatch(slots.size)
            slots.forEach { slot -> slot.telegram.processPush(text, delay) { done.countDown() } }
            val finished = done.await(WAIT_MS, TimeUnit.MILLISECONDS)
            // Le notifiche passano da un flusso: un attimo perché escano prima di tornare.
            // Chi usa la Glyph Matrix aspetta un po' di più: il suo collegamento parte con il processo.
            if (finished) Thread.sleep(if (slots.any { it.glyphChats.ids.value.isNotEmpty() } && !app.saver.on.value) 4_000 else 1_500)
            Diag.log("Push: gestito in ${SystemClock.elapsedRealtime() - started} ms (finito: $finished)")
        } finally {
            Usage.push(delay, SystemClock.elapsedRealtime() - started)
            slots.forEach { app.network.release(NetworkGate.PUSH_GRACE_MS, tr(R.string.push_gestito), it) }
            if (lock.isHeld) lock.release()
        }
    }

    private companion object {
        const val WAIT_MS = 15_000L
    }
}
