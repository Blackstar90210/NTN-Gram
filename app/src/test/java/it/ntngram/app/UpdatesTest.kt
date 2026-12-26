package it.ntngram.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test
    fun numeroDiBuild() {
        assertEquals(152, buildOfAsset("NTN-Gram-build-152.apk"))
        assertNull(buildOfAsset("tdlib.zip"))
        assertNull(buildOfAsset("NTN-Gram-build-152-pc-abc.apk"))
        assertNull(buildOfAsset("NTN-Gram-build-.apk"))
    }

    @Test
    fun soloLeNostreRelease() {
        assertTrue(isOurDownload("https://github.com/Blackstar90210/NTN-Gram/releases/download/v1/a.apk"))
        assertFalse(isOurDownload("http://github.com/Blackstar90210/NTN-Gram/releases/download/v1/a.apk"))
        assertFalse(isOurDownload("https://github.com/altro/NTN-Gram/releases/download/v1/a.apk"))
    }
}
