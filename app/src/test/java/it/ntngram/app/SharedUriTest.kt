package it.ntngram.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedUriTest {
    private val app = "it.ntngram.app"

    @Test
    fun altreApp() {
        assertTrue(isFromAnotherApp("content", "media", app))
        assertTrue(isFromAnotherApp("content", "com.google.android.apps.photos.contentprovider", app))
        assertTrue(isFromAnotherApp("content", "0@media", app))
    }

    @Test
    fun fileNostri() {
        assertFalse(isFromAnotherApp("file", null, app))
        assertFalse(isFromAnotherApp("content", "it.ntngram.app.files", app))
        assertFalse(isFromAnotherApp("content", "0@it.ntngram.app.files", app))
        assertFalse(isFromAnotherApp("content", null, app))
        assertFalse(isFromAnotherApp(null, "media", app))
    }
}
