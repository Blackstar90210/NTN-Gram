package it.ntngram.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.Avatar
import it.ntngram.app.tdlib.AvatarPhoto
import it.ntngram.app.tdlib.LocalFileState

// I file scaricati e il modo di scaricarne altri, per le foto di profilo: così ogni
// riga non deve farseli passare da tutte le pagine sopra di lei.
val LocalFiles = compositionLocalOf<State<Map<Int, LocalFileState>>> { mutableStateOf(emptyMap()) }
// Foto di profilo accese o spente nelle impostazioni.
val LocalShowPhotos = compositionLocalOf { true }
val LocalDownload = compositionLocalOf<(Int, Int) -> Unit> { { _, _ -> } }
// La X del tasto di download.
val LocalCancelDownload = compositionLocalOf<(Int) -> Unit> { { } }

// La foto di profilo in un cerchio. Finché non c'è (o se la persona non l'ha messa)
// resta l'iniziale; mentre scarica si vede l'anteprima sfocata che manda Telegram.
@Composable
fun PhotoAvatar(initial: String, photo: AvatarPhoto?, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    if (photo == null || !LocalShowPhotos.current) {
        Avatar(initial, modifier, size)
        return
    }
    val files = LocalFiles.current
    val download = LocalDownload.current
    val id = photo.fileId
    // Si legge solo il percorso di questo file: la mappa cambia a ogni download.
    val path by remember(id, files) { derivedStateOf { files.value[id]?.path } }
    LaunchedEffect(id) {
        if (path == null) download(id, 1)
    }
    val side = with(LocalDensity.current) { size.roundToPx() }
    val image = rememberImage(path, photo.mini, side)
    if (image == null) {
        Avatar(initial, modifier, size)
    } else {
        Image(image, contentDescription = null, modifier = modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
    }
}
