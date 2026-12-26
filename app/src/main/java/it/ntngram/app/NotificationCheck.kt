package it.ntngram.app

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TEST_NOTIFICATION_ID = 2

// Cosa è successo alle notifiche, mostrato in Impostazioni › Notifiche
// per capire dove si fermano: Telegram non le manda, l'app non le mostra o Android le nasconde.
object NotificationCheck {
    data class State(
        val fromTelegram: Long = 0,
        val fromTelegramCount: Int = 0,
        val shown: Long = 0,
        val shownChat: String = "",
        val error: String = "",
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun fromTelegram(groups: Int) = update { it.copy(fromTelegram = now(), fromTelegramCount = groups) }

    fun shown(chat: String) = update { it.copy(shown = now(), shownChat = chat) }

    fun failed(where: String, error: Throwable) =
        update { it.copy(error = "${checkTime(now())} · $where: ${error::class.java.simpleName} ${error.message.orEmpty()}".trim()) }

    private fun update(change: (State) -> State) {
        synchronized(this) { _state.value = change(_state.value) }
    }

    private fun now() = System.currentTimeMillis()
}

fun checkTime(millis: Long): String =
    if (millis == 0L) tr(R.string.mai) else SimpleDateFormat("dd/MM HH:mm:ss", Locale.ITALY).format(Date(millis))

// Una notifica finta sulla stessa categoria dei messaggi: se non compare, la blocca Android.
fun postTestNotification(context: Context) {
    createMessageChannels(context)
    val notification = Notification.Builder(context, CHANNEL_MESSAGES)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(tr(R.string.notifica_di_prova))
        .setContentText(tr(R.string.se_la_vedi_android_mostra))
        .setCategory(Notification.CATEGORY_MESSAGE)
        .setAutoCancel(true)
        .setContentIntent(
            PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
        )
        .build()
    runCatching { context.getSystemService(NotificationManager::class.java).notify(TEST_NOTIFICATION_ID, notification) }
        .onFailure { NotificationCheck.failed("prova", it) }
}

// La categoria "Messaggi" di Android: spenta a mano o assente.
fun messageChannelOn(context: Context): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java)
    val channel = manager.getNotificationChannel(CHANNEL_MESSAGES) ?: return false
    return manager.areNotificationsEnabled() && channel.importance != NotificationManager.IMPORTANCE_NONE
}
