package it.ntngram.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.MessageItem
import it.ntngram.app.tdlib.SecretMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// Foto, video e videomessaggi che si autodistruggono: il riquadro nella chat e il visualizzatore.

// Il riquadro coperto: si vede solo una macchia di colore, e il file non si scarica finché non si apre.
// I propri non si riaprono, come una lettera già spedita.
@Composable
fun SecretTile(message: MessageItem, onOpen: () -> Unit) {
    val secret = message.secret ?: return
    val video = message.kind == ContentKind.Video
    val title = when {
        secret.seconds > 0 -> tr(if (video) R.string.video_a_tempo else R.string.foto_a_tempo, secret.seconds)
        else -> tr(if (video) R.string.video_da_vedere_una_volta else R.string.foto_da_vedere_una_volta)
    }
    val blot = rememberImage(null, secret.media.miniThumbnail, 0)
    Box(
        Modifier
            .width(240.dp)
            .height(160.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black)
            .then(if (message.outgoing) Modifier else Modifier.clickable(role = Role.Button, onClick = onOpen)),
        contentAlignment = Alignment.Center,
    ) {
        if (blot != null) Image(blot, contentDescription = null, Modifier.fillMaxSize().blur(24.dp), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
        Column(
            Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            NtnText(title, NtnTheme.type.body.copy(textAlign = TextAlign.Center), color = Color.White)
            if (!message.outgoing) NtnText(tr(R.string.tocca_per_vedere), NtnTheme.type.bodySmall, color = Color.White.copy(alpha = 0.75f))
        }
    }
}

// La foto o il video aperto, senza Salva, senza altre app e senza screenshot.
// Telegram si avvisa (onShown) quando il contenuto è davvero sullo schermo: a quel punto TDLib può cancellare
// subito il file. La foto è già in memoria e il video tiene aperto il suo file, quindi si finisce di guardare.
@Composable
fun SecretViewer(
    kind: ContentKind,
    secret: SecretMedia,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    // Il messaggio com'è adesso nella chat, null se non è tra quelli caricati.
    now: MessageItem?,
    onShown: () -> Unit,
    onClose: () -> Unit,
) {
    val media = secret.media
    val live = files[media.fileId]
    val shown by rememberUpdatedState(onShown)
    val close by rememberUpdatedState(onClose)
    // Il file com'era quando è arrivato: dopo la cancellazione l'elenco dei file cambia, ma qui si continua a guardare.
    var kept by remember { mutableStateOf<LocalFileState?>(null) }
    LaunchedEffect(live) { if (kept == null && live?.path != null) kept = live }
    LaunchedEffect(media.fileId) { if (live?.path == null) onDownload(media.fileId, USER_DOWNLOAD) }
    val own = kept?.let { mapOf(media.fileId to it) }

    // A tempo: si chiude da solo quando il tempo finisce o quando TDLib lo ha già cancellato.
    val endsAt = now?.secret?.endsAt?.takeIf { it > 0 } ?: secret.endsAt
    var left by remember { mutableIntStateOf(secret.seconds) }
    if (secret.seconds > 0) {
        LaunchedEffect(endsAt) {
            if (endsAt == 0L) return@LaunchedEffect
            while (true) {
                val millis = endsAt - System.currentTimeMillis()
                if (millis <= 0) break
                left = ((millis + 999) / 1000).toInt()
                delay(millis % 1000 + 1)
            }
            close()
        }
        LaunchedEffect(now?.kind) { if (now?.kind == ContentKind.Expired) close() }
    }

    ViewerDialog(onClose, secure = true) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            when {
                own == null -> {
                    Waiting(live)
                    ViewerClose(onClose)
                }
                kind == ContentKind.VideoNote -> {
                    SecretNote(own.getValue(media.fileId).path.orEmpty(), shown, close)
                    ViewerClose(onClose)
                }
                kind == ContentKind.Video -> VideoScreen(
                    media, own, onDownload, onClose,
                    layer = { playing, _ -> if (playing) LaunchedEffect(Unit) { shown() } },
                    elsewhere = false,
                ) {}
                else -> {
                    SecretPhoto(own.getValue(media.fileId).path.orEmpty(), secret, own, onDownload) { shown() }
                    ViewerClose(onClose)
                }
            }
            if (secret.seconds > 0) {
                NtnText(
                    "$left s",
                    NtnTheme.type.label.copy(fontSize = 13.sp, letterSpacing = 0.sp),
                    Modifier
                        .align(Alignment.TopEnd)
                        .viewerPadding()
                        .padding(20.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun BoxScope.SecretPhoto(
    path: String,
    secret: SecretMedia,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    onShown: () -> Unit,
) {
    // Prima si legge l'immagine, poi si avvisa Telegram: il file sparisce ma la foto resta sullo schermo.
    val image = rememberImage(path, null, FULL_SIDE)
    val unreadable by produceState(false, path) {
        value = withContext(Dispatchers.IO) { !readableImage(path) }
    }
    when {
        image != null -> {
            PhotoPage(secret.media, files, onDownload)
            LaunchedEffect(Unit) { onShown() }
        }
        unreadable -> NtnText(tr(R.string.media_non_mostrato), NtnTheme.type.body, Modifier.align(Alignment.Center).padding(32.dp), color = Color.White)
        else -> Waiting(null)
    }
}

@Composable
private fun BoxScope.Waiting(file: LocalFileState?) {
    NtnText(
        if (file?.downloading == true) "${(file.progress * 100).toInt()}%" else "…",
        NtnTheme.type.label,
        Modifier.align(Alignment.Center),
        color = Color.White,
    )
}
