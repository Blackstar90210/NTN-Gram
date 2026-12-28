package it.ntngram.app

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import it.ntngram.app.tdlib.StyledText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import it.ntngram.app.designsystem.FileIcon
import it.ntngram.app.designsystem.MicIcon
import it.ntngram.app.designsystem.NothingRed
import it.ntngram.app.designsystem.NtnButton
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.PictureIcon
import it.ntngram.app.designsystem.PlayPauseIcon
import it.ntngram.app.designsystem.named
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// Un appunto da salvare: testo, e al massimo un tipo di allegato (foto e video, oppure file, oppure un vocale).
class NewNote(val text: StyledText, val files: List<OutgoingFile>, val voice: RecordedVoice?)

// Il riquadro per scrivere un appunto, nello stile delle finestre dell'app.
@Composable
fun NoteDialog(onDismiss: () -> Unit, onSave: (NewNote) -> Unit) {
    val context = LocalContext.current
    val colors = NtnTheme.colors
    val field = rememberSaveable(saver = MessageField.Saver) { MessageField(StyledText("")) }
    val text by field
    var notice by remember { mutableStateOf<String?>(null) }
    val picked = remember { mutableStateListOf<OutgoingFile>() }
    var voice by remember { mutableStateOf<RecordedVoice?>(null) }
    var saved by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun add(uris: List<Uri>, document: Boolean) {
        val fresh = uris.filter { uri -> picked.none { it.uri == uri } }
        val room = ALBUM_MAX - picked.size
        fresh.take(room).forEach { picked.add(OutgoingFile(it, document)) }
        notice = if (fresh.size > room) tr(R.string.massimo_10) else null
    }
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(ALBUM_MAX)) { add(it, document = false) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { add(it, document = true) }
    fun choosePictures() = pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    fun chooseFiles() = pickFile.launch(arrayOf("*/*"))

    // Il vocale si registra con un tocco e si ferma con un altro. Il lettore dell'anteprima è a parte:
    // con quello dell'app comparirebbe la barra in alto per un vocale che non è ancora un messaggio.
    val appPlayer = LocalVoicePlayer.current
    val recorder = remember { VoiceRecorder(context) }
    val preview = remember { VoicePlayer(context) }
    KeepScreenOn(recorder.recording)
    fun dropVoice() {
        preview.stop()
        voice?.let { File(it.path).delete() }
        voice = null
    }
    DisposableEffect(Unit) {
        onDispose {
            recorder.stop(cancel = true)
            preview.stop()
            if (!saved) dropVoice()
        }
    }
    LaunchedEffect(recorder.recording) {
        while (recorder.recording) {
            recorder.sample()
            delay(100)
        }
    }
    LaunchedEffect(preview.playing) {
        while (preview.playing) {
            preview.tick()
            delay(50)
        }
    }
    fun record() {
        appPlayer.stop()
        notice = if (recorder.start()) null else tr(R.string.non_riesco_ad_avviare_la)
    }
    val askMicrophone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) record() else notice = tr(R.string.senza_il_permesso_del_microfono)
    }

    val empty = text.isBlank() && picked.isEmpty() && voice == null && !recorder.recording
    Dialog(
        onDismissRequest = onDismiss,
        // Un tocco fuori per sbaglio non deve buttare via quello che si è preparato.
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = empty),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(colors.menu)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(8.dp))
            NtnText(tr(R.string.nuovo_appunto), NtnTheme.type.headline.copy(fontSize = 24.sp, lineHeight = 30.sp))
            Spacer(Modifier.height(16.dp))
            FormatMenu(field.state) { menu -> BasicTextField(
                state = field.state,
                modifier = menu
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 240.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.raised)
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .focusRequester(focus),
                textStyle = NtnTheme.type.body.copy(color = colors.text),
                cursorBrush = SolidColor(colors.text),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                inputTransformation = ReplacedFormat,
                decorator = TextFieldDecorator { inner ->
                    Box {
                        if (text.isEmpty()) NtnText(tr(R.string.scrivi_appunto), NtnTheme.type.body, color = colors.textSecondary)
                        inner()
                    }
                },
            ) }
            Spacer(Modifier.height(8.dp))
            val recorded = voice
            when {
                recorder.recording -> VoicePanel {
                    Box(Modifier.size(10.dp).background(NothingRed, CircleShape))
                    Spacer(Modifier.width(12.dp))
                    NtnText(
                        formatDuration(recorder.seconds),
                        NtnTheme.type.body.copy(fontFamily = NtnTheme.type.number.fontFamily),
                        Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(colors.inverse)
                            .clickable(role = Role.Button) {
                                voice = recorder.stop(cancel = false)
                                if (voice == null) notice = tr(R.string.vocale_troppo_corto)
                            }
                            .padding(horizontal = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) { NtnText(tr(R.string.ferma), NtnTheme.type.body, color = colors.onInverse) }
                }
                recorded != null -> VoicePanel {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(colors.inverse)
                            .clickable(role = Role.Button) { preview.toggle(PREVIEW_ID, recorded.path) },
                        contentAlignment = Alignment.Center,
                    ) { PlayPauseIcon(playing = preview.playing, color = colors.onInverse) }
                    Spacer(Modifier.width(12.dp))
                    DotWaveform(
                        values = recorded.waveform,
                        played = preview.progress,
                        on = colors.text,
                        off = colors.textSecondary.copy(alpha = 0.5f),
                        seekable = false,
                        playing = preview.playing,
                        onScrub = {},
                        onSeek = {},
                    )
                    Spacer(Modifier.width(10.dp))
                    NtnText(
                        formatDuration(if (preview.fileId != null) preview.positionSeconds else recorded.duration),
                        NtnTheme.type.bodySmall.copy(fontSize = 12.sp),
                        Modifier.weight(1f),
                        color = colors.textSecondary,
                        maxLines = 1,
                    )
                    RemoveButton(Modifier.size(48.dp), colors.text, ::dropVoice)
                }
                picked.isEmpty() -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AttachButton(tr(R.string.foto_o_video), { PictureIcon() }, ::choosePictures)
                    AttachButton(tr(R.string.file), { FileIcon() }, ::chooseFiles)
                    AttachButton(tr(R.string.vocale), { MicIcon(colors.text) }) {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            record()
                        } else {
                            askMicrophone.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                }
                picked.first().document -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    picked.forEachIndexed { index, item -> FileLine(item, index, picked.lastIndex) { picked.remove(item) } }
                    if (picked.size < ALBUM_MAX) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(4.dp, 4.dp, 16.dp, 16.dp))
                                .background(colors.surface)
                                .clickable(role = Role.Button, onClick = ::chooseFiles)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { DotPlus(colors.text, arm = 1) }
                            Spacer(Modifier.width(12.dp))
                            NtnText(tr(R.string.aggiungi_un_file), NtnTheme.type.body)
                        }
                    }
                }
                else -> LazyRow(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(picked, key = { it.uri.toString() }) { item ->
                        Box(Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)).background(colors.raised)) {
                            PickedThumb(item, 256)
                            VideoLength(item.uri, Modifier.align(Alignment.BottomStart))
                            RemoveButton(
                                Modifier.align(Alignment.TopEnd).padding(4.dp).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)),
                                Color.White,
                            ) { picked.remove(item) }
                        }
                    }
                    if (picked.size < ALBUM_MAX) {
                        item {
                            Box(
                                Modifier
                                    .size(84.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.dialogButton)
                                    .clickable(role = Role.Button, onClick = ::choosePictures)
                                    .named(tr(R.string.aggiungi)),
                                contentAlignment = Alignment.Center,
                            ) { DotPlus(colors.text) }
                        }
                    }
                }
            }
            notice?.let { NtnText(it, NtnTheme.type.bodySmall, Modifier.padding(top = 8.dp), color = colors.danger) }
            Spacer(Modifier.height(16.dp))
            NtnButton(
                tr(R.string.salva),
                {
                    saved = true
                    onSave(NewNote(field.styled.trimmed(), picked.toList(), voice))
                },
                enabled = !empty && !recorder.recording,
            )
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) { NtnText(tr(R.string.annulla), NtnTheme.type.body, color = colors.textSecondary) }
        }
    }
}

// Il vocale in anteprima non è un file di Telegram: un numero che quelli non usano.
private const val PREVIEW_ID = -1

@Composable
private fun VoicePanel(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .background(NtnTheme.colors.dialogButton, RoundedCornerShape(24.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

// Sui video scelti, quanto durano.
@Composable
private fun VideoLength(uri: Uri, modifier: Modifier) {
    val context = LocalContext.current
    val seconds by produceState<Int?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            if (context.contentResolver.getType(uri)?.startsWith("video/") != true) return@withContext null
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { (it / 1000).toInt() }
            } catch (e: RuntimeException) {
                null
            } finally {
                retriever.release()
            }
        }
    }
    seconds?.let {
        NtnText(
            formatDuration(it),
            NtnTheme.type.label.copy(fontSize = 11.sp, letterSpacing = 0.sp),
            modifier.padding(6.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color.White,
        )
    }
}

@Composable
private fun RemoveButton(modifier: Modifier, color: Color, onClick: () -> Unit) {
    Box(
        modifier.clickable(role = Role.Button, onClick = onClick).named(tr(R.string.togli_dall_invio)),
        contentAlignment = Alignment.Center,
    ) { DotCross(color) }
}

@Composable
private fun RowScope.AttachButton(label: String, icon: @Composable () -> Unit, onClick: () -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(NtnTheme.colors.dialogButton)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
    ) {
        icon()
        NtnText(label, NtnTheme.type.bodySmall, maxLines = 1)
    }
}
