package it.ntngram.app

import it.ntngram.app.tdlib.SecretState
import it.ntngram.app.designsystem.ActionRow
import it.ntngram.app.designsystem.LockIcon
import androidx.compose.ui.text.font.FontFamily
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.Chip
import it.ntngram.app.designsystem.ChoiceRows
import it.ntngram.app.designsystem.ForwardIcon
import it.ntngram.app.designsystem.NtnSwitch
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.tdlib.ChatCounts
import it.ntngram.app.tdlib.ChatKind
import it.ntngram.app.tdlib.ChatMute
import it.ntngram.app.tdlib.ChatProfile
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.Media
import it.ntngram.app.tdlib.MediaFilter
import it.ntngram.app.tdlib.Member
import it.ntngram.app.tdlib.MemberRole
import it.ntngram.app.tdlib.Presence
import it.ntngram.app.tdlib.SharedMedia
import it.ntngram.app.tdlib.TelegramEngine
import it.ntngram.app.tdlib.TextLink
import kotlinx.coroutines.launch

private enum class ProfilePage { Main, Media, Files, Links, AutoDelete, SecretKey }

// I filtri della pagina "Foto e video".
private val MediaFilters = listOf(
    MediaFilter.All to R.string.tutti,
    MediaFilter.Photos to R.string.foto,
    MediaFilter.Videos to R.string.filtro_video,
)

private val AutoDeleteChoices: List<Pair<String, Int>> = listOf(
    tr(R.string.disattivati) to 0,
    tr(R.string.dopo_1_giorno) to 24 * 3600,
    tr(R.string.dopo_1_settimana) to 7 * 24 * 3600,
    tr(R.string.dopo_1_mese) to 31 * 24 * 3600,
)

// Scheda di una chat: nome in serif, griglia di
// cerchi e quadrati del Meteo con i numeri a punti, poi le impostazioni.
@Composable
fun ChatProfileScreen(
    telegram: TelegramEngine,
    chatId: Long,
    files: Map<Int, LocalFileState>,
    onDownload: (fileId: Int, priority: Int) -> Unit,
    // Foto, file e link già caricati (vedi SharedGallery.kt).
    shared: SharedLists,
    // Il cerchio "Messaggi": porta alla chat di questa scheda.
    onOpenMessages: () -> Unit,
    // Dalla foto, dal file o dal link al messaggio che lo contiene.
    onShowMessage: (messageId: Long, topicId: Int) -> Unit,
    onCloseSecret: () -> Unit,
    // Un membro del gruppo: si apre la sua scheda.
    onOpenProfile: (Long) -> Unit,
    // Un link toccato in un annuncio sopra un video.
    onLink: (TextLink) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableStateOf(ProfilePage.Main) }
    var mute by remember { mutableStateOf<ChatMute?>(null) }
    var muteAsk by remember { mutableStateOf(false) }
    // La foto, il video o la GIF aperti a tutto schermo.
    var viewing by remember { mutableStateOf<OpenedMedia?>(null) }
    var viewingTopic by remember { mutableStateOf(0) }
    // Foto e video della pagina omonima, e quello da cui parte la galleria aperta a tutto schermo.
    val gallery = shared.gallery
    var galleryAt by remember { mutableStateOf<Int?>(null) }
    var reload by remember { mutableStateOf(0) }
    // Bloccare chiede un secondo tocco; sbloccare no.
    var blockAsk by remember { mutableStateOf(false) }
    // Video e documenti chiesti mentre non erano ancora scaricati: si aprono appena pronti.
    var pendingOpen by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }

    val counts by produceState<ChatCounts?>(null, chatId) {
        value = runCatching { telegram.chatCounts(chatId) }.getOrNull()
    }
    LaunchedEffect(chatId) { mute = runCatching { telegram.chatMute(chatId) }.getOrNull() }

    // Silenziata o no, contando anche la categoria: lo dice la lista chat.
    val chats by telegram.chats.collectAsState()
    SecureScreen(telegram.hasProtectedContent(chatId))
    val archived by telegram.archivedChats.collectAsState()
    val glyph = (context.applicationContext as NtnGramApp).accounts.active.value.glyphChats
    val glyphChats by glyph.ids.collectAsState()
    val summary = chats.firstOrNull { it.id == chatId } ?: archived.firstOrNull { it.id == chatId }
    val muted = summary?.muted ?: (mute?.let { it.mutedUntil != 0 } ?: false)
    // La chiave di una chat segreta c'è solo da quando l'altra persona si collega.
    val profile by produceState<ChatProfile?>(null, chatId, reload, summary?.secret) {
        value = runCatching { telegram.chatProfile(chatId) }.getOrNull() ?: value
    }
    var secretAsk by remember { mutableStateOf(false) }
    if (secretAsk) profile?.let { SecretStartDialog(chatId, it.title, onDismiss = { secretAsk = false }) }
    var closeAsk by remember { mutableStateOf(false) }
    if (closeAsk) SecretCloseDialog(onCloseSecret, onDismiss = { closeAsk = false })

    LaunchedEffect(files, pendingOpen) {
        val ready = pendingOpen.filterKeys { files[it]?.path != null }
        ready.forEach { (fileId, mimeType) -> openFile(context, files[fileId]?.path ?: return@forEach, mimeType) }
        if (ready.isNotEmpty()) pendingOpen = pendingOpen - ready.keys
    }

    fun openMedia(item: SharedMedia) {
        val media = item.media
        viewerFor(item.kind, media)?.let {
            viewing = OpenedMedia(item.messageId, item.kind, media, it)
            viewingTopic = item.topicId
            return
        }
        val path = files[media.fileId]?.path
        if (path != null) {
            openFile(context, path, media.mimeType)
        } else {
            onDownload(media.fileId, USER_DOWNLOAD)
            pendingOpen = pendingOpen + (media.fileId to media.mimeType)
        }
    }

    fun setMute(seconds: Int) {
        scope.launch {
            runCatching { telegram.setChatMute(chatId, seconds) }
            mute = runCatching { telegram.chatMute(chatId) }.getOrNull()
        }
    }

    if (muteAsk) profile?.let { MuteDialog(it.title, it.kind, muted, ::setMute, onDismiss = { muteAsk = false }) }

    fun toggleBlock() {
        val blockedNow = profile?.blocked == true
        if (!blockedNow && !blockAsk) {
            blockAsk = true
            return
        }
        blockAsk = false
        scope.launch {
            runCatching { telegram.setChatBlocked(chatId, !blockedNow) }
            reload++
        }
    }

    if (page != ProfilePage.Main) BackHandler { page = ProfilePage.Main }
    val info = profile
    when (page) {
        ProfilePage.Media -> {
            val grid = rememberLazyListState()
            val items = gallery.items
            // Vicino al fondo si chiedono i più vecchi; con la griglia vuota è già il fondo.
            LaunchedEffect(gallery.filter, items?.size, gallery.hasMore) {
                if (!gallery.hasMore) return@LaunchedEffect
                snapshotFlow { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= grid.layoutInfo.totalItemsCount - 8 }
                    .collect { if (it) gallery.more() }
            }
            SubPage(tr(R.string.foto_e_video), { page = ProfilePage.Main }, grid) {
                item {
                    Row(Modifier.padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MediaFilters.forEach { (only, label) ->
                            Chip(tr(label), 0, selected = gallery.filter == only) { gallery.choose(only) }
                        }
                    }
                }
                if (items == null) {
                    item { Note(tr(R.string.caricamento)) }
                } else if (items.isEmpty()) {
                    item { Note(tr(if (gallery.filter == MediaFilter.All) R.string.nessuna_foto_o_video_in else R.string.niente_con_questo_filtro)) }
                } else {
                    itemsIndexed(items.chunked(3)) { index, row ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = if (index == 0) 0.dp else 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            row.forEachIndexed { column, item ->
                                MediaTile(item, files, onDownload, Modifier.weight(1f)) { galleryAt = index * 3 + column }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        ProfilePage.Files -> {
            LaunchedEffect(shared) {
                if (shared.files == null) shared.files = runCatching { telegram.sharedFiles(chatId).items }.getOrNull()
            }
            SubPage(tr(R.string.file), { page = ProfilePage.Main }) {
                val items = shared.files
                if (items == null) {
                    item { Note(tr(R.string.caricamento)) }
                } else if (items.isEmpty()) {
                    item { Note(tr(R.string.nessun_documento_in_questa_chat)) }
                } else {
                    itemsIndexed(items, key = { _, item -> item.messageId }) { index, item ->
                        Row(
                            Modifier
                                .padding(top = if (index == 0) 0.dp else 2.dp)
                                .fillMaxWidth()
                                .clip(groupShape(index, items.lastIndex))
                                .background(NtnTheme.colors.surface)
                                .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.weight(1f)) {
                                FileRow(item.media, files, mine = false, onDownload = LocalDownload.current) { openMedia(item) }
                            }
                            ShowMessageButton { onShowMessage(item.messageId, item.topicId) }
                        }
                    }
                }
            }
        }
        ProfilePage.Links -> {
            LaunchedEffect(shared) {
                if (shared.links == null) shared.links = runCatching { telegram.sharedLinks(chatId) }.getOrNull()
            }
            SubPage("Link", { page = ProfilePage.Main }) {
                val items = shared.links
                if (items == null) {
                    item { Note(tr(R.string.caricamento)) }
                } else if (items.isEmpty()) {
                    item { Note(tr(R.string.nessun_link_in_questa_chat)) }
                } else {
                    itemsIndexed(items, key = { _, link -> link.messageId }) { index, link ->
                        SettingRow(
                            title = link.url.removePrefix("https://").removePrefix("http://"),
                            subtitle = link.text.takeIf { it.trim() != link.url }?.replace('\n', ' '),
                            modifier = Modifier.padding(top = if (index == 0) 0.dp else 2.dp),
                            shape = groupShape(index, items.lastIndex),
                            onShowMessage = { onShowMessage(link.messageId, link.topicId) },
                            onClick = {
                                val url = if ("://" in link.url) link.url else "https://${link.url}"
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                            },
                        )
                    }
                }
            }
        }
        ProfilePage.AutoDelete -> SubPage(tr(R.string.messaggi_a_tempo), { page = ProfilePage.Main }) {
            item {
                val current = info?.autoDeleteTime ?: 0
                val choices = if (info?.secret != null) SecretTimers.map { secretTimerLabel(it) to it } else AutoDeleteChoices
                ChoiceRows(
                    choices.map { it.first },
                    choices.indexOfFirst { it.second == current },
                    onSelect = { index ->
                        page = ProfilePage.Main
                        scope.launch {
                            runCatching { telegram.setAutoDelete(chatId, choices[index].second) }
                            reload++
                        }
                    },
                )
            }
            item {
                NtnText(
                    tr(if (info?.secret != null) R.string.segreta_tempo_nota else R.string.i_nuovi_messaggi_si_cancellano),
                    NtnTheme.type.bodySmall,
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                    color = NtnTheme.colors.textSecondary,
                )
            }
        }
        ProfilePage.SecretKey -> SubPage(tr(R.string.chiave_di_sicurezza), { page = ProfilePage.Main }) {
            val key = info?.secretKey ?: return@SubPage
            item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { SecretKeyImage(key) } }
            item {
                NtnText(
                    key.lines.joinToString("\n"),
                    NtnTheme.type.body.copy(fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center),
                    Modifier.fillMaxWidth().padding(top = 20.dp),
                )
            }
            item {
                NtnText(
                    tr(R.string.chiave_nota, info.title),
                    NtnTheme.type.bodySmall,
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp),
                    color = NtnTheme.colors.textSecondary,
                )
            }
        }
        ProfilePage.Main -> MainProfile(
            onSecret = {
                val open = info?.secretChatId
                if (open != null) OpenChatRequest.request(open) else secretAsk = true
            },
            onCloseSecret = { closeAsk = true },
            info = info,
            counts = counts,
            mute = mute,
            muted = muted,
            onAskMute = { muteAsk = true },
            glyphOn = chatId in glyphChats,
            onToggleGlyph = { on -> glyph.set(chatId, on) },
            blockAsk = blockAsk,
            onToggleBlock = ::toggleBlock,
            onOpenPage = {
                // Riaprendo File o Link dalla scheda si richiede l'elenco aggiornato.
                shared.files = null
                shared.links = null
                page = it
            },
            onOpenMember = { userId ->
                scope.launch { runCatching { telegram.privateChat(userId) }.onSuccess(onOpenProfile) }
            },
            onOpenMessages = onOpenMessages,
            onBack = onBack,
        )
    }

    // Si scorre tra gli elementi della griglia, secondo il filtro scelto.
    galleryAt?.let { start ->
        AlbumViewer(
            gallery.items.orEmpty(), start, files, onDownload,
            canSave = { telegram.canSave(chatId, it) },
            onClose = { galleryAt = null },
            total = gallery.count,
            onNearEnd = gallery::more,
            onShowMessage = {
                galleryAt = null
                onShowMessage(it.messageId, it.topicId)
            },
        ) { item, playing, bottom, close ->
            VideoAdLayer({ telegram.videoAds(chatId, item.messageId) }, playing, bottom, onLink, onClose = close)
        }
    }
    viewing?.let { item ->
        val showMessage = {
            viewing = null
            onShowMessage(item.messageId, viewingTopic)
        }
        MediaViewer(item, files, onDownload, canSave = { telegram.canSave(chatId, it) }, onClose = { viewing = null }, onShowMessage = showMessage) { playing, bottom ->
            VideoAdLayer({ telegram.videoAds(chatId, item.messageId) }, playing, bottom, onLink, onClose = { viewing = null })
        }
    }
}

@Composable
private fun MainProfile(
    onSecret: () -> Unit,
    onCloseSecret: () -> Unit,
    info: ChatProfile?,
    counts: ChatCounts?,
    mute: ChatMute?,
    muted: Boolean,
    onAskMute: () -> Unit,
    glyphOn: Boolean,
    onToggleGlyph: (Boolean) -> Unit,
    blockAsk: Boolean,
    onToggleBlock: () -> Unit,
    onOpenPage: (ProfilePage) -> Unit,
    onOpenMember: (Long) -> Unit,
    onOpenMessages: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = NtnTheme.colors
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(colors.background),
        contentPadding = PaddingValues(
            top = insets.calculateTopPadding(),
            bottom = insets.calculateBottomPadding() + 32.dp,
        ),
    ) {
        item {
            // Niente menu: le notifiche si cambiano dalla riga qui sotto.
            Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) { IconCircle(onClick = onBack) { BackIcon() } }
        }
        if (info == null) {
            item { Note(tr(R.string.caricamento)) }
            return@LazyColumn
        }

        item {
            Column(
                Modifier.padding(start = 24.dp, end = 28.dp, top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NtnText(info.title, NtnTheme.type.title.copy(fontSize = 42.sp, lineHeight = 44.sp), Modifier.weight(1f, fill = false))
                    if (info.secret != null) LockIcon(modifier = Modifier.padding(start = 10.dp).size(28.dp))
                }
                val subtitle = info.subtitle()
                if (subtitle.isNotEmpty()) {
                    NtnText(subtitle, NtnTheme.type.bodySmall, color = colors.textSecondary)
                }
            }
        }

        if (info.secret != null) {
            secretRows(info, muted, onAskMute, onOpenPage, onCloseSecret)
            return@LazyColumn
        }

        // Griglia del Meteo: cerchio invertito, quadrato, quadrato, cerchio.
        item {
            Column(
                Modifier
                    .padding(start = 16.dp, end = 16.dp, top = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    CountCircle(tr(R.string.messaggi_2), counts?.messages, inverted = true, Modifier.weight(1f), onClick = onOpenMessages)
                    SquareCard(
                        tr(R.string.foto_e_video),
                        tr(R.string.condivisi, countText(counts?.photosVideos)),
                        Modifier.weight(1f),
                        onClick = { onOpenPage(ProfilePage.Media) },
                    ) {
                        DotShare(counts)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SquareCard(
                        tr(R.string.file),
                        tr(R.string.documenti, countText(counts?.files)),
                        Modifier.weight(1f),
                        onClick = { onOpenPage(ProfilePage.Files) },
                    ) {
                        StackedFiles(Modifier.align(Alignment.CenterHorizontally))
                    }
                    CountCircle("Link", counts?.links, inverted = false, Modifier.weight(1f)) { onOpenPage(ProfilePage.Links) }
                }
            }
        }

        // Righe delle impostazioni.
        val showNotifications = info.kind != ChatKind.Saved
        val showGlyph = glyphMatrixSupported && info.kind != ChatKind.Saved
        val showAutoDelete = info.kind == ChatKind.Private || info.kind == ChatKind.Group
        val showBlock = info.kind == ChatKind.Private
        val settings = listOf(showNotifications, showGlyph, showAutoDelete, info.canStartSecret, showBlock)
        val lastSetting = settings.count { it } - 1
        fun position(row: Int) = settings.take(row).count { it }
        fun rowModifier(row: Int) = Modifier.padding(horizontal = 16.dp).padding(top = if (position(row) == 0) 0.dp else 2.dp)
        if (lastSetting >= 0) item { Label(tr(R.string.impostazioni)) }
        if (showNotifications) {
            item {
                SettingRow(
                    tr(R.string.notifiche),
                    notificationsText(mute, muted),
                    rowModifier(0),
                    groupShape(position(0), lastSetting),
                    checked = !muted,
                    onClick = onAskMute,
                )
            }
        }
        if (showGlyph) {
            item {
                SettingRow(
                    "Glyph Matrix",
                    if (info.kind == ChatKind.Private) tr(R.string.mostra_la_sua_iniziale_sul) else tr(R.string.mostra_l_iniziale_della_chat),
                    rowModifier(1),
                    groupShape(position(1), lastSetting),
                    checked = glyphOn,
                    onClick = { onToggleGlyph(!glyphOn) },
                )
            }
        }
        if (showAutoDelete) {
            item {
                SettingRow(
                    tr(R.string.messaggi_a_tempo),
                    AutoDeleteChoices.firstOrNull { it.second == info.autoDeleteTime }?.first ?: autoDeleteText(info.autoDeleteTime),
                    rowModifier(2),
                    groupShape(position(2), lastSetting),
                    onClick = { onOpenPage(ProfilePage.AutoDelete) },
                )
            }
        }

        if (info.canStartSecret) {
            item {
                SettingRow(
                    tr(R.string.chat_segreta),
                    tr(if (info.secretChatId != null) R.string.segreta_aperta_qui else R.string.segreta_solo_voi),
                    rowModifier(3),
                    groupShape(position(3), lastSetting),
                    onClick = onSecret,
                )
            }
        }

        if (showBlock) {
            item {
                SettingRow(
                    tr(R.string.utente_bloccato),
                    when {
                        info.blocked -> tr(R.string.non_puo_scriverti_tocca_per)
                        blockAsk -> tr(R.string.tocca_di_nuovo_per_bloccarlo)
                        else -> tr(R.string.se_lo_blocchi_non_potra)
                    },
                    rowModifier(4),
                    groupShape(position(4), lastSetting),
                    checked = info.blocked,
                    onClick = onToggleBlock,
                )
            }
        }

        val details = info.details()
        if (details.isNotEmpty()) {
            item { Label("Info") }
            itemsIndexed(details) { index, (label, value) ->
                SettingRow(
                    value,
                    label,
                    Modifier.padding(horizontal = 16.dp).padding(top = if (index == 0) 0.dp else 2.dp),
                    groupShape(index, details.lastIndex),
                )
            }
        }

        if (info.members.isNotEmpty()) {
            item { Label(tr(R.string.membri, info.memberCount)) }
            itemsIndexed(info.members, key = { _, member -> member.userId }) { index, member ->
                MemberRow(
                    member,
                    Modifier.padding(horizontal = 16.dp).padding(top = if (index == 0) 0.dp else 2.dp),
                    groupShape(index, info.members.lastIndex),
                ) { onOpenMember(member.userId) }
            }
        }
    }
}

// La scheda di una chat segreta: le sue impostazioni, e il modo di chiuderla.
private fun LazyListScope.secretRows(
    info: ChatProfile,
    muted: Boolean,
    onAskMute: () -> Unit,
    onOpenPage: (ProfilePage) -> Unit,
    onCloseSecret: () -> Unit,
) {
    val open = info.secret != SecretState.Closed
    val last = if (!open) 0 else if (info.secretKey != null) 2 else 1
    val row = Modifier.padding(horizontal = 16.dp)
    item { Label(tr(R.string.impostazioni)) }
    if (open) {
        item {
            SettingRow(
                tr(R.string.messaggi_a_tempo),
                if (info.autoDeleteTime > 0) tr(R.string.segreta_dopo_la_lettura, secretTimerLabel(info.autoDeleteTime)) else tr(R.string.disattivati),
                row,
                groupShape(0, last),
                // Il tempo si può cambiare solo quando l'altra persona c'è.
                onClick = if (info.secret == SecretState.Ready) ({ onOpenPage(ProfilePage.AutoDelete) }) else null,
            )
        }
    }
    if (open && info.secretKey != null) {
        item {
            SettingRow(tr(R.string.chiave_di_sicurezza), tr(R.string.chiave_sottotitolo), row.padding(top = 2.dp), groupShape(1, last), onClick = { onOpenPage(ProfilePage.SecretKey) })
        }
    }
    item {
        SettingRow(
            tr(R.string.notifiche),
            tr(if (muted) R.string.silenziate else R.string.segreta_notifiche),
            row.padding(top = if (open) 2.dp else 0.dp),
            groupShape(last, last),
            checked = !muted,
            onClick = onAskMute,
        )
    }
    item {
        ActionRow(
            tr(if (open) R.string.segreta_chiudi else R.string.elimina_la_chat),
            onClick = onCloseSecret,
            modifier = row.padding(top = 24.dp),
            color = NtnTheme.colors.danger,
        )
    }
}

@Composable
private fun Label(text: String) {
    SectionLabel(text, Modifier.padding(start = 12.dp))
}

@Composable
private fun Note(text: String) {
    NtnText(
        text,
        NtnTheme.type.body,
        Modifier.padding(start = 24.dp, top = 32.dp),
        color = NtnTheme.colors.textSecondary,
    )
}

@Composable
private fun IconCircle(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

// Pagina interna della scheda: freccia, titolo serif e un elenco.
@Composable
private fun SubPage(title: String, onBack: () -> Unit, state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(NtnTheme.colors.background),
        state = state,
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = insets.calculateTopPadding(),
            bottom = insets.calculateBottomPadding() + 32.dp,
        ),
    ) {
        item {
            Box(Modifier.padding(top = 8.dp)) { IconCircle(onClick = onBack) { BackIcon() } }
        }
        item {
            NtnText(title, NtnTheme.type.title, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 24.dp))
        }
        content()
    }
}

private fun countText(count: Int?): String = if (count == null || count < 0) "—" else count.toString()

// Cerchio con etichetta e numero a punti; quello dei messaggi è invertito.
@Composable
internal fun CountCircle(label: String, count: Int?, inverted: Boolean, modifier: Modifier, onClick: (() -> Unit)?) {
    val colors = NtnTheme.colors
    val textColor = if (inverted) colors.onInverse else colors.text
    val number = countText(count)
    val size = when {
        number.length <= 4 -> 46.sp
        number.length == 5 -> 38.sp
        else -> 30.sp
    }
    Column(
        modifier
            .aspectRatio(1f)
            .clip(CircleShape)
            .background(if (inverted) colors.inverse else colors.surface)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NtnText(label.uppercase(), NtnTheme.type.label.copy(textAlign = TextAlign.Center), Modifier.padding(horizontal = 24.dp), color = textColor, maxLines = 2)
        NtnText(number, NtnTheme.type.number.copy(fontSize = size, lineHeight = size), color = textColor, maxLines = 1)
    }
}

@Composable
internal fun SquareCard(
    title: String,
    subtitle: String,
    modifier: Modifier,
    onClick: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(NtnTheme.colors.surface)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        NtnText(title, NtnTheme.type.body.copy(fontSize = 18.sp, lineHeight = 24.sp), maxLines = 1)
        Spacer(Modifier.height(4.dp))
        NtnText(subtitle, NtnTheme.type.bodySmall.copy(fontSize = 13.sp), color = NtnTheme.colors.textSecondary, maxLines = 1)
        Spacer(Modifier.weight(1f))
        content()
    }
}

// 4 righe da 8 punti: le colonne accese dicono quanta parte dei messaggi sono foto e video.
@Composable
private fun DotShare(counts: ChatCounts?) {
    val on = NtnTheme.colors.text
    val off = NtnTheme.colors.idle
    val photos = counts?.photosVideos ?: -1
    val total = counts?.messages ?: -1
    val lit = when {
        photos <= 0 -> 0
        total <= 0 -> 3
        else -> Math.ceil(photos * 8.0 / total).toInt().coerceIn(1, 8)
    }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(5.dp * 4 + 10.dp * 3),
    ) {
        val dot = 5.dp.toPx()
        val gap = 10.dp.toPx()
        val column = size.width / 8
        for (row in 0 until 4) {
            for (col in 0 until 8) {
                drawCircle(
                    if (col < lit) on else off,
                    radius = dot / 2,
                    center = Offset(column * col + column / 2, dot / 2 + row * (dot + gap)),
                )
            }
        }
    }
}

// Tre fogli impilati a tratto sottile, quello dietro tratteggiato.
@Composable
private fun StackedFiles(modifier: Modifier) {
    val color = NtnTheme.colors.text
    Canvas(modifier.size(110.dp, 72.dp)) {
        val s = size.width / 110f
        val stroke = 1.dp.toPx()
        val radius = CornerRadius(6 * s)
        drawRoundRect(
            color,
            Offset(26 * s, 2 * s),
            Size(58 * s, 44 * s),
            radius,
            style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2 * s, 3 * s))),
        )
        drawRoundRect(color.copy(alpha = 0.6f), Offset(18 * s, 12 * s), Size(74 * s, 48 * s), radius, style = Stroke(stroke))
        drawRoundRect(color, Offset(10 * s, 22 * s), Size(90 * s, 48 * s), radius, style = Stroke(stroke))
    }
}

// La freccia al margine destro di un file o di un link: porta al messaggio di origine.
@Composable
private fun ShowMessageButton(onClick: () -> Unit) {
    val label = tr(R.string.vai_al_messaggio)
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        ForwardIcon(NtnTheme.colors.textSecondary)
    }
}

// Riga delle impostazioni: titolo 18, sottotitolo grigio, interruttore facoltativo.
// onShowMessage: la freccia che porta al messaggio, per i link.
@Composable
private fun SettingRow(
    title: String,
    subtitle: String?,
    modifier: Modifier,
    shape: RoundedCornerShape,
    checked: Boolean? = null,
    onShowMessage: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(shape)
            .background(NtnTheme.colors.surface)
            .then(if (onClick != null) Modifier.clickable(role = if (checked != null) Role.Switch else Role.Button, onClick = onClick) else Modifier)
            .padding(start = 20.dp, end = if (onShowMessage != null) 8.dp else 20.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            NtnText(title, NtnTheme.type.body.copy(fontSize = 18.sp, lineHeight = 24.sp))
            if (!subtitle.isNullOrBlank()) {
                NtnText(subtitle, NtnTheme.type.bodySmall, color = NtnTheme.colors.textSecondary, maxLines = 3)
            }
        }
        if (checked != null) {
            Spacer(Modifier.width(16.dp))
            NtnSwitch(checked)
        }
        if (onShowMessage != null) ShowMessageButton(onShowMessage)
    }
}

private fun ChatProfile.subtitle(): String = if (secret != null) tr(R.string.segreta_solo_qui) else when (kind) {
    ChatKind.Private -> listOfNotNull(username?.let { "@$it" }, presence.label().takeIf { it.isNotEmpty() }).joinToString(" · ")
    ChatKind.Group -> listOfNotNull(
        username?.let { "@$it" },
        if (memberCount > 0) people(memberCount, tr(R.string.membro), tr(R.string.membri_2)) else tr(R.string.gruppo_2),
    ).joinToString(" · ")
    ChatKind.Channel -> listOfNotNull(
        username?.let { "@$it" },
        if (memberCount > 0) people(memberCount, tr(R.string.iscritto), tr(R.string.iscritti)) else tr(R.string.canale_2),
    ).joinToString(" · ")
    ChatKind.Saved -> tr(R.string.i_tuoi_appunti_su_tutti)
}

private fun people(count: Int, one: String, many: String) = if (count == 1) "1 $one" else "$count $many"

// Le righe "Info": il nome utente è già sotto il titolo.
private fun ChatProfile.details(): List<Pair<String, String>> = buildList {
    phoneNumber?.let { add(tr(R.string.telefono) to "+$it") }
    bio?.let { add("Bio" to it) }
    description?.let { add(tr(R.string.descrizione) to it) }
    if (username == null) inviteLink?.let { add(tr(R.string.link_d_invito) to it) }
}

private fun notificationsText(mute: ChatMute?, muted: Boolean): String = when {
    mute == null || mute.useDefault -> if (muted) tr(R.string.silenziate) else tr(R.string.attive)
    mute.mutedUntil == 0 -> tr(R.string.attive)
    mute.mutedUntil == Int.MAX_VALUE -> tr(R.string.silenziate)
    else -> tr(R.string.silenziate_fino, formatMuteEnd(mute.mutedUntil))
}

private fun autoDeleteText(seconds: Int): String = when {
    seconds <= 0 -> tr(R.string.disattivati)
    seconds < 24 * 3600 -> tr(R.string.dopo_ore, seconds / 3600)
    else -> tr(R.string.dopo_giorni, seconds / (24 * 3600))
}

// "alle 18:30" se è oggi, altrimenti "a giovedì alle 18:30".
private fun formatMuteEnd(unixSeconds: Int): String {
    val time = zoned(unixSeconds)
    val today = java.time.LocalDate.now(time.zone)
    val hour = formatHour(unixSeconds)
    return if (time.toLocalDate() == today) {
        tr(R.string.alle, hour)
    } else {
        tr(R.string.giorno_alle, time.format(java.time.format.DateTimeFormatter.ofPattern("EEEE", textLocale)), hour)
    }
}

// Riquadro della griglia: anteprima tagliata a quadrato, con la durata sui video.
@Composable
private fun MediaTile(
    item: SharedMedia,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val previewId = item.media.previewFileId
    val preview = previewId?.let { files[it] }
    LaunchedEffect(previewId) {
        if (previewId != null && preview?.path == null) onDownload(previewId, 1)
    }
    val image = rememberImage(preview?.path, item.media.miniThumbnail, 360)
    Box(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(4.dp))
            .background(NtnTheme.colors.raised)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        if (image != null) {
            Image(image, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        if (item.kind == ContentKind.Video) {
            NtnText(
                formatDuration(item.media.duration),
                NtnTheme.type.label.copy(fontSize = 11.sp, letterSpacing = 0.sp),
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                color = Color.White,
            )
        }
    }
}

@Composable
private fun MemberRow(member: Member, modifier: Modifier, shape: RoundedCornerShape, onClick: () -> Unit) {
    val colors = NtnTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(shape)
            .background(colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PhotoAvatar(member.name.initial(), member.photo, size = 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            NtnText(member.name.ifBlank { tr(R.string.account_eliminato) }, NtnTheme.type.body.copy(fontSize = 18.sp, lineHeight = 24.sp), maxLines = 1)
            val presence = member.presence.label()
            if (presence.isNotEmpty()) {
                NtnText(
                    presence,
                    NtnTheme.type.bodySmall,
                    color = if (member.presence is Presence.Online) colors.text else colors.textSecondary,
                    maxLines = 1,
                )
            }
        }
        val role = when (member.role) {
            MemberRole.Owner -> tr(R.string.proprietario)
            MemberRole.Admin -> tr(R.string.amministratore)
            MemberRole.Member -> null
        }
        if (role != null) {
            Spacer(Modifier.width(8.dp))
            NtnText(role, NtnTheme.type.bodySmall, color = colors.textSecondary)
        }
    }
}
