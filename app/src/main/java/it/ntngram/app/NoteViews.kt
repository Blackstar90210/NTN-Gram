package it.ntngram.app

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import it.ntngram.app.designsystem.FlipIcon
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.Media
import it.ntngram.app.tdlib.MessageItem
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// I videomessaggi: il cerchio nella chat e la schermata mentre si registra.

// Il cerchio nella chat, anello compreso, e lo spazio che l'anello occupa attorno all'immagine.
private val NoteSize = 216.dp
private val NoteRing = 10.dp
private const val NOTE_DOTS = 40

// Come procede la visione di un videomessaggio.
@Stable
internal class NotePlayback {
    internal var player: MediaPlayer? = null
    var playing by mutableStateOf(false)
        internal set

    // Il primo fotogramma è sullo schermo: fino ad allora resta l'anteprima.
    var shown by mutableStateOf(false)
        internal set
    var progress by mutableFloatStateOf(0f)
        internal set
    var seconds by mutableStateOf(0)
        internal set
    internal var resume: () -> Unit = {}

    fun pause() {
        player?.let { runCatching { if (it.isPlaying) it.pause() } }
        playing = false
    }

    fun toggle() = if (playing) pause() else resume()
}

// Il videomessaggio nella chat: parte con un tocco, con l'audio, e l'anello di punti segna a che punto si è.
@Composable
internal fun NoteBubble(
    media: Media,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    // Si è cominciato a guardarlo.
    onStarted: () -> Unit,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    val colors = NtnTheme.colors
    val file = files[media.fileId]
    val path = file?.path
    val running = file?.downloading == true
    val cancel = LocalCancelDownload.current
    val poster = rememberImage(previewPath(ContentKind.VideoNote, media, files, false, onDownload), media.miniThumbnail, 640)
    AutoDownload(ContentKind.VideoNote, media, file, onDownload)
    var open by remember(media.fileId) { mutableStateOf(false) }
    // Toccato mentre non era ancora scaricato: parte appena è pronto.
    var waiting by remember(media.fileId) { mutableStateOf(false) }
    var failed by remember(media.fileId) { mutableStateOf(false) }
    val playback = remember(media.fileId, open) { NotePlayback() }
    LaunchedEffect(path, waiting) {
        if (waiting && path != null) {
            waiting = false
            open = true
        }
    }
    val name = tr(R.string.videomessaggio)
    Box(Modifier.size(NoteSize)) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(NoteRing)
                .clip(CircleShape)
                .background(colors.raised)
                .semantics { contentDescription = name }
                .clickable(role = Role.Button) {
                    when {
                        open -> playback.toggle()
                        path != null -> {
                            failed = false
                            open = true
                        }
                        running -> {
                            waiting = false
                            cancel(media.fileId)
                        }
                        else -> {
                            waiting = true
                            onDownload(media.fileId, USER_DOWNLOAD)
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (open && path != null) {
                NoteVideo(path, playback, onStarted, onFinished = { open = false }, onFailed = {
                    open = false
                    failed = true
                })
            }
            if (poster != null && !playback.shown) Image(poster, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            when {
                failed -> NtnText(
                    tr(R.string.video_non_riprodotto),
                    NtnTheme.type.bodySmall.copy(textAlign = TextAlign.Center),
                    Modifier.background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(14.dp)).padding(12.dp),
                    color = Color.White,
                )
                !playback.playing && !(open && !playback.shown) -> Box(
                    Modifier.size(48.dp).background(Color.White.copy(alpha = 0.92f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        path != null -> DotPlay(Color.Black)
                        running -> DotProgress(file.progress, Color.Black)
                        else -> DotArrow(Color.Black)
                    }
                }
            }
        }
        if (open) DotDial(NOTE_DOTS, { playback.progress * NOTE_DOTS }, colors.text, colors.textSecondary, 1.4f, 2.2f, Modifier.fillMaxSize())
        NoteLabel(formatDuration(if (open) playback.seconds else media.duration), Modifier.align(Alignment.BottomStart))
        overlay?.invoke(this)
    }
}

// Il cerchio coperto di un videomessaggio che si autodistrugge. I propri non si riaprono.
@Composable
internal fun SecretNoteTile(message: MessageItem, onOpen: () -> Unit, overlay: (@Composable BoxScope.() -> Unit)? = null) {
    val secret = message.secret ?: return
    val blot = rememberImage(null, secret.media.miniThumbnail, 0)
    Box(Modifier.size(NoteSize)) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(NoteRing)
                .clip(CircleShape)
                .background(Color.Black)
                .then(if (message.outgoing) Modifier else Modifier.clickable(role = Role.Button, onClick = onOpen)),
            contentAlignment = Alignment.Center,
        ) {
            if (blot != null) Image(blot, contentDescription = null, Modifier.fillMaxSize().blur(24.dp), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
            NtnText(
                if (secret.seconds > 0) tr(R.string.videomessaggio_a_tempo, secret.seconds) else tr(R.string.videomessaggio_da_vedere_una_volta),
                NtnTheme.type.body.copy(textAlign = TextAlign.Center),
                Modifier.padding(28.dp),
                color = Color.White,
            )
        }
        NoteLabel(formatDuration(secret.media.duration), Modifier.align(Alignment.BottomStart))
        overlay?.invoke(this)
    }
}

// Il videomessaggio che si autodistrugge, aperto: grande, al centro, e parte da solo perché lo si è appena toccato.
@Composable
internal fun BoxScope.SecretNote(path: String, onShown: () -> Unit, onFinished: () -> Unit) {
    val playback = remember { NotePlayback() }
    var failed by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.align(Alignment.Center)) {
        val side = minOf(maxWidth, maxHeight, 400.dp) - 24.dp
        Box(Modifier.size(side), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(16.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { playback.toggle() },
                contentAlignment = Alignment.Center,
            ) {
                if (failed) {
                    NtnText(tr(R.string.video_non_riprodotto), NtnTheme.type.body.copy(textAlign = TextAlign.Center), color = Color.White)
                } else {
                    NoteVideo(path, playback, onShown, onFinished, onFailed = { failed = true })
                }
            }
            DotDial(NOTE_SECONDS, { playback.progress * NOTE_SECONDS }, Color.White, Color.White.copy(alpha = 0.5f), 1.6f, 2.6f, Modifier.fillMaxSize())
        }
    }
}

// Il video vero e proprio: parte appena è pronto e si ferma se suona altro o se l'app va in secondo piano.
@Composable
private fun NoteVideo(
    path: String,
    playback: NotePlayback,
    onStarted: () -> Unit,
    onFinished: () -> Unit,
    onFailed: () -> Unit,
) {
    val context = LocalContext.current
    val owner = remember(context) { context.lifecycleOwner() }
    val started by rememberUpdatedState(onStarted)
    val finished by rememberUpdatedState(onFinished)
    val broken by rememberUpdatedState(onFailed)
    var texture by remember { mutableStateOf<SurfaceTexture?>(null) }
    val focus = remember { AudioFocus(context, speech = true) { playback.pause() } }
    DisposableEffect(path, texture) {
        val target = texture ?: return@DisposableEffect onDispose {}
        val created = MediaPlayer()
        val surface = Surface(target)
        fun run() {
            focus.request()
            created.start()
            playback.playing = true
        }
        try {
            created.setDataSource(path)
            created.setAudioAttributes(focus.attributes)
            created.setSurface(surface)
            created.setOnPreparedListener {
                playback.player = created
                playback.resume = { runCatching { run() } }
                run()
                started()
            }
            created.setOnInfoListener { _, what, _ ->
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) playback.shown = true
                false
            }
            created.setOnCompletionListener {
                playback.playing = false
                finished()
            }
            created.setOnErrorListener { _, _, _ ->
                playback.playing = false
                broken()
                true
            }
            created.prepareAsync()
        } catch (e: Exception) {
            broken()
        }
        onDispose {
            playback.player = null
            playback.resume = {}
            playback.playing = false
            runCatching { created.release() }
            surface.release()
            focus.release()
        }
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) playback.pause() }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(playback.playing) {
        if (!playback.playing) focus.release()
        while (playback.playing) withFrameNanos {
            playback.player?.let { player ->
                runCatching {
                    if (player.duration > 0) playback.progress = player.currentPosition.toFloat() / player.duration
                    playback.seconds = player.currentPosition / 1000
                }
            }
        }
    }
    KeepScreenOn(playback.playing)
    TextureSurface(Modifier.fillMaxSize(), onReady = { texture = it }) {
        texture = null
        it.release()
    }
}

// Una superficie su cui altri disegnano. onGone riceve la superficie tolta dallo schermo, e deve rilasciarla.
@Composable
private fun TextureSurface(modifier: Modifier, onReady: (SurfaceTexture) -> Unit, onGone: (SurfaceTexture) -> Unit) {
    val ready by rememberUpdatedState(onReady)
    val gone by rememberUpdatedState(onGone)
    AndroidView(
        modifier = modifier,
        factory = { viewContext ->
            TextureView(viewContext).apply {
                isOpaque = false
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = ready(surface)
                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        gone(surface)
                        return false
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
                }
            }
        },
    )
}

// Mentre si registra un videomessaggio: la chat si copre e al centro c'è il cerchio, con un punto per ogni secondo.
@Composable
internal fun BoxScope.NoteCapture(recorder: NoteRecorder) {
    val colors = NtnTheme.colors
    BoxWithConstraints(
        Modifier
            .matchParentSize()
            .zIndex(2f)
            .background(colors.background.copy(alpha = 0.94f))
            // I tocchi non arrivano ai messaggi sotto.
            .pointerInput(Unit) { detectTapGestures {} },
        contentAlignment = Alignment.Center,
    ) {
        val side = minOf(maxWidth - 24.dp, maxHeight - 24.dp, 360.dp).coerceAtLeast(120.dp)
        Box(Modifier.size(side)) {
            Box(Modifier.fillMaxSize().padding(20.dp).clip(CircleShape).background(colors.raised)) {
                TextureSurface(Modifier.fillMaxSize(), onReady = recorder::attach, onGone = recorder::detach)
            }
            DotDial(NOTE_SECONDS, { recorder.elapsed }, colors.text, colors.textSecondary, 1.8f, 3.2f, Modifier.fillMaxSize())
            if (recorder.canFlip && !recorder.full) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.raised)
                        .clickable(role = Role.Button) { recorder.flip() },
                    contentAlignment = Alignment.Center,
                ) { FlipIcon(colors.text) }
            }
        }
    }
}

// Un avviso breve in fondo alla chat, come quello della rete.
@Composable
internal fun HintPill(text: String, modifier: Modifier = Modifier) {
    NtnText(
        text,
        NtnTheme.type.bodySmall,
        modifier
            .background(NtnTheme.colors.raised, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        maxLines = 1,
    )
}

@Composable
private fun NoteLabel(text: String, modifier: Modifier) {
    NtnText(
        text,
        NtnTheme.type.label.copy(fontSize = 11.sp, letterSpacing = 0.sp),
        modifier
            .padding(8.dp)
            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        color = Color.White,
    )
}

// Un anello di punti che si riempie da mezzogiorno in senso orario: done punti accesi, l'ultimo a metà strada.
// small e big: il raggio in dp di un punto spento e di uno acceso.
@Composable
private fun DotDial(count: Int, done: () -> Float, on: Color, off: Color, small: Float, big: Float, modifier: Modifier) {
    Canvas(modifier) {
        val radius = size.minDimension / 2 - 5.dp.toPx()
        val filled = done()
        for (i in 0 until count) {
            val angle = 2 * PI * i / count
            val lit = (filled - i).coerceIn(0f, 1f)
            drawCircle(
                if (lit > 0f) on else off,
                (small + (big - small) * lit).dp.toPx(),
                Offset(size.width / 2 + radius * sin(angle).toFloat(), size.height / 2 - radius * cos(angle).toFloat()),
                alpha = 0.3f + 0.7f * lit,
            )
        }
    }
}
