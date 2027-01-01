package it.ntngram.app

import it.ntngram.app.tdlib.ContentKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTextTest {
    @Test
    fun `con l'opzione accesa il testo del vocale si vede`() {
        assertFalse(hidesVoiceText(ContentKind.Voice, "Arrivo tardi", voiceText = true))
    }

    @Test
    fun `con l'opzione spenta si nasconde nei vocali ricevuti`() {
        assertTrue(hidesVoiceText(ContentKind.Voice, "Arrivo tardi", voiceText = false))
    }

    @Test
    fun `nei propri vocali il testo resta`() {
        assertFalse(hidesVoiceText(ContentKind.Voice, "Arrivo tardi", voiceText = false, outgoing = true))
    }

    @Test
    fun `gli altri contenuti e i vocali senza testo non cambiano`() {
        assertFalse(hidesVoiceText(ContentKind.Text, "Ciao", voiceText = false))
        assertFalse(hidesVoiceText(ContentKind.Photo, "Il mare", voiceText = false))
        assertFalse(hidesVoiceText(ContentKind.Voice, "", voiceText = false))
    }
}
