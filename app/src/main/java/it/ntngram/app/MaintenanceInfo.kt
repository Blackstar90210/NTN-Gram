package it.ntngram.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Cosa mostra Impostazioni › Manutenzione oltre alle notifiche (NotificationCheck):
// la rete di TDLib, l'ultimo collegamento e l'ultima accensione della Glyph Matrix.
// Solo in memoria: si azzera quando il processo si chiude.
object MaintenanceInfo {
    data class State(
        val networkOn: Boolean = true,
        val connectedAt: Long = 0,
        val glyphAt: Long = 0,
        val glyphChat: String = "",
        // I punti accesi l'ultima volta, e se erano la foto o l'iniziale.
        val glyphFrame: IntArray? = null,
        val glyphPhoto: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun network(on: Boolean) = update { it.copy(networkOn = on) }

    fun connected() = update { it.copy(connectedAt = System.currentTimeMillis()) }

    fun glyph(chat: String, frame: IntArray, photo: Boolean) = update {
        it.copy(glyphAt = System.currentTimeMillis(), glyphChat = chat, glyphFrame = frame, glyphPhoto = photo)
    }

    private fun update(change: (State) -> State) {
        synchronized(this) { _state.value = change(_state.value) }
    }
}
