package it.ntngram.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

// Il turno di chi suona, gestito da Android: quando parte un vocale o un video la musica delle altre app
// si ferma e poi riprende, e chi stava suonando dentro NTN-Gram va in pausa. onLost: il turno è passato ad altri.
class AudioFocus(context: Context, speech: Boolean, private val exclusive: Boolean = false, private val onLost: () -> Unit) {
    private val manager = context.getSystemService(AudioManager::class.java)

    val attributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(if (speech) AudioAttributes.CONTENT_TYPE_SPEECH else AudioAttributes.CONTENT_TYPE_MOVIE)
        .build()

    private val request = AudioFocusRequest
        .Builder(if (exclusive) AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener({ change -> if (change < 0) onLost() }, Handler(Looper.getMainLooper()))
        .build()

    fun request() {
        manager?.requestAudioFocus(request)
    }

    fun release() {
        manager?.abandonAudioFocusRequest(request)
    }
}
