package it.ntngram.app

import it.ntngram.app.tdlib.Managed
import it.ntngram.app.tdlib.ManagedKind
import org.junit.Assert.assertEquals
import org.junit.Test

class ManagedPinsTest {
    private fun item(id: Long, kind: ManagedKind) = Managed(id, kind, "Prova", null, 0, true)

    @Test
    fun `le fissate seguono l'ordine scelto e le altre restano dove sono`() {
        val all = listOf(item(-1, ManagedKind.Channel), item(-2, ManagedKind.Group), item(3, ManagedKind.Bot))
        val (pinned, others) = splitPinned(all, listOf(3, 99, -1))
        assertEquals(listOf(3L, -1L), pinned.map { it.id })
        assertEquals(listOf(-2L), others.map { it.id })
    }

    @Test
    fun `riordinando non si perdono quelle che non si vedono`() {
        assertEquals(listOf(-1L, 3L, 99L), reorderedPins(listOf(3, 99, -1), listOf(-1, 3)))
    }

    @Test
    fun `un gruppo diventato supergruppo resta al suo posto`() {
        assertEquals(listOf(3L, -100L, -1L), replacedPin(listOf(3, -2, -1), -2, -100))
        assertEquals(listOf(3L, -1L), replacedPin(listOf(3, -1), -2, -100))
    }

    @Test
    fun `un elenco salvato male non blocca niente`() {
        assertEquals(listOf(5L, -7L), decodePins("5,x,-7,5"))
        assertEquals(emptyList<Long>(), decodePins(null))
    }
}
