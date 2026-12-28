package it.ntngram.app

import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import it.ntngram.app.designsystem.CloseIcon
import it.ntngram.app.designsystem.FlagIcon
import it.ntngram.app.designsystem.InfoIcon
import it.ntngram.app.designsystem.MenuItem
import it.ntngram.app.designsystem.MoreIcon
import it.ntngram.app.designsystem.NtnMenu
import it.ntngram.app.designsystem.NtnPanel
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.PanelButton
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.tdlib.Ad
import it.ntngram.app.tdlib.AdReport
import it.ntngram.app.tdlib.ContentKind
import it.ntngram.app.tdlib.LinkKind
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.Media
import it.ntngram.app.tdlib.TextLink
import it.ntngram.app.tdlib.VideoAds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Cosa succede toccando un annuncio: apertura del link, "Info sullo sponsor" e "Segnala annuncio".
class AdActions internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    // Chi disegna l'annuncio può cambiare queste due azioni a ogni ridisegno.
    private val onLink: () -> (TextLink) -> Unit,
    private val onRemove: () -> (Ad?) -> Unit,
) {
    private val telegram = (context.applicationContext as NtnGramApp).telegram

    // Le finestre aperte: l'indirizzo da confermare, le informazioni, i motivi della segnalazione.
    internal var site by mutableStateOf<String?>(null)
    internal var info by mutableStateOf<Ad?>(null)
    internal var choice by mutableStateOf<Pair<Ad, AdReport.Choose>?>(null)
    internal var menu by mutableStateOf(false)

    val busy: Boolean get() = site != null || info != null || choice != null || menu

    // Il tocco si comunica a Telegram, poi si apre il link: quelli di Telegram nell'app, gli altri dopo conferma.
    fun open(ad: Ad, url: String = ad.url, media: Boolean = false, fullscreen: Boolean = false) {
        telegram.adClicked(ad.ref, media, fullscreen)
        if (opensInApp(url)) {
            onLink()(TextLink(0, 0, LinkKind.Url, url))
        } else {
            val address = siteAddress(url)
            if (address != null) site = address else say(R.string.annuncio_link_non_valido)
        }
    }

    // Un link o un @nome dentro il testo dell'annuncio.
    fun openText(ad: Ad, link: TextLink) {
        if (link.kind == LinkKind.Url) {
            open(ad, link.target)
        } else {
            telegram.adClicked(ad.ref)
            onLink()(link)
        }
    }

    fun openVideo(ad: Ad) = telegram.adClicked(ad.ref, media = true)

    fun report(ad: Ad, option: ByteArray = ByteArray(0)) {
        scope.launch {
            when (val result = telegram.reportAd(ad.ref, option)) {
                is AdReport.Choose -> choice = ad to result
                AdReport.Sent -> {
                    say(R.string.annuncio_segnalato)
                    onRemove()(ad)
                }
                AdReport.Hidden -> {
                    say(R.string.annunci_nascosti)
                    onRemove()(null)
                }
                AdReport.NeedsPremium -> say(R.string.annunci_serve_premium)
                AdReport.Expired -> say(R.string.annuncio_scaduto)
                AdReport.Failed -> say(R.string.annuncio_segnalazione_fallita)
            }
        }
    }

    private fun say(text: Int) = Toast.makeText(context, tr(text), Toast.LENGTH_LONG).show()
}

// onRemove: l'annuncio segnalato va tolto; null = tutti.
@Composable
fun rememberAdActions(onLink: (TextLink) -> Unit, onRemove: (Ad?) -> Unit): AdActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val link by rememberUpdatedState(onLink)
    val remove by rememberUpdatedState(onRemove)
    return remember { AdActions(context, scope, { link }, { remove }) }
}

@Composable
fun AdDialogs(actions: AdActions) {
    val colors = NtnTheme.colors
    actions.site?.let { address -> SitePanel(address, tr(R.string.annuncio_aprire_sito_testo)) { actions.site = null } }
    actions.info?.let { ad ->
        NtnPanel(
            title = tr(R.string.annuncio_info_sponsor),
            text = listOf(ad.sponsorInfo, ad.additionalInfo).filter { it.isNotBlank() }.joinToString("\n\n"),
            buttons = listOf(PanelButton(tr(R.string.chiudi)) {}),
            onDismiss = { actions.info = null },
        )
    }
    actions.choice?.let { (ad, choose) ->
        NtnPanel(
            title = tr(R.string.annuncio_segnala),
            text = listOf(choose.title, tr(R.string.annuncio_segnala_testo)).filter { it.isNotBlank() }.joinToString("\n"),
            buttons = listOf(PanelButton(tr(R.string.annulla)) {}),
            onDismiss = { actions.choice = null },
        ) { close ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                choose.options.forEachIndexed { index, option ->
                    NtnText(
                        option.text,
                        NtnTheme.type.body,
                        Modifier
                            .fillMaxWidth()
                            .clip(groupShape(index, choose.options.lastIndex))
                            .background(colors.dialogButton)
                            .clickable(role = Role.Button) { close { actions.report(ad, option.id) } }
                            .padding(16.dp),
                    )
                }
            }
        }
    }
}

// Chiama onShown quando l'elemento è per intero sullo schermo, con l'app davanti e niente aperto sopra (active).
@Composable
private fun Modifier.onFullyShown(ad: Ad, active: Boolean, onShown: () -> Unit): Modifier {
    var whole by remember(ad.ref) { mutableStateOf(false) }
    val resumed = rememberResumed()
    LaunchedEffect(ad.ref, whole, active, resumed) { if (whole && active && resumed) onShown() }
    return onGloballyPositioned { place ->
        // I limiti nella finestra sono già ritagliati da quello che copre la lista.
        val seen = place.boundsInWindow()
        whole = place.size.height > 0 && seen.height >= place.size.height - 1 && seen.width >= place.size.width - 1
    }
}

@Composable
private fun rememberResumed(): Boolean {
    val context = LocalContext.current
    val owner = remember(context) { context.lifecycleOwner() } ?: return true
    var resumed by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, _ -> resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return resumed
}

@Composable
private fun accentOf(ad: Ad, background: Color): Color {
    val telegram = (LocalContext.current.applicationContext as NtnGramApp).telegram
    val extra by telegram.accentColors.collectAsState()
    val text = NtnTheme.colors.text
    return remember(ad.colorId, extra, background, text) { adAccent(ad.colorId, extra, background, text) }
}

@Composable
private fun AdLabel(ad: Ad, color: Color, modifier: Modifier = Modifier) = NtnText(
    tr(if (ad.recommended) R.string.annuncio_consigliato else R.string.annuncio_sponsorizzato).uppercase(),
    NtnTheme.type.label,
    modifier,
    color = color,
)

// I tre puntini: compaiono solo se c'è qualcosa da scegliere.
@Composable
private fun AdMore(ad: Ad, actions: AdActions, color: Color, modifier: Modifier = Modifier) {
    val hasInfo = ad.sponsorInfo.isNotBlank() || ad.additionalInfo.isNotBlank()
    if (!hasInfo && !ad.canReport) return
    var open by remember(ad.ref) { mutableStateOf(false) }
    DisposableEffect(open) {
        actions.menu = open
        onDispose { actions.menu = false }
    }
    Box(modifier) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { open = true },
            contentAlignment = Alignment.Center,
        ) {
            MoreIcon(color, Modifier.size(20.dp))
        }
        if (open) {
            NtnMenu(
                buildList {
                    if (hasInfo) add(MenuItem(tr(R.string.annuncio_info_sponsor), icon = { InfoIcon(it) }) { actions.info = ad })
                    if (ad.canReport) add(MenuItem(tr(R.string.annuncio_segnala), destructive = true, icon = { FlagIcon(it) }) { actions.report(ad) })
                },
                onDismiss = { open = false },
                alignEnd = true,
            )
        }
    }
}

@Composable
private fun AdText(ad: Ad, actions: AdActions, size: Int, modifier: Modifier = Modifier) {
    if (ad.text.isBlank()) return
    var revealed by remember(ad.ref) { mutableStateOf(emptySet<Int>()) }
    val color = NtnTheme.colors.text
    BasicText(
        styledText(ad.text, ad.links, ad.styles, color, revealed, { revealed = revealed + it }, { actions.openText(ad, it) }),
        modifier,
        style = NtnTheme.type.body.copy(fontSize = size.sp, lineHeight = (size + 5).sp, color = color),
        inlineContent = customEmojiContent(ad.styles, color, size.sp),
    )
}

@Composable
private fun AdLogo(logo: Media, files: Map<Int, LocalFileState>, onDownload: (Int, Int) -> Unit, modifier: Modifier = Modifier) {
    val id = logo.previewFileId ?: logo.fileId
    val path = files[id]?.path
    LaunchedEffect(id) { if (path == null) onDownload(id, AD_PRIORITY) }
    val image = rememberImage(path, logo.miniThumbnail, 256)
    Box(modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(NtnTheme.colors.raised)) {
        if (image != null) Image(image, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

// Priorità dei file di un annuncio: sopra i download automatici, sotto quelli chiesti con un tocco.
private const val AD_PRIORITY = 16

// TDLib pretende che foto e video siano sul telefono prima di mostrare l'annuncio, anche con i download automatici spenti.
fun adReady(ad: Ad, files: Map<Int, LocalFileState>): Boolean = ad.fileIds().all { files[it]?.path != null }

private fun Ad.fileIds(): List<Int> = media?.let { listOfNotNull(it.fileId, it.previewFileId).distinct() }.orEmpty()

@Composable
fun PrepareAd(ad: Ad, files: Map<Int, LocalFileState>, onDownload: (Int, Int) -> Unit) {
    val missing = ad.fileIds().filter { files[it]?.path == null }
    LaunchedEffect(ad.ref, missing) { missing.forEach { onDownload(it, AD_PRIORITY) } }
}

// Il riquadro nel canale: staccato dai messaggi, bordo sottile, largo quanto i fumetti.
@Composable
fun AdCard(
    ad: Ad,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    actions: AdActions,
    active: Boolean,
    onShown: () -> Unit,
    onWatch: (Media) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    val accent = accentOf(ad, colors.background)
    val media = ad.media
    Column(
        modifier
            .widthIn(max = 364.dp)
            .fillMaxWidth()
            .border(1.dp, accent, RoundedCornerShape(24.dp))
            .padding(8.dp),
    ) {
        if (media != null) {
            MediaPreview(ad.kind, media, files, onDownload, fill = true, onClick = {
                // Un video si guarda a tutto schermo; foto e GIF portano al link.
                if (ad.kind == ContentKind.Video) {
                    actions.openVideo(ad)
                    onWatch(media)
                } else {
                    actions.open(ad, media = true)
                }
            })
            Spacer(Modifier.height(6.dp))
        }
        Box(Modifier.padding(horizontal = 10.dp)) {
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).onFullyShown(ad, active, onShown)) {
                AdLabel(ad, colors.textSecondary, Modifier.padding(end = 36.dp))
                Row(
                    Modifier
                        .padding(top = if (media == null) 10.dp else 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) { actions.open(ad) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val logo = ad.logo
                    if (media == null && logo != null) AdLogo(logo, files, onDownload)
                    NtnText(ad.title, type.body.copy(fontWeight = FontWeight.SemiBold), color = accent)
                }
                AdText(ad, actions, 16, Modifier.padding(top = if (media == null) 8.dp else 2.dp))
            }
            AdMore(ad, actions, colors.text, Modifier.align(Alignment.TopEnd).offset(x = 14.dp, y = (-8).dp))
        }
        Box(
            Modifier
                .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 8.dp)
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(adTint(accent))
                .clickable(role = Role.Button) { actions.open(ad) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            NtnText(
                ad.button.ifBlank { tr(R.string.apri) },
                type.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
                color = accent,
            )
        }
    }
}

// La barra nella chat con un bot, sotto il nome.
@Composable
fun AdBar(
    ad: Ad,
    files: Map<Int, LocalFileState>,
    onDownload: (Int, Int) -> Unit,
    actions: AdActions,
    active: Boolean,
    onShown: () -> Unit,
) {
    val colors = NtnTheme.colors
    val accent = accentOf(ad, colors.surface)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .clickable(role = Role.Button) { actions.open(ad) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.weight(1f)) {
            Column(Modifier.fillMaxWidth().onFullyShown(ad, active, onShown)) {
                AdLabel(ad, colors.textSecondary, Modifier.padding(end = 36.dp))
                NtnText(ad.title, NtnTheme.type.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), Modifier.padding(top = 4.dp, end = 20.dp), color = accent)
                AdText(ad, actions, 14)
            }
            AdMore(ad, actions, colors.text, Modifier.align(Alignment.TopEnd).offset(x = 14.dp, y = (-16).dp))
        }
        ad.logo?.let { AdLogo(it, files, onDownload) }
    }
}

// Gli annunci sopra il video di un canale, con i tempi decisi da Telegram. bottom: lo spazio dei comandi del lettore.
@Composable
fun BoxScope.VideoAdLayer(
    load: suspend () -> VideoAds?,
    playing: Boolean,
    bottom: Dp,
    onLink: (TextLink) -> Unit,
    onClose: () -> Unit,
) {
    val telegram = (LocalContext.current.applicationContext as NtnGramApp).telegram
    val ads by produceState<VideoAds?>(null) { value = load() }
    val clock = remember(ads) { ads?.let(::VideoAdClock) } ?: return
    val actions = rememberAdActions(
        // Un link di Telegram apre una chat: il video si chiude prima.
        onLink = {
            onClose()
            onLink(it)
        },
        onRemove = { if (it == null) clock.stop() else clock.hide() },
    )
    // Con un menu o una finestra dell'annuncio aperti il tempo aspetta.
    val running = playing && !actions.busy
    LaunchedEffect(clock, running) {
        var last = SystemClock.elapsedRealtime()
        while (running) {
            delay(100)
            val now = SystemClock.elapsedRealtime()
            clock.advance(now - last)
            last = now
        }
    }
    clock.current?.ad?.let { ad ->
        // Si comunica una volta sola, anche se il riquadro si sposta e torna intero.
        val told = remember(ad.ref) { booleanArrayOf(false) }
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = bottom)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1B1B1B))
                .clickable(role = Role.Button) { actions.open(ad) }
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).onFullyShown(ad, active = true) {
                if (!told[0]) telegram.adViewed(ad.ref)
                told[0] = true
            }) {
                AdLabel(ad, Color(0xFF9A9A9A))
                BasicText(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(ad.title) }
                        if (ad.title.isNotBlank() && ad.text.isNotBlank()) append(" · ")
                        append(ad.text)
                    },
                    Modifier.padding(top = 4.dp),
                    style = NtnTheme.type.bodySmall.copy(color = Color(0xFFF1F1F1)),
                )
            }
            AdMore(ad, actions, Color.White)
            // Lo spazio della X c'è da subito: quando compare il testo non si sposta. Prima di allora un tocco lì
            // non fa niente, così chi vuole chiudere non apre l'annuncio per sbaglio.
            val close = if (clock.canClose) Modifier.clickable(role = Role.Button) { clock.hide() } else Modifier.pointerInput(Unit) { detectTapGestures { } }
            Box(Modifier.size(48.dp).clip(CircleShape).then(close), contentAlignment = Alignment.Center) {
                if (clock.canClose) CloseIcon(Color.White)
            }
        }
    }
    AdDialogs(actions)
}

// Il video di un annuncio a tutto schermo: sotto resta il pulsante che porta al link.
@Composable
fun BoxScope.AdVideoButton(ad: Ad, actions: AdActions, bottom: Dp, onClose: () -> Unit) {
    Column(
        Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(start = 20.dp, end = 20.dp, bottom = bottom).widthIn(max = 520.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AdLabel(ad, Color.White, Modifier.background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
        Box(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(Color.White).clickable(role = Role.Button) {
                onClose()
                actions.open(ad, fullscreen = true)
            }.padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            NtnText(ad.button.ifBlank { tr(R.string.apri) }, NtnTheme.type.body.copy(fontWeight = FontWeight.Medium, textAlign = TextAlign.Center), color = Color.Black)
        }
    }
}
