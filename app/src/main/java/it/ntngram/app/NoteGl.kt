package it.ntngram.app

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

// Disegna i fotogrammi della fotocamera in un cerchio, su due superfici: il video e lo schermo.
// Fuori dal cerchio è nero, come chiede Telegram. Tutto va chiamato dallo stesso thread.
internal class NoteGl {
    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val config: EGLConfig
    private val context: android.opengl.EGLContext

    // Una superficie da un punto: serve solo a tenere attivo il disegno quando non c'è altro.
    private val idle: EGLSurface
    private var video: EGLSurface? = null
    private var screen: EGLSurface? = null
    private var screenTexture: SurfaceTexture? = null

    private val program: Int
    val texture: Int
    private val quad = floats(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    private val corners = floats(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)
    private val turn = FloatArray(16)
    private val crop = FloatArray(16)

    init {
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "EGL" }
        val wanted = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGLExt.EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE,
        )
        val found = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, wanted, 0, found, 0, 1, count, 0) && count[0] > 0) { "EGL config" }
        config = found[0]!!
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        idle = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        prepare()
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER, VERTEX))
        GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT))
        GLES20.glLinkProgram(program)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
        check(linked[0] != 0) { "GL" }
        val names = IntArray(1)
        GLES20.glGenTextures(1, names, 0)
        texture = names[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        listOf(
            GLES20.GL_TEXTURE_MIN_FILTER to GLES20.GL_LINEAR,
            GLES20.GL_TEXTURE_MAG_FILTER to GLES20.GL_LINEAR,
            GLES20.GL_TEXTURE_WRAP_S to GLES20.GL_CLAMP_TO_EDGE,
            GLES20.GL_TEXTURE_WRAP_T to GLES20.GL_CLAMP_TO_EDGE,
        ).forEach { (name, value) -> GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, name, value) }
    }

    fun prepare() {
        check(EGL14.eglMakeCurrent(display, idle, idle, context)) { "EGL current" }
    }

    // La superficie del video; null quando la registrazione è finita.
    fun encodeTo(surface: Surface?) {
        prepare()
        video?.let { EGL14.eglDestroySurface(display, it) }
        video = surface?.let { window(it) }
    }

    fun showOn(target: SurfaceTexture) {
        hide(screenTexture)
        screen = window(target)
        screenTexture = target
    }

    fun hide(target: SurfaceTexture?) {
        if (target == null || target !== screenTexture) return
        prepare()
        screen?.let { EGL14.eglDestroySurface(display, it) }
        screen = null
        screenTexture = null
    }

    // width e height: l'immagine come si vede col telefono dritto. rotation: come è girato lo schermo adesso.
    fun draw(source: SurfaceTexture, width: Int, height: Int, rotation: Int, flipVideo: Boolean, stamp: Long) {
        source.getTransformMatrix(crop)
        video?.let { surface ->
            paint(surface, width, height, rotation, flipVideo)
            EGLExt.eglPresentationTimeANDROID(display, surface, stamp)
            EGL14.eglSwapBuffers(display, surface)
        }
        screen?.let { surface ->
            paint(surface, width, height, rotation, flip = false)
            // Lo schermo non deve mai far aspettare il video.
            EGL14.eglSwapInterval(display, 0)
            EGL14.eglSwapBuffers(display, surface)
        }
    }

    fun release() {
        runCatching { hide(screenTexture) }
        runCatching { encodeTo(null) }
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, idle)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
    }

    private fun window(target: Any): EGLSurface =
        EGL14.eglCreateWindowSurface(display, config, target, intArrayOf(EGL14.EGL_NONE), 0)
            .also { check(it != EGL14.EGL_NO_SURFACE) { "EGL superficie" } }

    private fun paint(surface: EGLSurface, width: Int, height: Int, rotation: Int, flip: Boolean) {
        check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "EGL current" }
        val size = IntArray(2)
        EGL14.eglQuerySurface(display, surface, EGL14.EGL_WIDTH, size, 0)
        EGL14.eglQuerySurface(display, surface, EGL14.EGL_HEIGHT, size, 1)
        GLES20.glViewport(0, 0, size[0], size[1])
        noteTransform(turn, width, height, rotation, flip)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uCam"), 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uTurn"), 1, false, turn, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uCrop"), 1, false, crop, 0)
        points("aPos", quad)
        points("aTex", corners)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun points(name: String, values: FloatBuffer) {
        val at = GLES20.glGetAttribLocation(program, name)
        GLES20.glEnableVertexAttribArray(at)
        GLES20.glVertexAttribPointer(at, 2, GLES20.GL_FLOAT, false, 0, values)
    }

    private fun shader(type: Int, source: String): Int {
        val id = GLES20.glCreateShader(type)
        GLES20.glShaderSource(id, source)
        GLES20.glCompileShader(id)
        return id
    }

    private fun floats(vararg values: Float): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(values).apply { position(0) }

    private companion object {
        const val VERTEX = """
            attribute vec2 aPos;
            attribute vec2 aTex;
            uniform mat4 uTurn;
            uniform mat4 uCrop;
            varying vec2 vAt;
            varying vec2 vTex;
            void main() {
                gl_Position = uTurn * vec4(aPos, 0.0, 1.0);
                vAt = gl_Position.xy;
                vTex = (uCrop * vec4(aTex, 0.0, 1.0)).xy;
            }
        """
        const val FRAGMENT = """#extension GL_OES_EGL_image_external : require
            precision highp float;
            varying vec2 vAt;
            varying vec2 vTex;
            uniform samplerExternalOES uCam;
            void main() {
                // Appena oltre il bordo, che altrimenti si vedrebbe come un filo nero.
                gl_FragColor = dot(vAt, vAt) > 1.02 ? vec4(0.0, 0.0, 0.0, 1.0) : texture2D(uCam, vTex);
            }
        """
    }
}

// Riempie il cerchio con la parte centrale dell'immagine, girata come lo schermo e, se serve, a specchio.
private fun noteTransform(into: FloatArray, width: Int, height: Int, rotation: Int, flip: Boolean) {
    val side = minOf(width, height).toFloat()
    Matrix.setIdentityM(into, 0)
    Matrix.scaleM(into, 0, if (flip) -1f else 1f, 1f, 1f)
    Matrix.rotateM(into, 0, 90f * rotation, 0f, 0f, 1f)
    Matrix.scaleM(into, 0, width / side, height / side, 1f)
}
