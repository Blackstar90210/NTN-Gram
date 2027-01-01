package it.ntngram.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateStepsTest {
    private val release = Release(200, "2.0.0", "https://example.org/a.apk", 1_000, null)
    private val steps = UpdateSteps()
    private val step get() = steps.window.value.step
    private val shown get() = steps.window.value.shown

    @Test
    fun `dalla proposta alla richiesta di Android`() {
        steps.offer(release)
        assertEquals(UpdateStep.Offer(release), step)
        steps.hide()
        assertNull(step)
        steps.start(release)
        steps.progress(400)
        assertEquals(UpdateStep.Loading(release, 400), step)
        steps.ready()
        assertEquals(UpdateStep.Ready(release), step)
        steps.finished()
        assertNull(step)
        assertFalse(shown)
    }

    @Test
    fun `chiusa la finestra lo scaricamento continua e si puo riaprire`() {
        steps.start(release)
        val turn = steps.window.value.turn
        steps.hide()
        steps.progress(700)
        assertFalse(shown)
        assertEquals(UpdateStep.Loading(release, 700), step)
        assertTrue(steps.reopen())
        assertTrue(shown)
        assertEquals(turn + 1, steps.window.value.turn)
        assertEquals(UpdateStep.Loading(release, 700), step)
    }

    @Test
    fun `con la finestra gia aperta riaprire non la fa ripartire`() {
        steps.start(release)
        val turn = steps.window.value.turn
        assertTrue(steps.reopen())
        assertEquals(turn, steps.window.value.turn)
    }

    @Test
    fun `a finestra chiusa ne la fine ne l'errore la riaprono`() {
        steps.start(release)
        steps.hide()
        steps.ready()
        assertNull(step)
        steps.start(release)
        steps.hide()
        assertFalse(steps.failed())
        assertNull(step)
        assertFalse(steps.reopen())
    }

    @Test
    fun `l'errore si vede nella finestra e si puo riprovare`() {
        steps.start(release)
        steps.progress(550)
        assertTrue(steps.failed())
        assertEquals(UpdateStep.Failed(release, 550), step)
        val turn = steps.window.value.turn
        steps.hide()
        steps.start(release)
        assertEquals(UpdateStep.Loading(release, 0), step)
        assertEquals(turn + 1, steps.window.value.turn)
    }

    @Test
    fun `annullato non torna con gli ultimi byte arrivati`() {
        steps.start(release)
        steps.clear()
        steps.progress(900)
        steps.ready()
        assertNull(step)
        assertFalse(shown)
    }

    @Test
    fun `l'esito di un'installazione vecchia non chiude uno scaricamento nuovo`() {
        steps.start(release)
        steps.finished()
        assertEquals(UpdateStep.Loading(release, 0), step)
        assertTrue(shown)
    }
}
