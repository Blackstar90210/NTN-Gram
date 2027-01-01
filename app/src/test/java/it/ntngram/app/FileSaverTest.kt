package it.ntngram.app

import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.Media
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileSaverTest {
    private fun name(original: String) = savedFileName(original, "ripiego.bin")

    private fun file(name: String, type: String) = Media(null, 1, null, 0, 0, 0, name, type, 10)

    @Test
    fun `il nome originale resta uguale`() {
        assertEquals("Relazione finale (2).pdf", name("Relazione finale (2).pdf"))
        assertEquals("archivio.tar.gz", name("archivio.tar.gz"))
        assertEquals("LEGGIMI", name("LEGGIMI"))
        assertEquals("टिकट.pdf", name("टिकट.pdf"))
    }

    @Test
    fun `niente percorsi, caratteri vietati o file nascosti`() {
        assertEquals("note.txt", name("../../Android/note.txt"))
        assertEquals("note.txt", name("C:\\cartella\\note.txt"))
        assertEquals("ab.txt", name("a:*?b.txt"))
        assertEquals("nomedia", name(".nomedia"))
    }

    @Test
    fun `i caratteri invisibili non mascherano un APK`() {
        val shown = name("foto\u202Efdp.apk")
        assertEquals("fotofdp.apk", shown)
        assertTrue(isApk(shown, ""))
        assertTrue(isApk(name("gioco.apk. "), ""))
        assertTrue(isApk(name("gioco.a\u200Bpk"), ""))
    }

    @Test
    fun `un nome vuoto usa il ripiego`() {
        assertEquals("ripiego.bin", name(""))
        assertEquals("ripiego.bin", name(" .. "))
    }

    @Test
    fun `un nome lungo si taglia prima dell'estensione e senza spezzare le emoji`() {
        val long = name("a".repeat(400) + ".pdf")
        assertEquals(180, long.toByteArray().size)
        assertTrue(long.endsWith(".pdf"))
        val emoji = name("\uD83D\uDE00".repeat(100) + ".txt")
        assertTrue(emoji.toByteArray().size <= 180)
        assertEquals(0, (emoji.length - 4) % 2)
    }

    @Test
    fun `in Download solo i file che l'app non mostra da se'`() {
        assertTrue(goesToDownloads(ContentKind.File, file("a.pdf", "application/pdf")))
        assertTrue(goesToDownloads(ContentKind.File, file("a.zip", "application/zip")))
        assertTrue(goesToDownloads(ContentKind.File, file("a.txt", "text/plain")))
        assertFalse(goesToDownloads(ContentKind.File, file("a.jpg", "image/jpeg")))
        assertFalse(goesToDownloads(ContentKind.File, file("a.mp4", "video/mp4")))
        assertFalse(goesToDownloads(ContentKind.Voice, file("", "audio/ogg")))
        assertFalse(goesToDownloads(ContentKind.File, null))
    }
}
