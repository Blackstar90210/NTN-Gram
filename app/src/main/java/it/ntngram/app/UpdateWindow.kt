package it.ntngram.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

// A che punto è l'aggiornamento.
sealed interface UpdateStep {
    val release: Release

    data class Offer(override val release: Release) : UpdateStep
    data class Loading(override val release: Release, val loaded: Long) : UpdateStep
    // Scaricato: la parola passa ad Android.
    data class Ready(override val release: Release) : UpdateStep
    data class Failed(override val release: Release, val loaded: Long) : UpdateStep
}

// La finestra dell'aggiornamento. Si può chiudere mentre si scarica: lo scaricamento continua, e cercando
// di nuovo gli aggiornamenti la finestra torna. "turn" cambia ogni volta che deve ricomparire da capo.
data class UpdateWindow(val step: UpdateStep? = null, val shown: Boolean = false, val turn: Int = 0)

class UpdateSteps {
    private val _window = MutableStateFlow(UpdateWindow())
    val window = _window.asStateFlow()

    fun offer(release: Release) = open(UpdateStep.Offer(release))

    fun start(release: Release) = open(UpdateStep.Loading(release, 0L))

    fun progress(loaded: Long) = _window.update {
        val step = it.step
        if (step is UpdateStep.Loading) it.copy(step = step.copy(loaded = loaded)) else it
    }

    // A finestra chiusa non serve ricomparire: arriva comunque la richiesta di Android.
    fun ready() = _window.update {
        val step = it.step
        if (step is UpdateStep.Loading && it.shown) it.copy(step = UpdateStep.Ready(step.release)) else it.closed()
    }

    // Risponde se l'errore si vede nella finestra; altrimenti va detto in un altro modo.
    fun failed(): Boolean {
        _window.update {
            val step = it.step
            if (step is UpdateStep.Loading && it.shown) it.copy(step = UpdateStep.Failed(step.release, step.loaded)) else it.closed()
        }
        return _window.value.step is UpdateStep.Failed
    }

    // Chiusa da chi usa l'app: solo lo scaricamento resta in corso.
    fun hide() = _window.update { if (it.step is UpdateStep.Loading) it.copy(shown = false) else it.closed() }

    // Riapre la finestra di uno scaricamento in corso; falso se non ce n'è nessuno.
    fun reopen(): Boolean {
        if (_window.value.step !is UpdateStep.Loading) return false
        _window.update { if (it.step is UpdateStep.Loading && !it.shown) it.copy(shown = true, turn = it.turn + 1) else it }
        return true
    }

    // Android ha finito, bene o male. Uno scaricamento cominciato nel frattempo non si tocca.
    fun finished() = _window.update { if (it.step is UpdateStep.Ready) it.closed() else it }

    fun clear() = _window.update { it.closed() }

    private fun open(step: UpdateStep) = _window.update { UpdateWindow(step, shown = true, turn = it.turn + 1) }

    private fun UpdateWindow.closed() = copy(step = null, shown = false)
}
