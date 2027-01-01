package it.ntngram.app

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.CloseIcon
import it.ntngram.app.designsystem.Doto
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.PlayPauseIcon
import it.ntngram.app.designsystem.named
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.Media
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Di quale vocale si tratta, per la barra in alto: chat e messaggio a cui tornare.
// queue: finito questo può partire il successivo della chat.
class VoiceInfo(
    val chatId: Long,
    val messageId: Long,
    val chatTitle: String,
    val sender: String?,
    val topicId: Int = 0,
    val queue: Boolean = true,
)

// Un vocale già scaricato, pronto a partire dopo quello finito.
class QueuedVoice(val fileId: Int, val path: String, val info: VoiceInfo, val onStart: () -> Unit)

// Riproduce un vocale alla volta. Lo stato è osservabile da Compose.
// Quello dell'app vive quanto l'app: uscendo dalla chat il vocale continua e resta la barra in alto.
// next cerca il vocale da ascoltare dopo; onChange avvisa la notifica. L'anteprima di un appunto non li usa.
class VoicePlayer(
    private val context: Context,
    private val next: (suspend (VoiceInfo) -> QueuedVoice?)? = null,
    private val onChange: () -> Unit = {},
) {
    private val scope = MainScope()
    // Si sta cercando il vocale successivo: per chi guarda, l'ascolto continua.
    private var search: Job? = null
    private var watch: Job? = null
    // Se parte un video o un'altra app suona, il vocale va in pausa.
    private val focus = AudioFocus(context, speech = true) { pause() }
    private val prefs = context.getSharedPreferences("vocali", Context.MODE_PRIVATE)
    private var player: MediaPlayer? = null
    // La velocità scelta vale per tutti i vocali, anche dopo aver riaperto l'app.
    var speed by mutableFloatStateOf(prefs.getFloat("velocita", 1f))
        private set
    var info by mutableStateOf<VoiceInfo?>(null)
        private set
    var durationSeconds by mutableStateOf(0)
        private set
    var fileId by mutableStateOf<Int?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var positionSeconds by mutableStateOf(0)
        private set

    val durationMs: Int get() = player?.duration?.coerceAtLeast(0) ?: 0
    val positionMs: Int get() = player?.currentPosition ?: 0

    // Restituisce false se il telefono non riesce a riprodurre il file.
    fun toggle(id: Int, path: String, about: VoiceInfo? = null): Boolean {
        if (search?.isActive == true && fileId == id) {
            stop()
            return true
        }
        val current = player
        if (fileId == id && current != null) {
            if (current.isPlaying) {
                pause()
                return true
            }
            focus.request()
            // Ripresa dopo una pausa. Se il lettore non riparte, si ricomincia da capo.
            val resumed = runCatching { current.start() }.isSuccess && current.isPlaying
            if (resumed) {
                applySpeed(current)
                playing = true
                started()
                return true
            }
        }
        return play(id, path, about)
    }

    private fun play(id: Int, path: String, about: VoiceInfo?): Boolean {
        release()
        focus.request()
        return try {
            player = MediaPlayer().apply {
                setAudioAttributes(focus.attributes)
                // A schermo spento il telefono resta sveglio finché il vocale suona.
                setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
                setDataSource(path)
                setOnCompletionListener { finished() }
                setOnErrorListener { _, _, _ ->
                    stop()
                    true
                }
                prepare()
                start()
                applySpeed(this)
            }
            fileId = id
            info = about
            durationSeconds = (player?.duration ?: 0) / 1000
            positionSeconds = 0
            playing = true
            started()
            true
        } catch (e: Exception) {
            stop()
            false
        }
    }

    // A schermo spento nessuna pagina chiama tick: ci pensa questo controllo, una volta al secondo.
    private fun started() {
        watch?.cancel()
        watch = scope.launch {
            while (playing) {
                delay(1000)
                tick()
            }
        }
        onChange()
    }

    // Il vocale è arrivato in fondo: parte il successivo della chat, se c'è.
    private fun finished() {
        val done = info
        val look = next
        if (done == null || look == null || !done.queue) {
            stop()
            return
        }
        player?.release()
        player = null
        progress = 1f
        search = scope.launch {
            val awake = context.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ntngram:vocale")
            awake.acquire(SEARCH_MS + 5_000)
            try {
                val voice = runCatching { withTimeoutOrNull(SEARCH_MS) { look(done) } }.getOrNull()
                ensureActive()
                if (voice != null && play(voice.fileId, voice.path, voice.info)) voice.onStart() else stop()
            } finally {
                if (awake.isHeld) awake.release()
            }
        }
    }

    // Chiamata di continuo mentre suona, per far avanzare i punti della forma d'onda.
    // Alcuni vocali finiscono senza che Android lo segnali: se il lettore si è
    // fermato da solo, lo si chiude, così il pulsante torna su play e si può
    // riascoltare dall'inizio.
    fun tick() {
        val p = player ?: return
        if (playing && !p.isPlaying) {
            finished()
            return
        }
        if (p.duration > 0) progress = p.currentPosition.toFloat() / p.duration
        positionSeconds = p.currentPosition / 1000
    }

    // La velocità si imposta solo mentre suona: su un vocale in pausa Android lo farebbe ripartire.
    private fun applySpeed(p: MediaPlayer) {
        runCatching { p.playbackParams = p.playbackParams.setSpeed(speed) }
    }

    // 1× → 1,5× → 2× → 1×.
    fun cycleSpeed() {
        speed = when {
            speed < 1.25f -> 1.5f
            speed < 1.75f -> 2f
            else -> 1f
        }
        prefs.edit().putFloat("velocita", speed).apply()
        val p = player
        if (p != null && playing) applySpeed(p)
        if (fileId != null) onChange()
    }

    // Pausa o ripresa dalla barra in alto, senza tornare nella chat.
    fun pauseOrResume() {
        if (search?.isActive == true) {
            stop()
            return
        }
        val p = player ?: return
        if (p.isPlaying) {
            pause()
            return
        }
        focus.request()
        if (runCatching { p.start() }.isSuccess) {
            applySpeed(p)
            playing = true
            started()
        }
    }

    private fun pause() {
        if (search?.isActive == true) {
            stop()
            return
        }
        runCatching { player?.pause() }
        playing = false
        focus.release()
        if (fileId != null) onChange()
    }

    // Porta l'ascolto a quel punto del vocale (da 0 a 1), da fermo o in riproduzione.
    fun seekTo(fraction: Float) {
        val p = player ?: return
        if (p.duration <= 0) return
        val f = fraction.coerceIn(0f, 1f)
        runCatching { p.seekTo((p.duration * f).toInt()) }
        progress = f
        positionSeconds = (p.duration * f / 1000).toInt()
        onChange()
    }

    private fun release() {
        search?.cancel()
        watch?.cancel()
        player?.release()
        player = null
        fileId = null
        playing = false
        progress = 0f
        // Il testo della barra resta com'era finché si dissolve: lo riscrive il vocale successivo.
    }

    fun stop() {
        release()
        focus.release()
        onChange()
    }

    private companion object {
        // Quanto si aspetta al massimo il vocale successivo, scaricamento compreso.
        const val SEARCH_MS = 20_000L
    }
}

// Quanti, in questo momento, chiedono di tenere acceso lo schermo, per finestra (un video ha la sua).
private val screenHolds = java.util.WeakHashMap<android.view.View, Int>()

// Tiene acceso lo schermo mentre si registra, si ascolta un vocale o si guarda un video.
@Composable
fun KeepScreenOn(active: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, active) {
        if (active) {
            screenHolds[view] = (screenHolds[view] ?: 0) + 1
            view.keepScreenOn = true
        }
        onDispose {
            if (active) {
                val left = (screenHolds[view] ?: 1) - 1
                screenHolds[view] = left
                if (left <= 0) view.keepScreenOn = false
            }
        }
    }
}

// Registra un vocale in Ogg Opus, il formato dei vocali di Telegram, e misura
// il volume dieci volte al secondo per la forma d'onda.
class VoiceRecorder(private val context: Context) {
    // Mentre si registra le altre app tacciono.
    private val focus = AudioFocus(context, speech = true, exclusive = true) {}
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    // Il volume misurato finora: disegna anche l'onda mentre si registra.
    val levels = SoundLevels()

    var recording by mutableStateOf(false)
        private set
    var seconds by mutableStateOf(0)
        private set

    fun start(): Boolean {
        val folder = File(context.cacheDir, "invio").apply { mkdirs() }
        val target = File(folder, "vocale_${System.currentTimeMillis()}.ogg")
        focus.request()
        return try {
            recorder = MediaRecorder(context).apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.OGG)
                setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
                setAudioChannels(1)
                setAudioSamplingRate(48000)
                setAudioEncodingBitRate(32000)
                setOutputFile(target.path)
                prepare()
                start()
            }
            file = target
            startedAt = System.currentTimeMillis()
            levels.clear()
            seconds = 0
            recording = true
            true
        } catch (e: Exception) {
            release()
            target.delete()
            false
        }
    }

    fun sample() {
        val r = recorder ?: return
        val amplitude = r.maxAmplitude / 32767f
        levels.add(amplitude)
        seconds = ((System.currentTimeMillis() - startedAt) / 1000).toInt()
    }

    // Ferma la registrazione. Restituisce file, durata e forma d'onda, oppure null se
    // è stata annullata o dura meno di un secondo.
    fun stop(cancel: Boolean): RecordedVoice? {
        val r = recorder ?: return null
        val target = file
        file = null
        val duration = ((System.currentTimeMillis() - startedAt) / 1000).toInt()
        val ok = try {
            r.stop()
            true
        } catch (e: RuntimeException) {
            false
        }
        release()
        if (target == null || cancel || !ok || duration < 1) {
            target?.delete()
            return null
        }
        return RecordedVoice(target.path, duration, resample(levels.toArray(), 100))
    }

    private fun release() {
        recorder?.release()
        recorder = null
        focus.release()
        recording = false
    }
}

// Il volume di una registrazione, un valore da 0 a 31 ogni decimo di secondo. Si usa solo dal thread principale.
class SoundLevels {
    private val values = ArrayList<Int>()

    // Quanti valori ci sono: cambia a ogni misura, e chi disegna l'onda si aggiorna.
    var count by mutableIntStateOf(0)
        private set

    // Quando è arrivato l'ultimo (System.nanoTime): tra una misura e l'altra l'onda continua a scorrere.
    var addedAt = 0L
        private set

    operator fun get(index: Int): Int = values.getOrElse(index) { 0 }

    // amplitude: da 0 a 1.
    fun add(amplitude: Float) {
        values += (sqrt(amplitude.coerceIn(0f, 1f)) * 31).toInt()
        addedAt = System.nanoTime()
        count = values.size
    }

    fun clear() {
        values.clear()
        count = 0
    }

    fun toArray(): IntArray = values.toIntArray()
}

class RecordedVoice(val path: String, val duration: Int, val waveform: IntArray)

// Riduce o allunga la forma d'onda a un numero fisso di valori.
fun resample(values: IntArray, count: Int): IntArray {
    if (values.isEmpty()) return IntArray(count)
    return IntArray(count) { i ->
        val from = i * values.size / count
        val to = maxOf(from + 1, (i + 1) * values.size / count)
        values.slice(from until minOf(to, values.size)).maxOrNull() ?: 0
    }
}

// Il vocale nel fumetto: pulsante tondo, forma d'onda a colonne
// di punti (quelli già ascoltati pieni, gli altri spenti) e durata.
@Composable
fun VoiceBubble(
    media: Media,
    files: Map<Int, LocalFileState>,
    player: VoicePlayer,
    mine: Boolean,
    onPlay: (path: String) -> Unit,
    onDownload: (Int, Int) -> Unit,
    listenOnce: Boolean = false,
    canTranscribe: Boolean = true,
    // Un altro pulsante accanto a "Trascrivi", o da solo dove non si trascrive.
    besides: (@Composable () -> Unit)? = null,
) {
    val colors = NtnTheme.colors
    val foreground = if (mine) colors.onInverse else colors.text
    val background = if (mine) colors.inverse else colors.surface
    val off = if (mine) colors.onInverseSecondary else colors.textSecondary.copy(alpha = 0.5f)
    val file = files[media.fileId]
    val isCurrent = player.fileId == media.fileId
    val done = file?.path != null
    val running = file?.downloading == true
    val cancel = LocalCancelDownload.current
    // Un vocale mandato da ascoltare una volta non si riapre, come le foto a tempo.
    val spent = listenOnce && mine
    AutoDownload(ContentKind.Voice, media, file, onDownload)
    // Piccola comparsa del play quando il vocale finisce di scaricarsi.
    val pop by androidx.compose.animation.core.animateFloatAsState(
        if (done) 1f else 0.6f,
        androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 380f),
        label = "play",
    )
    // Trascinando il dito sulla forma d'onda si sceglie il punto da cui ascoltare.
    var scrub by androidx.compose.runtime.remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(isCurrent && player.playing) {
        while (isCurrent && player.playing) {
            player.tick()
            delay(50)
        }
    }

    Column {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Non scaricato: freccia a punti, poi anello con la X. Scaricato: play a punti (o pausa mentre suona).
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(foreground)
                .clickable(enabled = !spent, role = Role.Button) {
                    val path = file?.path
                    when {
                        path != null -> onPlay(path)
                        running -> cancel(media.fileId)
                        else -> onDownload(media.fileId, USER_DOWNLOAD)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            when {
                spent -> NtnText("1", NtnTheme.type.label.copy(fontFamily = Doto, fontSize = 20.sp, letterSpacing = 0.sp), color = background, maxLines = 1)
                !done && running -> DotProgress(file.progress, background, Modifier.named(tr(R.string.annulla)))
                !done -> DotArrow(background, Modifier.named(tr(R.string.scarica)))
                isCurrent && player.playing -> PlayPauseIcon(playing = true, color = background)
                else -> DotPlay(background, Modifier.graphicsLayer { scaleX = pop; scaleY = pop })
            }
        }
        Spacer(Modifier.width(12.dp))
        DotWaveform(
            values = media.waveform ?: IntArray(0),
            played = scrub ?: if (isCurrent) player.progress else if (running) file.progress else 0f,
            on = foreground,
            off = off,
            // Si può scegliere il punto solo del vocale che sta suonando o è in pausa.
            seekable = isCurrent,
            playing = isCurrent && player.playing,
            onScrub = { scrub = it },
            onSeek = {
                scrub = null
                player.seekTo(it)
            },
        )
        if (done) {
            Spacer(Modifier.width(10.dp))
            val label = if (isCurrent) formatDuration(player.positionSeconds) else formatDuration(media.duration)
            NtnText(label, NtnTheme.type.bodySmall.copy(fontSize = 12.sp), color = if (mine) colors.onInverseSecondary else colors.textSecondary)
        }
    }
    if (!done) {
        // Riga info sotto il vocale: durata e peso, oppure avanzamento.
        val info = if (running) {
            "${(file.progress * 100).toInt()} % · ${formatSize(file.downloadedSize)} / ${formatSize(media.size)}"
        } else {
            "${formatDuration(media.duration)} · ${formatSize(media.size)}"
        }
        NtnText(info, NtnTheme.type.bodySmall.copy(fontSize = 12.sp), Modifier.padding(top = 6.dp), color = if (mine) colors.onInverseSecondary else colors.textSecondary)
    }
    // Si cancella dopo l'ascolto: lo si dice prima, e non si trascrive, o il testo resterebbe.
    if (listenOnce) {
        NtnText(
            tr(R.string.vocale_da_ascoltare_una_volta),
            NtnTheme.type.bodySmall.copy(fontSize = 12.sp),
            Modifier.padding(top = 6.dp),
            color = if (mine) colors.onInverseSecondary else colors.textSecondary,
        )
    } else if (canTranscribe) {
        Spacer(Modifier.height(12.dp))
        TranscriptionRow(media, file?.path, mine, onDownload = { onDownload(media.fileId, USER_DOWNLOAD) }, besides)
    }
    if (besides != null && (listenOnce || !canTranscribe)) {
        Spacer(Modifier.height(8.dp))
        besides()
    }
    }
}

// Sotto il vocale: il pulsante "Trascrivi", poi l'avanzamento e il testo.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TranscriptionRow(media: Media, filePath: String?, mine: Boolean, onDownload: () -> Unit, besides: (@Composable () -> Unit)?) {
    val transcriber = LocalTranscriber.current
    val results by transcriber.results.collectAsState()
    val model by transcriber.model.collectAsState()
    val colors = NtnTheme.colors
    val foreground = if (mine) colors.onInverse else colors.text
    val secondary = if (mine) colors.onInverseSecondary else colors.textSecondary
    val small = NtnTheme.type.bodySmall.copy(fontSize = 12.sp)
    var confirm by androidx.compose.runtime.remember { mutableStateOf(false) }
    // "Chiudi" nasconde il testo senza cancellarlo: "Mostra la trascrizione" lo riapre.
    var closed by androidx.compose.runtime.saveable.rememberSaveable(media.fileId) { mutableStateOf(false) }
    // Se si è toccato "Trascrivi" prima che il vocale fosse scaricato, parte appena pronto.
    var waiting by androidx.compose.runtime.remember { mutableStateOf(false) }
    LaunchedEffect(filePath, waiting) {
        if (waiting && filePath != null) {
            waiting = false
            transcriber.transcribe(media.transcriptKey, filePath)
        }
    }

    fun start() {
        confirm = false
        if (filePath != null) {
            transcriber.transcribe(media.transcriptKey, filePath)
        } else {
            onDownload()
            waiting = true
        }
    }

    @Composable
    fun Pill(text: String, onClick: () -> Unit) {
        FlowRow(
            Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VoicePill(text, foreground, secondary, onClick = onClick)
            besides?.invoke()
        }
    }

    when (val result = results[media.transcriptKey]) {
        is Transcriber.Result.Done -> if (closed) {
            Pill(tr(R.string.mostra_la_trascrizione)) { closed = false }
        } else {
            NtnText(
                result.text.ifEmpty { tr(R.string.nessun_testo_riconosciuto) },
                NtnTheme.type.bodySmall,
                Modifier.padding(top = 8.dp),
                color = foreground,
            )
            NtnText(
                if (result.millis > 0) {
                    tr(R.string.trascrizione_automatica_s_vocale_di, result.millis / 100 / 10.0, result.audioSeconds)
                } else {
                    tr(R.string.trascrizione_automatica)
                },
                small,
                Modifier.padding(top = 4.dp),
                color = secondary,
            )
            Pill(tr(R.string.chiudi)) { closed = true }
        }
        Transcriber.Result.Running -> {
            NtnText(
                when (val state = model) {
                    is Transcriber.ModelState.Downloading -> tr(R.string.scarico_il_modello, (state.progress * 100).toInt())
                    else -> tr(R.string.trascrivo)
                },
                small,
                Modifier.padding(top = 8.dp),
                color = secondary,
            )
            if (besides != null) {
                Spacer(Modifier.height(8.dp))
                besides()
            }
        }
        is Transcriber.Result.Failed -> {
            NtnText(result.message, small, Modifier.padding(top = 8.dp), color = secondary)
            Pill(tr(R.string.riprova)) { start() }
        }
        null -> Pill(
            if (confirm) tr(R.string.scaricare_il_modello_tocca_di, TranscriptionModel.sizeLabel) else tr(R.string.trascrivi),
        ) {
            if (model is Transcriber.ModelState.Ready || confirm) start() else confirm = true
        }
    }
}

// Un pulsante piccolo sotto il vocale.
@Composable
internal fun VoicePill(text: String, foreground: Color, secondary: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    NtnText(
        text,
        NtnTheme.type.bodySmall.copy(fontSize = 12.sp),
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(secondary.copy(alpha = 0.18f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        color = foreground,
    )
}

// Se mostrare il testo arrivato con i vocali degli altri (Impostazioni › Trascrizione).
val LocalVoiceText = androidx.compose.runtime.compositionLocalOf { false }

// Il lettore condiviso da tutte le pagine.
val LocalVoicePlayer = androidx.compose.runtime.staticCompositionLocalOf<VoicePlayer> {
    error(tr(R.string.il_lettore_dei_vocali_non))
}

// La barra in alto mentre un vocale suona o è in pausa, come in Telegram: riproduci/pausa,
// chi lo ha mandato, il tempo, la velocità e la chiusura. Un tocco sul testo apre il messaggio.
@Composable
fun VoiceBar(player: VoicePlayer, onOpen: (VoiceInfo) -> Unit) {
    val colors = NtnTheme.colors
    val about = player.info
    LaunchedEffect(player.fileId, player.playing) {
        while (player.fileId != null && player.playing) {
            player.tick()
            delay(250)
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .background(colors.raised, RoundedCornerShape(28.dp))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.inverse)
                    .clickable(role = Role.Button) { player.pauseOrResume() },
                contentAlignment = Alignment.Center,
            ) {
                PlayPauseIcon(playing = player.playing, color = colors.onInverse)
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = about != null, role = Role.Button) { about?.let(onOpen) },
            ) {
                val sender = about?.sender
                val chatTitle = about?.chatTitle.orEmpty()
                NtnText(sender ?: chatTitle.ifBlank { tr(R.string.vocale) }, NtnTheme.type.body, maxLines = 1)
                val time = "${formatDuration(player.positionSeconds)} / ${formatDuration(player.durationSeconds)}"
                NtnText(
                    if (sender != null && chatTitle.isNotBlank() && sender != chatTitle) "$chatTitle · $time" else time,
                    NtnTheme.type.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
            NtnText(
                speedLabel(player.speed),
                NtnTheme.type.body,
                Modifier
                    .clip(CircleShape)
                    .background(if (player.speed == 1f) colors.surface else colors.chipSelected)
                    .clickable(role = Role.Button) { player.cycleSpeed() }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                color = if (player.speed == 1f) colors.text else colors.onChipSelected,
            )
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { player.stop() },
                contentAlignment = Alignment.Center,
            ) {
                CloseIcon()
            }
        }
    }
}

private fun speedLabel(speed: Float) = when {
    speed < 1.25f -> "1×"
    speed < 1.75f -> "1,5×"
    else -> "2×"
}

// Quanti punti è alta una colonna: valore da 0 a 31, da 1 a 6 punti.
private fun dotsFor(value: Int): Int = ceil((value / 31f).pow(0.8f) * 6).toInt().coerceIn(1, 6)

// Quanti punti della colonna sono già accesi, dal basso: played va da 0 a 1 su tutta l'onda.
internal fun litDots(column: Int, columns: Int, played: Float, dots: Int): Int =
    ((played * columns - column) * dots).roundToInt().coerceIn(0, dots)

// L'onda mentre si registra: le ultime misure, che entrano da destra e svaniscono a sinistra.
@Composable
internal fun LiveWaveform(levels: SoundLevels, moving: Boolean, on: Color, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(0L) }
    LaunchedEffect(moving) {
        while (moving) withFrameNanos { now = System.nanoTime() }
    }
    Canvas(modifier.height(32.dp).clipToBounds()) {
        val step = 6.dp.toPx()
        val radius = 1.5.dp.toPx()
        val rise = 5.dp.toPx()
        // Il tratto già percorso dall'ultima misura: la colonna nuova entra piano invece di comparire.
        val slide = if (moving) ((now - levels.addedAt) / 100_000_000f).coerceIn(0f, 1f) else 1f
        val count = levels.count
        for (i in 0..ceil(size.width / step).toInt()) {
            val x = size.width - radius - (i + slide - 1f) * step
            if (x < -radius) break
            val index = count - 1 - i
            val dots = if (index < 0) 1 else dotsFor(levels[index])
            val alpha = ((x + radius) / 36.dp.toPx()).coerceIn(0f, 1f) * if (index < 0) 0.3f else 1f
            val top = size.height / 2 - (dots - 1) * rise / 2
            repeat(dots) { j -> drawCircle(on, radius, Offset(x, top + j * rise), alpha) }
        }
    }
}

// 24 colonne da 1 a 6 punti, centrate in altezza. Ascoltando, i punti si accendono uno alla volta dal basso
// e la colonna che suona, con le vicine, si gonfia con il volume.
@Composable
internal fun DotWaveform(
    values: IntArray,
    played: Float,
    on: Color,
    off: Color,
    seekable: Boolean,
    onScrub: (Float) -> Unit,
    onSeek: (Float) -> Unit,
    playing: Boolean = false,
) {
    val columns = remember(values) { resample(values, 24) }
    val swell by androidx.compose.animation.core.animateFloatAsState(
        if (playing) 1f else 0f,
        androidx.compose.animation.core.tween(180),
        label = "onda",
    )
    val latestScrub by androidx.compose.runtime.rememberUpdatedState(onScrub)
    val latestSeek by androidx.compose.runtime.rememberUpdatedState(onSeek)
    Canvas(
        Modifier
            .width((24 * 3 + 23 * 3).dp)
            .height(32.dp)
            .pointerInput(seekable) {
                if (!seekable) return@pointerInput
                detectTapGestures { offset -> latestSeek((offset.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(seekable) {
                if (!seekable) return@pointerInput
                var last = 0f
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        last = (offset.x / size.width).coerceIn(0f, 1f)
                        latestScrub(last)
                    },
                    onDragEnd = { latestSeek(last) },
                    onDragCancel = { latestSeek(last) },
                ) { change, _ ->
                    change.consume()
                    last = (change.position.x / size.width).coerceIn(0f, 1f)
                    latestScrub(last)
                }
            },
    ) {
        val step = 6.dp.toPx()
        val rise = 5.dp.toPx()
        val radius = 1.5.dp.toPx()
        val head = played * columns.size
        // Il volume nel punto che si ascolta, sfumato tra una colonna e la successiva.
        val from = columns.getOrElse(floor(head - 0.5f).toInt().coerceAtLeast(0)) { 0 }
        val to = columns.getOrElse(floor(head + 0.5f).toInt()) { 0 }
        val volume = (from + (to - from) * (head + 0.5f - floor(head + 0.5f))) / 31f
        columns.forEachIndexed { i, value ->
            val near = (1f - abs(i + 0.5f - head) / 2.2f).coerceAtLeast(0f) * swell
            val dots = dotsFor(value)
            val lit = litDots(i, columns.size, played, dots)
            val x = radius + i * step
            val bottom = size.height / 2 + (dots - 1) * rise / 2
            repeat(dots) { j ->
                drawCircle(if (j < lit) on else off, radius * (1f + near * (0.25f + 0.35f * volume)), Offset(x, bottom - j * rise))
            }
        }
    }
}
