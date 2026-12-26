package it.ntngram.app

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Un link di Telegram (t.me, tg://) toccato fuori dall'app, da aprire appena l'accesso è pronto.
object LinkRequest {
    private val _url = MutableStateFlow<String?>(null)
    val url: StateFlow<String?> = _url.asStateFlow()

    fun request(url: String) {
        _url.value = url
    }

    fun consume() {
        _url.value = null
    }
}

// "Condividi con NTN-Gram" da un'altra app: prima si sceglie la chat, poi il testo o
// l'immagine arrivano nella barra di scrittura di quella chat, pronti da inviare.
object ShareRequest {
    data class Payload(val text: String?, val image: Uri?)

    private val _payload = MutableStateFlow<Payload?>(null)
    val payload: StateFlow<Payload?> = _payload.asStateFlow()

    // La chat scelta; null finché si sta ancora scegliendo.
    private val _target = MutableStateFlow<Long?>(null)
    val target: StateFlow<Long?> = _target.asStateFlow()

    fun start(payload: Payload) {
        _payload.value = payload
        _target.value = null
    }

    fun choose(chatId: Long) {
        _target.value = chatId
    }

    fun clear() {
        _payload.value = null
        _target.value = null
    }
}

// Link che NTN-Gram apre da solo: t.me, telegram.me e tg://.
fun isTelegramLink(url: String): Boolean =
    Regex("^(?:https?://)?(?:www\\.)?(?:t\\.me|telegram\\.me|telegram\\.dog)(?:/|$)|^tg:", RegexOption.IGNORE_CASE)
        .containsMatchIn(url.trim())
