package it.ntngram.app

import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.ChoiceRows
import it.ntngram.app.designsystem.NtnSwitch
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.designsystem.SwitchRow
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.Media
import it.ntngram.app.tdlib.TelegramEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Download automatico a griglia: audio, immagini, video e GIF, ciascuno con il Wi-Fi e con i dati mobili,
// più il peso massimo dei video e il roaming. Quel che non si scarica da solo resta col tasto sul fumetto.
@Composable
internal fun AutoDownloadGrid(setting: DataSetting, telegram: TelegramEngine) {
    val grid by setting.grid.collectAsState()
    val scope = rememberCoroutineScope()
    fun change(new: DownloadGrid) {
        scope.launch { setting.setGrid(telegram, new) }
    }
    val saverOn by (LocalContext.current.applicationContext as NtnGramApp).saver.on.collectAsState()
    Hint(tr(R.string.cosa_scarica_ntn_gram_da))
    if (saverOn) Hint(tr(R.string.sospeso_dal_risparmio), NtnTheme.colors.text)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.weight(1f))
        listOf(tr(R.string.dl_wifi), tr(R.string.dl_dati)).forEach {
            NtnText(it.uppercase(), NtnTheme.type.label.copy(textAlign = TextAlign.Center), Modifier.width(64.dp), color = NtnTheme.colors.textSecondary)
        }
    }
    Spacer(Modifier.height(6.dp))
    val rows = listOf(
        Triple(tr(R.string.dl_audio), grid.audioWifi to grid.audioData, { w: Boolean, d: Boolean -> grid.copy(audioWifi = w, audioData = d) }),
        Triple(tr(R.string.dl_immagini), grid.imagesWifi to grid.imagesData, { w: Boolean, d: Boolean -> grid.copy(imagesWifi = w, imagesData = d) }),
        Triple(tr(R.string.dl_video), grid.videoWifi to grid.videoData, { w: Boolean, d: Boolean -> grid.copy(videoWifi = w, videoData = d) }),
        Triple("GIF", grid.gifWifi to grid.gifData, { w: Boolean, d: Boolean -> grid.copy(gifWifi = w, gifData = d) }),
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { index, (label, state, update) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(groupShape(index, rows.lastIndex))
                    .background(NtnTheme.colors.surface)
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NtnText(label, NtnTheme.type.body, Modifier.weight(1f), maxLines = 1)
                GridSwitch(state.first) { change(update(it, state.second)) }
                GridSwitch(state.second) { change(update(state.first, it)) }
            }
        }
    }

    SectionLabel(tr(R.string.dl_limiti))
    NtnText(tr(R.string.dl_video_fino), NtnTheme.type.bodySmall, Modifier.padding(start = 16.dp, bottom = 8.dp), color = NtnTheme.colors.textSecondary)
    ChoiceRows(DataSetting.VideoLimits.map { it.first }, grid.videoLimit, onSelect = { change(grid.copy(videoLimit = it)) })
    Hint(tr(R.string.dl_oltre))
    Hint(tr(R.string.dl_gif_oltre))
    Spacer(Modifier.height(16.dp))
    SwitchRow(
        label = tr(R.string.in_roaming),
        checked = grid.roaming,
        onCheckedChange = { change(grid.copy(roaming = it)) },
        subtitle = tr(if (grid.roaming) R.string.dl_roaming_come_dati else R.string.dl_roaming_mai),
    )
    Hint(tr(R.string.dl_nota))
}

@Composable
private fun GridSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .width(64.dp)
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NtnSwitch(checked)
    }
}

// Scarica da solo il file di un messaggio che si vede, se la griglia lo permette sulla rete di adesso.
// Non riparte quello fermato con la X, e con "Risparmio batteria" si scarica solo al tocco.
@Composable
internal fun AutoDownload(kind: ContentKind, media: Media, file: LocalFileState?, onDownload: (Int, Int) -> Unit) {
    val app = LocalContext.current.applicationContext as NtnGramApp
    val grid by app.data.grid.collectAsState()
    val network by app.networkKind.state.collectAsState()
    val saver by app.saver.on.collectAsState()
    val stopped by remember { app.transfers.stopped(app.accounts.active.value) }.collectAsState(emptySet())
    val wanted = !saver && media.fileId !in stopped && grid.allows(kind, media.size, network)
    val missing = file?.path == null
    LaunchedEffect(media.fileId, wanted, missing) {
        if (!wanted || !missing) return@LaunchedEffect
        // Scorrendo in fretta non si scarica tutto quello che passa.
        delay(400)
        onDownload(media.fileId, 1)
    }
}

// L'immagine da mostrare per un messaggio: l'anteprima, che si scarica da sola, o la foto intera se c'è già.
// Con "Risparmio batteria" anche l'anteprima di una foto aspetta il tocco. Una foto piccola non ha
// un'anteprima a parte (è lo stesso file): se segue la griglia (gridded), decide AutoDownload.
@Composable
internal fun previewPath(
    kind: ContentKind,
    media: Media,
    files: Map<Int, LocalFileState>,
    gridded: Boolean,
    onDownload: (Int, Int) -> Unit,
): String? {
    val saver by (LocalContext.current.applicationContext as NtnGramApp).saver.on.collectAsState()
    val photo = kind == ContentKind.Photo
    val id = media.previewFileId
    val path = id?.let { files[it]?.path }
    val wanted = !photo || (!saver && !(gridded && id == media.fileId))
    LaunchedEffect(id, wanted) {
        if (wanted && id != null && path == null) onDownload(id, 1)
    }
    return path ?: if (photo) files[media.fileId]?.path else null
}
