package it.ntngram.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Se le notifiche dei messaggi sono attive.
class NotificationsSetting(context: Context) {
    private val prefs = context.getSharedPreferences("notifiche", Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY, true))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun set(value: Boolean) {
        prefs.edit().putBoolean(KEY, value).apply()
        _enabled.value = value
    }

    // A schermo bloccato la notifica dice solo "Nuovo messaggio". Scelta dell'utente: di base il testo si vede.
    private val _hideOnLock = MutableStateFlow(prefs.getBoolean(KEY_HIDE, false))
    val hideOnLock: StateFlow<Boolean> = _hideOnLock.asStateFlow()

    fun setHideOnLock(value: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE, value).putBoolean(KEY_ASKED, true).apply()
        _hideOnLock.value = value
    }

    // La domanda "mostrare il testo a schermo bloccato?" si fa una volta sola, dopo l'accesso.
    private val _askedLock = MutableStateFlow(prefs.getBoolean(KEY_ASKED, false))
    val askedLock: StateFlow<Boolean> = _askedLock.asStateFlow()

    fun markAsked() {
        prefs.edit().putBoolean(KEY_ASKED, true).apply()
        _askedLock.value = true
    }

    // "Esci": le scelte tornano com'erano all'installazione.
    fun reset() {
        prefs.edit().clear().apply()
        _enabled.value = true
        _hideOnLock.value = false
        _askedLock.value = false
    }

    private companion object {
        const val KEY = "attive"
        const val KEY_HIDE = "nascondi_schermo_bloccato"
        const val KEY_ASKED = "chiesto_schermo_bloccato"
    }
}

// Chat (e argomento, 0 se non c'è) da aprire chiesti da fuori, per esempio toccando una notifica.
object OpenChatRequest {
    // account: il numero dell'account, null se è quello in uso.
    data class Request(val chatId: Long, val topicId: Int, val messageId: Long = 0L, val account: Int? = null)

    private val _request = MutableStateFlow<Request?>(null)
    val request: StateFlow<Request?> = _request.asStateFlow()

    fun request(chatId: Long, topicId: Int = 0, messageId: Long = 0L, account: Int? = null) {
        _request.value = Request(chatId, topicId, messageId, account)
    }

    fun consume() {
        _request.value = null
    }
}
