package it.ntngram.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import it.ntngram.app.tdlib.Diag

private const val CHANNEL_VOICE = "vocali"
private const val VOICE_TAG = "vocale"
// Android vuole un numero fisso per il servizio: diverso da quelli delle chat, che sono piccoli.
private const val VOICE_ID = 0x70CA1E
private const val ACTION_TOGGLE = "it.ntngram.app.VOCALE_PAUSA"
private const val ACTION_CLOSE = "it.ntngram.app.VOCALE_CHIUDI"

// La notifica del vocale che si ascolta, con pausa, ripresa e chiusura: Android la mostra anche tra
// i comandi multimediali e sulla schermata di blocco. Finché suona, un servizio tiene viva l'app.
// Tutto sul thread principale, come VoicePlayer.
class VoiceControls(private val app: NtnGramApp) {

    private val manager = app.getSystemService(NotificationManager::class.java)
    private var session: MediaSession? = null
    internal var service: VoiceService? = null

    // Una notifica rimasta da quando Android ha chiuso l'app: il suo vocale non c'è più.
    fun clearLeftover() = manager.cancel(VOICE_ID)

    // Il vocale è partito, si è fermato, è in pausa o è cambiato.
    fun changed() {
        val player = app.voicePlayer
        if (player.fileId == null || !app.voices.notification.value) {
            hide()
            return
        }
        val current = service
        if (!player.playing) {
            // In pausa la notifica resta ma si può scorrere via, e il servizio non serve.
            val notification = build()
            current?.finish(keepNotification = true)
            manager.notify(VOICE_ID, notification)
        } else if (current != null) {
            current.show(build())
        } else {
            val started = runCatching { app.startForegroundService(Intent(app, VoiceService::class.java)) }
            started.onFailure {
                Diag.log("Vocale: servizio non avviato (${it.javaClass.simpleName})")
                manager.notify(VOICE_ID, build())
            }
        }
    }

    private fun hide() {
        service?.finish(keepNotification = false)
        session?.release()
        session = null
        manager.cancel(VOICE_ID)
    }

    // Con il testo nascosto a schermo bloccato non si dice di chi è il vocale: i comandi multimediali
    // sono gli stessi a schermo bloccato e sbloccato.
    internal fun build(): Notification {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_VOICE, tr(R.string.vocali), NotificationManager.IMPORTANCE_LOW),
        )
        val player = app.voicePlayer
        val about = player.info
        val hidden = app.notificationsSetting.hideOnLock.value
        val chat = about?.chatTitle.orEmpty()
        val title = if (hidden) tr(R.string.vocale) else about?.sender ?: chat.ifBlank { tr(R.string.vocale) }
        val subtitle = if (hidden || about?.sender == null || about.sender == chat) "" else chat

        val current = session ?: newSession().also { session = it }
        current.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, player.durationMs.toLong())
                .build(),
        )
        current.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_STOP or PlaybackState.ACTION_SEEK_TO,
                )
                .setState(
                    if (player.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    player.positionMs.toLong(),
                    if (player.playing) player.speed else 0f,
                )
                .addCustomAction(ACTION_CLOSE, tr(R.string.chiudi), R.drawable.ic_voice_close)
                .build(),
        )
        current.isActive = true

        val builder = Notification.Builder(app, CHANNEL_VOICE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setOngoing(player.playing)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setDeleteIntent(broadcast(ACTION_CLOSE))
            .addAction(
                if (player.playing) action(R.drawable.ic_voice_pause, tr(R.string.pausa), ACTION_TOGGLE)
                else action(R.drawable.ic_voice_play, tr(R.string.riproduci), ACTION_TOGGLE),
            )
            .addAction(action(R.drawable.ic_voice_close, tr(R.string.chiudi), ACTION_CLOSE))
            .setStyle(Notification.MediaStyle().setMediaSession(current.sessionToken).setShowActionsInCompactView(0, 1))
        if (about != null) {
            builder.setContentIntent(
                PendingIntent.getActivity(
                    app,
                    VOICE_ID,
                    openChatIntent(app, about.chatId, about.topicId, about.messageId, app.accounts.active.value.number),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        }
        return builder.build()
    }

    private fun newSession() = MediaSession(app, VOICE_TAG).apply {
        setCallback(
            object : MediaSession.Callback() {
                override fun onPlay() {
                    if (!app.voicePlayer.playing) app.voicePlayer.pauseOrResume()
                }

                override fun onPause() {
                    if (app.voicePlayer.playing) app.voicePlayer.pauseOrResume()
                }

                override fun onStop() = app.voicePlayer.stop()

                override fun onSeekTo(pos: Long) {
                    val duration = app.voicePlayer.durationMs
                    if (duration > 0) app.voicePlayer.seekTo(pos.toFloat() / duration)
                }

                override fun onCustomAction(action: String, extras: Bundle?) {
                    if (action == ACTION_CLOSE) app.voicePlayer.stop()
                }
            },
            Handler(Looper.getMainLooper()),
        )
    }

    private fun action(icon: Int, label: String, name: String) =
        Notification.Action.Builder(Icon.createWithResource(app, icon), label, broadcast(name)).build()

    private fun broadcast(name: String): PendingIntent = PendingIntent.getBroadcast(
        app,
        VOICE_ID,
        Intent(app, VoiceActionReceiver::class.java).setAction(name),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

// I pulsanti della notifica, e lo scorrerla via.
class VoiceActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as NtnGramApp
        when (intent.action) {
            ACTION_TOGGLE -> app.voicePlayer.pauseOrResume()
            ACTION_CLOSE -> app.voicePlayer.stop()
        }
        if (app.voicePlayer.fileId == null) app.voiceControls.clearLeftover()
    }
}

// Tiene viva l'app mentre un vocale suona a schermo spento o con un'altra app davanti.
class VoiceService : Service() {

    private val app get() = applicationContext as NtnGramApp

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        app.voiceControls.service = this
        // Android pretende la notifica anche se nel frattempo il vocale è già finito.
        show(app.voiceControls.build())
        if (app.voicePlayer.fileId == null || !app.voicePlayer.playing) app.voiceControls.changed()
        return START_NOT_STICKY
    }

    internal fun show(notification: Notification) {
        runCatching { startForeground(VOICE_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) }
            .onFailure { Diag.log("Vocale: notifica non mostrata (${it.javaClass.simpleName})") }
    }

    internal fun finish(keepNotification: Boolean) {
        app.voiceControls.service = null
        stopForeground(if (keepNotification) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // L'app tolta dalle recenti: il vocale si ferma con lei.
    override fun onTaskRemoved(rootIntent: Intent?) = app.voicePlayer.stop()

    override fun onDestroy() {
        if (app.voiceControls.service === this) app.voiceControls.service = null
    }
}
