package it.ntngram.app

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import it.ntngram.app.designsystem.CloseIcon
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.PlayPauseIcon
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.Media
import kotlinx.coroutines.delay

// Il lettore dei video dentro l'app, in una finestra a schermo intero.
@Composable
fun VideoViewer(
    media: Media,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    onClose: () -> Unit,
    layer: (@Composable BoxScope.(playing: Boolean, bottom: Dp) -> Unit)? = null,
    save: @Composable BoxScope.() -> Unit,
) {
    ViewerDialog(onClose) {
        VideoScreen(media, files, onDownload, onClose, layer, save = save)
    }
}

// Il lettore vero e proprio, anche dentro la galleria: play/pausa, barra per spostarsi, tempo e chiusura.
// Il video si scarica per intero prima di partire. Si ferma quando l'app va in secondo piano.
@Composable
fun VideoScreen(
    media: Media,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    onClose: () -> Unit,
    // Disegnato sopra i comandi: riceve se il video va e quanto spazio occupano i comandi in basso.
    layer: (@Composable BoxScope.(playing: Boolean, bottom: Dp) -> Unit)? = null,
    // Se non si riesce a mostrarlo, offre di aprirlo con un'altra app.
    elsewhere: Boolean = true,
    save: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val owner = remember(context) { context.lifecycleOwner() }
    val file = files[media.fileId]
    val path = file?.path
    LaunchedEffect(media.fileId) {
        if (path == null) onDownload(media.fileId, USER_DOWNLOAD)
    }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var texture by remember { mutableStateOf<SurfaceTexture?>(null) }
    var ready by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var position by remember { mutableIntStateOf(0) }
    var length by remember { mutableIntStateOf(media.duration * 1000) }
    var ratio by remember { mutableFloatStateOf(if (media.width > 0 && media.height > 0) media.width.toFloat() / media.height else 16f / 9f) }
    var controls by remember { mutableStateOf(true) }
    var dragging by remember { mutableStateOf(false) }
    // L'altezza dei comandi in basso, tenuta anche quando si nascondono: ciò che sta sopra non si muove.
    var controlsHeight by remember { mutableStateOf(140.dp) }
    val density = LocalDensity.current

    // Un video in riproduzione ferma i vocali e la musica; se qualcun altro suona, il video va in pausa.
    val focus = remember {
        AudioFocus(context, speech = false) {
            player?.takeIf { ready }?.let { runCatching { if (it.isPlaying) it.pause() } }
            playing = false
            controls = true
        }
    }
    LaunchedEffect(playing) { if (!playing) focus.release() }
    DisposableEffect(focus) { onDispose { focus.release() } }

    // Il lettore nasce quando ci sono il file e lo schermo, e muore con la schermata.
    DisposableEffect(path, texture) {
        val surface = texture
        if (path == null || surface == null) return@DisposableEffect onDispose {}
        val created = MediaPlayer()
        try {
            created.setDataSource(path)
            created.setAudioAttributes(focus.attributes)
            created.setSurface(Surface(surface))
            created.setOnPreparedListener {
                length = it.duration
                if (it.videoWidth > 0 && it.videoHeight > 0) ratio = it.videoWidth.toFloat() / it.videoHeight
                ready = true
                focus.request()
                it.start()
                playing = true
            }
            created.setOnVideoSizeChangedListener { _, w, h -> if (w > 0 && h > 0) ratio = w.toFloat() / h }
            created.setOnCompletionListener {
                playing = false
                controls = true
            }
            created.setOnErrorListener { _, _, _ ->
                failed = true
                true
            }
            created.prepareAsync()
            player = created
        } catch (e: Exception) {
            created.release()
            failed = true
        }
        onDispose {
            player = null
            ready = false
            playing = false
            runCatching { created.release() }
        }
    }

    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                player?.takeIf { ready }?.let { runCatching { if (it.isPlaying) it.pause() } }
                playing = false
                controls = true
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }

    // Il tempo scorre mentre il video va; le barre dei comandi si nascondono dopo qualche secondo.
    LaunchedEffect(playing, dragging) {
        while (playing && !dragging) {
            player?.takeIf { ready }?.let { position = it.currentPosition }
            delay(250)
        }
    }
    LaunchedEffect(playing, controls, dragging) {
        if (playing && controls && !dragging) {
            delay(3000)
            controls = false
        }
    }

    fun toggle() {
        val current = player?.takeIf { ready } ?: return
        if (current.isPlaying) {
            current.pause()
            playing = false
            controls = true
        } else {
            // Finito il video, si riparte dall'inizio.
            if (position >= length - 300) current.seekTo(0)
            focus.request()
            current.start()
            playing = true
        }
    }

    fun seekTo(fraction: Float) {
        val current = player?.takeIf { ready } ?: return
        val target = (fraction.coerceIn(0f, 1f) * length).toInt()
        current.seekTo(target)
        position = target
    }

    KeepScreenOn(playing)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {
                controls = !controls
            },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val boxRatio = maxWidth / maxHeight
            val videoModifier = if (ratio >= boxRatio) {
                Modifier.width(maxWidth).height(maxWidth / ratio)
            } else {
                Modifier.height(maxHeight).width(maxHeight * ratio)
            }
            AndroidView(
                modifier = videoModifier,
                factory = { viewContext ->
                    TextureView(viewContext).apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                                texture = st
                            }

                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {}

                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                texture = null
                                return true
                            }

                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                        }
                    }
                },
            )
        }

        when {
            failed && !elsewhere ->
                NtnText(tr(R.string.video_non_riprodotto), NtnTheme.type.body, Modifier.align(Alignment.Center).padding(32.dp), color = Color.White)
            failed -> OpenElsewhere(tr(R.string.video_non_riprodotto), path, media)
            path == null -> NtnText(
                if (file?.downloading == true) "${(file.progress * 100).toInt()}%" else "…",
                NtnTheme.type.label,
                Modifier.align(Alignment.Center),
                color = Color.White,
            )
            !ready -> NtnText("…", NtnTheme.type.label, Modifier.align(Alignment.Center), color = Color.White)
        }

        if (controls) {
            Box(
                Modifier
                    .viewerPadding()
                    .padding(12.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(role = Role.Button, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                CloseIcon(Color.White)
            }
            save()
            if (ready) {
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .viewerPadding()
                        .onSizeChanged { controlsHeight = with(density) { it.height.toDp() } }
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(28.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .clickable(role = Role.Button) { toggle() },
                            contentAlignment = Alignment.Center,
                        ) {
                            PlayPauseIcon(playing = playing, color = Color.Black)
                        }
                        Spacer(Modifier.width(12.dp))
                        NtnText(
                            "${formatDuration(position / 1000)} / ${formatDuration(length / 1000)}",
                            NtnTheme.type.label.copy(fontSize = 13.sp, letterSpacing = 0.sp),
                            color = Color.White,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    SeekBar(
                        fraction = if (length > 0) position.toFloat() / length else 0f,
                        onSeek = { fraction ->
                            dragging = true
                            seekTo(fraction)
                        },
                        onDone = { dragging = false },
                    )
                }
            }
        }
        layer?.invoke(this, playing, controlsHeight)
    }
}

// La barra per spostarsi nel video: tocco o trascinamento.
@Composable
private fun SeekBar(fraction: Float, onSeek: (Float) -> Unit, onDone: () -> Unit) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSeek(offset.x / size.width)
                    onDone()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset -> onSeek(offset.x / size.width) },
                    onDragEnd = onDone,
                    onDragCancel = onDone,
                ) { change, _ -> onSeek(change.position.x / size.width) }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.3f)),
        )
        Box(
            Modifier
                .width(maxWidth * fraction.coerceIn(0f, 1f))
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White),
        )
    }
}
