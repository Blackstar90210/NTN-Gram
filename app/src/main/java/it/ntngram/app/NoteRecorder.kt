package it.ntngram.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import it.ntngram.app.tdlib.Diag
import java.io.File
import java.util.concurrent.Executor

// La registrazione dei videomessaggi, con gli strumenti di Android: la fotocamera disegna su una trama, che
// NoteGl ritaglia in tondo e copia sia sullo schermo sia nel video. Così si può cambiare fotocamera a metà.

// Telegram accetta videomessaggi fino a un minuto.
internal const val NOTE_SECONDS = 60
private const val NOTE_SIDE = 480
private const val NOTE_THUMBNAIL = 320
private const val NOTE_VIDEO_BITRATE = 1_200_000
private const val NOTE_AUDIO_BITRATE = 64_000
private const val NOTE_FPS = 30

class RecordedNote(val path: String, val side: Int, val duration: Int, val thumbnail: String?, val thumbnailSide: Int)

// Registra un videomessaggio alla volta. Lo stato è osservabile da Compose e si usa dal thread principale.
class NoteRecorder(private val context: Context) {
    // Mentre si registra le altre app tacciono.
    private val focus = AudioFocus(context, speech = true, exclusive = true) {}
    private var session: NoteSession? = null
    private var startedAt = 0L

    // Il volume misurato finora, per l'onda nella barra.
    val levels = SoundLevels()
    var recording by mutableStateOf(false)
        private set

    // Il primo fotogramma è arrivato: da qui si conta il tempo.
    var live by mutableStateOf(false)
        private set

    // Ferma ma non ancora inviata né annullata: è passato un minuto o l'app è andata in secondo piano.
    var full by mutableStateOf(false)
        private set
    var elapsed by mutableFloatStateOf(0f)
        private set
    var front by mutableStateOf(true)
        private set

    val seconds: Int get() = elapsed.toInt()
    val canFlip: Boolean by lazy { lens(context, true) != null && lens(context, false) != null }

    // onBroken: la fotocamera non si apre, o si ferma prima di aver registrato qualcosa.
    fun start(onBroken: () -> Unit): Boolean {
        if (recording) return false
        val folder = File(context.cacheDir, "invio").apply { mkdirs() }
        val target = File(folder, "videomessaggio_${System.currentTimeMillis()}.mp4")
        front = lens(context, true) != null
        levels.clear()
        elapsed = 0f
        live = false
        full = false
        focus.request()
        lateinit var created: NoteSession
        created = NoteSession(
            context,
            target,
            front,
            rotation = runCatching { context.display.rotation }.getOrDefault(Surface.ROTATION_0),
            onLive = {
                if (session === created) {
                    startedAt = System.nanoTime()
                    live = true
                }
            },
            onBroken = {
                if (session === created && !full) {
                    if (live) {
                        halt()
                    } else {
                        stop(cancel = true) {}
                        onBroken()
                    }
                }
            },
        )
        session = created
        recording = true
        created.open()
        return true
    }

    fun attach(texture: SurfaceTexture) {
        session?.attach(texture)
    }

    fun detach(texture: SurfaceTexture) {
        session?.detach(texture) ?: texture.release()
    }

    fun flip() {
        if (full || !live) return
        front = !front
        session?.use(front)
    }

    // Da chiamare dieci volte al secondo mentre si registra.
    fun sample() {
        if (!live || full) return
        levels.add(session?.volume() ?: 0f)
        elapsed = ((System.nanoTime() - startedAt) / 1e9f).coerceAtMost(NOTE_SECONDS.toFloat())
        if (elapsed >= NOTE_SECONDS) halt()
    }

    // Spegne fotocamera e microfono e aspetta che si scelga se inviare o annullare.
    fun halt() {
        if (!recording || full) return
        full = true
        session?.finish()
        focus.release()
    }

    // Chiude la registrazione. onDone riceve il video pronto, oppure null se è annullato o dura meno di un secondo.
    fun stop(cancel: Boolean, onDone: (RecordedNote?) -> Unit) {
        val current = session ?: return
        session = null
        recording = false
        live = false
        full = false
        focus.release()
        current.close(cancel, onDone)
    }
}

private class Lens(val id: String, val size: Size, val turned: Boolean, val fps: Range<Int>?)

// La fotocamera davanti o dietro, con la misura più piccola che basta per il lato del video.
private fun lens(context: Context, front: Boolean): Lens? = runCatching {
    val manager = context.getSystemService(CameraManager::class.java)
    val facing = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
    manager.cameraIdList.firstNotNullOfOrNull { id ->
        val about = manager.getCameraCharacteristics(id)
        if (about.get(CameraCharacteristics.LENS_FACING) != facing) return@firstNotNullOfOrNull null
        val sizes = about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(SurfaceTexture::class.java).orEmpty()
        val size = bestSize(sizes.map { it.width to it.height }, NOTE_SIDE) ?: return@firstNotNullOfOrNull null
        val ranges = about.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES).orEmpty().filter { it.upper == NOTE_FPS }
        Lens(
            id,
            Size(size.first, size.second),
            turned = (about.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0) % 180 != 0,
            // Al buio meglio meno fotogrammi che un video nero, ma non sotto i 15.
            fps = ranges.filter { it.lower >= NOTE_FPS / 2 }.minByOrNull { it.lower } ?: ranges.maxByOrNull { it.lower },
        )
    }
}.getOrNull()

// La misura più piccola con entrambi i lati di almeno side; se non c'è, la più grande che la fotocamera offre.
internal fun bestSize(sizes: List<Pair<Int, Int>>, side: Int): Pair<Int, Int>? =
    sizes.filter { minOf(it.first, it.second) >= side }.minByOrNull { it.first.toLong() * it.second }
        ?: sizes.maxByOrNull { minOf(it.first, it.second) }

// Una registrazione. Fotocamera, disegno e codifica stanno tutti su un solo thread; gli avvisi tornano su quello principale.
private class NoteSession(
    private val context: Context,
    private val file: File,
    private var front: Boolean,
    private val rotation: Int,
    private val onLive: () -> Unit,
    private val onBroken: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("Videomessaggio").apply { start() }
    private val handler = Handler(thread.looper)
    private val executor = Executor { handler.post(it) }

    @Volatile
    private var recorder: MediaRecorder? = null
    private var gl: NoteGl? = null
    private var source: SurfaceTexture? = null
    private var camera: CameraDevice? = null
    private var lens: Lens? = null

    // Cresce a ogni cambio di fotocamera: le risposte di quella di prima non contano più.
    private var turn = 0
    private var startedAt = 0L
    private var lastFrame = 0L
    private var finished = false
    private var millis = 0L

    fun open() {
        handler.post {
            try {
                val created = MediaRecorder(context)
                recorder = created
                created.apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setVideoSource(MediaRecorder.VideoSource.SURFACE)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                    setVideoSize(NOTE_SIDE, NOTE_SIDE)
                    setVideoFrameRate(NOTE_FPS)
                    setVideoEncodingBitRate(NOTE_VIDEO_BITRATE)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioChannels(1)
                    setAudioSamplingRate(48_000)
                    setAudioEncodingBitRate(NOTE_AUDIO_BITRATE)
                    setOutputFile(file.path)
                    prepare()
                }
                val drawing = NoteGl()
                gl = drawing
                drawing.encodeTo(created.surface)
                source = SurfaceTexture(drawing.texture).apply { setOnFrameAvailableListener({ frame() }, handler) }
                openCamera()
            } catch (e: Exception) {
                broken("avvio ${e.javaClass.simpleName}")
            }
        }
    }

    // Il volume dall'ultima domanda, da 0 a 1.
    fun volume(): Float = runCatching { (recorder?.maxAmplitude ?: 0) / 32767f }.getOrDefault(0f)

    fun attach(texture: SurfaceTexture) {
        handler.post { runCatching { gl?.showOn(texture) } }
    }

    // Android ha tolto il riquadro dallo schermo: la sua superficie si rilascia solo dopo aver smesso di disegnarci.
    fun detach(texture: SurfaceTexture) {
        val posted = handler.post {
            runCatching { gl?.hide(texture) }
            texture.release()
        }
        if (!posted) texture.release()
    }

    fun use(front: Boolean) {
        handler.post {
            if (finished) return@post
            this.front = front
            closeCamera()
            openCamera()
        }
    }

    fun finish() {
        handler.post(::end)
    }

    fun close(cancel: Boolean, onDone: (RecordedNote?) -> Unit) {
        handler.post {
            end()
            val note = if (cancel || millis < 1000) null else finishedNote()
            if (note == null) file.delete()
            runCatching { source?.release() }
            runCatching { gl?.release() }
            source = null
            gl = null
            main.post { onDone(note) }
            thread.quitSafely()
        }
    }

    private fun broken(why: String) {
        Diag.log("Videomessaggio: interrotto ($why)")
        main.post(onBroken)
    }

    @SuppressLint("MissingPermission")
    private fun openCamera() {
        val mine = ++turn
        val chosen = lens(context, front) ?: return broken("nessuna fotocamera")
        val texture = source ?: return
        try {
            texture.setDefaultBufferSize(chosen.size.width, chosen.size.height)
            context.getSystemService(CameraManager::class.java).openCamera(
                chosen.id,
                executor,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(device: CameraDevice) {
                        if (mine != turn || finished) return device.close()
                        camera = device
                        lens = chosen
                        stream(device, chosen, Surface(texture), mine)
                    }

                    override fun onDisconnected(device: CameraDevice) {
                        device.close()
                        if (mine == turn && !finished) broken("fotocamera tolta")
                    }

                    override fun onError(device: CameraDevice, error: Int) {
                        device.close()
                        if (mine == turn && !finished) broken("errore fotocamera $error")
                    }
                },
            )
        } catch (e: Exception) {
            broken("apertura ${e.javaClass.simpleName}")
        }
    }

    private fun stream(device: CameraDevice, chosen: Lens, surface: Surface, mine: Int) {
        // Lo stesso orologio del microfono, per tenere insieme voce e immagine.
        val output = OutputConfiguration(surface).apply { timestampBase = OutputConfiguration.TIMESTAMP_BASE_MONOTONIC }
        val callback = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (mine != turn || finished) return
                try {
                    val request = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                        addTarget(surface)
                        chosen.fps?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                    }
                    session.setRepeatingRequest(request.build(), null, handler)
                } catch (e: Exception) {
                    broken("ripresa ${e.javaClass.simpleName}")
                }
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                if (mine == turn && !finished) broken("ripresa rifiutata")
            }

            override fun onClosed(session: CameraCaptureSession) = surface.release()
        }
        try {
            device.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, listOf(output), executor, callback))
        } catch (e: Exception) {
            broken("ripresa ${e.javaClass.simpleName}")
        }
    }

    private fun closeCamera() {
        turn++
        runCatching { camera?.close() }
        camera = null
    }

    // Un fotogramma dalla fotocamera: nel video e sullo schermo.
    private fun frame() {
        val drawing = gl ?: return
        val texture = source ?: return
        val chosen = lens ?: return
        try {
            drawing.prepare()
            texture.updateTexImage()
            if (finished) return
            if (startedAt == 0L) {
                recorder?.start()
                startedAt = System.nanoTime()
                main.post(onLive)
            }
            // Android gira già l'immagine per il telefono dritto; quella davanti arriva anche a specchio.
            val width = if (chosen.turned) chosen.size.height else chosen.size.width
            val height = if (chosen.turned) chosen.size.width else chosen.size.height
            val now = System.nanoTime()
            val stamp = texture.timestamp.takeIf { it in (now - 1_000_000_000L)..now } ?: now
            lastFrame = maxOf(stamp, lastFrame + 1_000_000L)
            // Chi riceve il video lo vede dritto: le scritte si leggono. Sullo schermo resta lo specchio.
            drawing.draw(texture, width, height, rotation, flipVideo = front, stamp = lastFrame)
        } catch (e: Exception) {
            if (!finished) broken("disegno ${e.javaClass.simpleName}")
        }
    }

    private fun end() {
        if (finished) return
        finished = true
        closeCamera()
        val current = recorder
        recorder = null
        if (startedAt != 0L) {
            millis = (System.nanoTime() - startedAt) / 1_000_000
            // Fermata prima che arrivi un fotogramma intero, Android non lascia un video leggibile.
            if (runCatching { current?.stop() }.isFailure) millis = 0
        }
        runCatching { gl?.encodeTo(null) }
        runCatching { current?.release() }
    }

    private fun finishedNote(): RecordedNote {
        // Senza anteprima il video parte lo stesso.
        val thumbnail = runCatching {
            val picture = MediaMetadataRetriever().use { reader ->
                reader.setDataSource(file.path)
                // Non il primo istante: la fotocamera sta ancora regolando la luce.
                reader.getScaledFrameAtTime(500_000, MediaMetadataRetriever.OPTION_CLOSEST, NOTE_THUMBNAIL, NOTE_THUMBNAIL)
            }
            picture?.let { image ->
                File(file.path.removeSuffix(".mp4") + ".jpg").also { out -> out.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 80, it) } }.path
            }
        }.getOrNull()
        val seconds = ((millis + 500) / 1000).toInt().coerceIn(1, NOTE_SECONDS)
        return RecordedNote(file.path, NOTE_SIDE, seconds, thumbnail, NOTE_THUMBNAIL)
    }
}
