package it.ntngram.app

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.LinkRow
import it.ntngram.app.designsystem.LinkRows
import it.ntngram.app.designsystem.ListIcon
import it.ntngram.app.designsystem.MicIcon
import it.ntngram.app.designsystem.NothingRed
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.PinIcon
import it.ntngram.app.designsystem.PlayPauseIcon
import it.ntngram.app.designsystem.PlusIcon
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.designsystem.SwitchRow
import it.ntngram.app.tdlib.LocalFileState
import it.ntngram.app.tdlib.Media

// La guida alle funzioni meno visibili. Dietro la scheda c'è la lista vera delle chat, con il pulsante di cui
// si parla in evidenza, oppure un disegno di esempio: la guida non apre chat e non cambia impostazioni.

// Cosa si mette in evidenza.
internal enum class GuideSpot { Unread, Account, Secret, Saved, Transcribe, Saver, Record, Format, Article, Pinned, Select, SaveFile, Gifs, Emoji, Managed, Updates, Feedback }

// I pulsanti in basso: la scheda della guida gli sta sopra.
private val LowSpots = setOf(GuideSpot.Account, GuideSpot.Saved, GuideSpot.Managed, GuideSpot.Record, GuideSpot.Format, GuideSpot.Select, GuideSpot.Gifs)

// Le righe larghe: l'evidenza ha gli angoli del riquadro invece di essere tonda.
private val WideSpots = setOf(GuideSpot.Saver, GuideSpot.Secret, GuideSpot.Pinned, GuideSpot.Updates, GuideSpot.Feedback, GuideSpot.Select, GuideSpot.SaveFile, GuideSpot.Gifs)

internal enum class GuideScene { Chats, Secret, Voice, Record, Format, Article, Pinned, Select, SaveFile, Gifs, Emoji, Settings, HomeScreen, Glyph, About }

internal enum class GuideStep(val scene: GuideScene, val spot: GuideSpot?, @StringRes val title: Int, @StringRes val text: Int) {
    Unread(GuideScene.Chats, GuideSpot.Unread, R.string.guida_leggere_titolo, R.string.guida_leggere_testo),
    Accounts(GuideScene.Chats, GuideSpot.Account, R.string.guida_account_titolo, R.string.guida_account_testo),
    Secret(GuideScene.Secret, GuideSpot.Secret, R.string.guida_segreta_titolo, R.string.guida_segreta_testo),
    Voice(GuideScene.Voice, GuideSpot.Transcribe, R.string.guida_vocali_titolo, R.string.guida_vocali_testo),
    Record(GuideScene.Record, GuideSpot.Record, R.string.guida_registra_titolo, R.string.guida_registra_testo),
    Format(GuideScene.Format, GuideSpot.Format, R.string.guida_formato_titolo, R.string.guida_formato_testo),
    Article(GuideScene.Article, GuideSpot.Article, R.string.guida_articoli_titolo, R.string.guida_articoli_testo),
    Pinned(GuideScene.Pinned, GuideSpot.Pinned, R.string.guida_fissati_titolo, R.string.guida_fissati_testo),
    Select(GuideScene.Select, GuideSpot.Select, R.string.guida_selezione_titolo, R.string.guida_selezione_testo),
    SaveFile(GuideScene.SaveFile, GuideSpot.SaveFile, R.string.guida_file_titolo, R.string.guida_file_testo),
    Gifs(GuideScene.Gifs, GuideSpot.Gifs, R.string.guida_gif_titolo, R.string.guida_gif_testo),
    Emoji(GuideScene.Emoji, GuideSpot.Emoji, R.string.guida_emoji_titolo, R.string.guida_emoji_testo),
    Saved(GuideScene.Chats, GuideSpot.Saved, R.string.guida_appunti_titolo, R.string.guida_appunti_testo),
    Managed(GuideScene.Chats, GuideSpot.Managed, R.string.guida_gestiti_titolo, R.string.guida_gestiti_testo),
    Saver(GuideScene.Settings, GuideSpot.Saver, R.string.risparmio_batteria, R.string.guida_batteria_testo),
    Outside(GuideScene.HomeScreen, null, R.string.guida_fuori_titolo, R.string.guida_fuori_testo),
    Glyph(GuideScene.Glyph, null, R.string.guida_glyph_titolo, R.string.guida_glyph_testo),
    Updates(GuideScene.About, GuideSpot.Updates, R.string.guida_aggiornamenti_titolo, R.string.guida_aggiornamenti_testo),
    Feedback(GuideScene.About, GuideSpot.Feedback, R.string.guida_feedback_titolo, R.string.guida_feedback_testo),
}

// Il passo della Glyph Matrix c'è solo sui telefoni con la matrice sul retro.
internal fun guideSteps(glyphMatrix: Boolean): List<GuideStep> =
    GuideStep.entries.filter { glyphMatrix || it != GuideStep.Glyph }

// Dove si trovano sullo schermo i pulsanti da mettere in evidenza; null quando la guida è chiusa.
internal val LocalGuideSpots = compositionLocalOf<SnapshotStateMap<GuideSpot, Rect>?> { null }

@Composable
internal fun Modifier.guideSpot(spot: GuideSpot): Modifier {
    val spots = LocalGuideSpots.current ?: return this
    return onGloballyPositioned {
        val bounds = it.boundsInRoot()
        if (spots[spot] != bounds) spots[spot] = bounds
    }
}

@Composable
internal fun Guide(
    step: Int,
    // La casella "Non chiedere più".
    dontAsk: Boolean,
    onDontAsk: (Boolean) -> Unit,
    onStep: (Int) -> Unit,
    onClose: () -> Unit,
    onFinish: () -> Unit,
) {
    val steps = remember { guideSteps(glyphMatrixSupported) }
    val index = step.coerceIn(steps.indices)
    val current = steps[index]
    // Indietro torna al passo prima; dal primo chiude la guida.
    BackHandler { if (index > 0) onStep(index - 1) else onClose() }

    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            // Quello che c'è sotto non si tocca finché la guida è aperta.
            .pointerInput(Unit) { detectTapGestures {} },
    ) {
        Crossfade(current.scene, Modifier.clearAndSetSemantics {}, tween(200), label = "guida") { scene ->
            when (scene) {
                GuideScene.Chats -> Unit
                GuideScene.Secret -> SecretScene()
                GuideScene.Voice -> VoiceScene()
                GuideScene.Record -> RecordScene()
                GuideScene.Format -> FormatScene()
                GuideScene.Article -> ArticleScene()
                GuideScene.Pinned -> PinnedScene()
                GuideScene.Select -> SelectScene()
                GuideScene.SaveFile -> SaveFileScene()
                GuideScene.Gifs -> GifsScene()
                GuideScene.Emoji -> EmojiScene()
                GuideScene.Settings -> SettingsScene()
                GuideScene.HomeScreen -> HomeScreenScene()
                GuideScene.Glyph -> GlyphScene()
                GuideScene.About -> AboutScene()
            }
        }
        val spots = LocalGuideSpots.current
        val bounds = current.spot?.let { spots?.get(it) }?.takeIf { it.width > 0f && it.height > 0f }?.translate(-origin)
        if (current.spot != null) {
            Box(Modifier.fillMaxSize().drawBehind { spotlight(bounds, if (current.spot in WideSpots) 16.dp.toPx() else null) })
        }

        val insets = WindowInsets.safeDrawing.asPaddingValues()
        // Se il pulsante in evidenza è in basso, la scheda gli sta sopra.
        val bottom = if (current.spot in LowSpots && bounds != null) {
            maxHeight - with(density) { bounds.top.toDp() } + 16.dp
        } else {
            insets.calculateBottomPadding() + 10.dp
        }
        GuidePanel(
            steps,
            index,
            dontAsk,
            onDontAsk,
            onStep,
            onClose,
            onFinish,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 10.dp, end = 10.dp, bottom = bottom)
                .widthIn(max = 560.dp)
                .heightIn(max = maxHeight * 0.7f),
        )
    }
}

// Scurisce tutto tranne il pulsante, con un anello rosso attorno.
private fun DrawScope.spotlight(bounds: Rect?, corner: Float?) {
    val dim = Color.Black.copy(alpha = 0.6f)
    if (bounds == null) {
        drawRect(dim)
        return
    }
    val hole = RoundRect(bounds, CornerRadius(corner ?: (bounds.height / 2)))
    drawPath(
        Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addRoundRect(hole)
        },
        dim,
    )
    drawPath(Path().apply { addRoundRect(hole) }, NothingRed, style = Stroke(3.dp.toPx()))
}

@Composable
private fun GuidePanel(
    steps: List<GuideStep>,
    index: Int,
    dontAsk: Boolean,
    onDontAsk: (Boolean) -> Unit,
    onStep: (Int) -> Unit,
    onClose: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier,
) {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    val step = steps[index]
    val last = index == steps.lastIndex
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(32.dp))
            .background(colors.menu)
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            steps.indices.forEach {
                Box(Modifier.size(8.dp).background(if (it <= index) colors.text else colors.raised, CircleShape))
            }
            Spacer(Modifier.weight(1f))
            NtnText(tr(R.string.n_di_m, index + 1, steps.size), type.bodySmall, color = colors.textSecondary)
        }
        // Con i caratteri molto grandi scorre il testo, e i pulsanti restano visibili.
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        ) {
            Spacer(Modifier.height(14.dp))
            NtnText(tr(step.title), type.title.copy(fontSize = 26.sp, lineHeight = 30.sp), Modifier.semantics { heading() })
            Spacer(Modifier.height(8.dp))
            // Altezza minima: passando da un passo all'altro la scheda non salta.
            NtnText(
                tr(if (step == GuideStep.Saver && !glyphMatrixSupported) R.string.guida_batteria_testo_senza_glyph else step.text),
                type.body,
                Modifier.heightIn(min = 88.dp),
            )
        }
        Row(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .toggleable(value = dontAsk, role = Role.Checkbox, onValueChange = onDontAsk)
                .heightIn(min = 48.dp)
                .padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CheckBox(dontAsk)
            Spacer(Modifier.width(10.dp))
            NtnText(tr(R.string.guida_non_chiedere), type.body)
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GuideButton(tr(R.string.chiudi), Color.Transparent, colors.text, onClick = onClose)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (index > 0) GuideButton(tr(R.string.indietro), colors.dialogButton, colors.text) { onStep(index - 1) }
                GuideButton(tr(if (last) R.string.fine else R.string.avanti), colors.inverse, colors.onInverse) {
                    if (last) onFinish() else onStep(index + 1)
                }
            }
        }
    }
}

@Composable
internal fun CheckBox(checked: Boolean) {
    val colors = NtnTheme.colors
    val shape = RoundedCornerShape(6.dp)
    val mark = colors.onInverse
    Box(
        Modifier
            .size(22.dp)
            .then(if (checked) Modifier.background(colors.inverse, shape) else Modifier.border(2.dp, colors.textSecondary, shape))
            .drawBehind {
                if (!checked) return@drawBehind
                val path = Path().apply {
                    moveTo(size.width * 0.26f, size.height * 0.52f)
                    lineTo(size.width * 0.44f, size.height * 0.69f)
                    lineTo(size.width * 0.75f, size.height * 0.33f)
                }
                drawPath(path, mark, style = Stroke(2.dp.toPx()))
            },
    )
}

@Composable
private fun GuideButton(label: String, background: Color, color: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(background)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 17.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        NtnText(label, NtnTheme.type.body.copy(fontWeight = FontWeight.Medium), color = color)
    }
}

// --- I disegni di esempio ---

// Nomi inventati, uguali in tutte le lingue.
private const val FRIEND = "Giulia"
private const val OTHER_FRIEND = "Marco"

@Composable
private fun ChatHeader() {
    val type = NtnTheme.type
    Row(verticalAlignment = Alignment.CenterVertically) {
        BackIcon()
        Spacer(Modifier.width(14.dp))
        Column {
            NtnText(FRIEND, type.title.copy(fontSize = 18.sp, lineHeight = 24.sp))
            NtnText(tr(R.string.online), type.bodySmall, color = NtnTheme.colors.textSecondary)
        }
    }
}

// La scheda di una persona, con la riga "Chat segreta".
@Composable
private fun SecretScene() {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().padding(16.dp)) {
        Spacer(Modifier.height(16.dp))
        NtnText(FRIEND, type.title, Modifier.padding(start = 16.dp))
        NtnText(tr(R.string.online), type.bodySmall, Modifier.padding(start = 16.dp), color = colors.textSecondary)
        SectionLabel(tr(R.string.impostazioni))
        LinkRows(listOf(R.string.notifiche, R.string.messaggi_a_tempo).map { LinkRow(tr(it)) {} }, after = 1)
        Spacer(Modifier.height(2.dp))
        Row(
            Modifier
                .guideSpot(GuideSpot.Secret)
                .fillMaxWidth()
                .background(colors.surface, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                NtnText(tr(R.string.chat_segreta), type.body)
                NtnText(tr(R.string.segreta_solo_voi), type.bodySmall, color = colors.textSecondary)
            }
        }
    }
}

// La barra di una chat, con il microfono in evidenza.
@Composable
private fun RecordScene() {
    val colors = NtnTheme.colors
    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().padding(16.dp)) {
        ChatHeader()
        Spacer(Modifier.height(24.dp))
        TextBubble(tr(R.string.guida_vocale_esempio))
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.weight(1f).height(56.dp).background(colors.raised, CircleShape).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlusIcon()
                Spacer(Modifier.width(16.dp))
                NtnText(tr(R.string.messaggio), NtnTheme.type.body, color = colors.textSecondary, maxLines = 1)
            }
            Box(
                Modifier.guideSpot(GuideSpot.Record).size(56.dp).background(colors.inverse, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                MicIcon(colors.onInverse)
            }
        }
    }
}

// La barra di una chat con una frase selezionata e la voce "Formato" sopra.
@Composable
private fun FormatScene() {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().padding(16.dp)) {
        ChatHeader()
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.background(colors.menu, CircleShape).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NtnText(tr(R.string.copia), type.body, Modifier.padding(horizontal = 16.dp), maxLines = 1)
            Box(Modifier.guideSpot(GuideSpot.Format).heightIn(min = 48.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                NtnText(tr(R.string.formato), type.body, maxLines = 1)
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.fillMaxWidth().height(56.dp).background(colors.raised, CircleShape).padding(horizontal = 18.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            NtnText(
                tr(R.string.guida_vocale_esempio),
                type.body.copy(fontWeight = FontWeight.Bold),
                Modifier.background(Color(0x664285F4)),
                maxLines = 1,
            )
        }
    }
}

// Una chat con la scheda di un articolo.
@Composable
private fun ArticleScene() {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().padding(16.dp)) {
        ChatHeader()
        Spacer(Modifier.height(24.dp))
        Column(
            Modifier.widthIn(max = 320.dp).fillMaxWidth().background(colors.surface, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            NtnText(tr(R.string.guida_articolo_esempio), type.title.copy(fontSize = 22.sp, lineHeight = 27.sp), maxLines = 2)
            Spacer(Modifier.height(4.dp))
            NtnText(tr(R.string.guida_articolo_esempio_testo), type.body, color = colors.textSecondary, maxLines = 3)
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.guideSpot(GuideSpot.Article).fillMaxWidth().heightIn(min = 48.dp).background(colors.raised, CircleShape),
                contentAlignment = Alignment.Center,
            ) { NtnText(tr(R.string.leggi_articolo), type.body, maxLines = 1) }
        }
    }
}

// Una chat con la fascia del messaggio fissato.
@Composable
private fun PinnedScene() {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    val example = tr(R.string.guida_fissato_esempio)
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().padding(16.dp)) {
        ChatHeader()
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier
                .guideSpot(GuideSpot.Pinned)
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .background(colors.surface, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PinIcon(size = 20.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                NtnText(tr(R.string.messaggio_fissato), type.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp), color = colors.textSecondary, maxLines = 1)
                NtnText(example, type.body.copy(fontSize = 15.sp, lineHeight = 21.sp), maxLines = 1)
            }
            ListIcon()
        }
        Spacer(Modifier.height(24.dp))
        TextBubble(example)
        Spacer(Modifier.height(8.dp))
        TextBubble(tr(R.string.guida_vocale_esempio))
    }
}

// Due messaggi scelti, con il conto in alto e le azioni in basso.
@Composable
private fun SelectScene() {
    val colors = NtnTheme.colors
    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().padding(16.dp)) {
        MessageSelectionHeader(2, onClose = {})
        Spacer(Modifier.height(16.dp))
        listOf(tr(R.string.guida_fissato_esempio), tr(R.string.guida_vocale_esempio)).forEach {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CheckBox(true)
                Spacer(Modifier.width(12.dp))
                TextBubble(it)
            }
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.align(Alignment.CenterHorizontally).guideSpot(GuideSpot.Select)) {
            Row(Modifier.background(colors.surface, RoundedCornerShape(28.dp)).padding(horizontal = 8.dp, vertical = 16.dp)) {
                listOf(R.string.inoltra to colors.text, R.string.copia to colors.text, R.string.elimina to colors.danger).forEach { (label, color) ->
                    NtnText(tr(label), NtnTheme.type.body, Modifier.padding(horizontal = 14.dp), color = color)
                }
            }
        }
    }
}

// Un file ricevuto e il suo menù, con la voce "Salva".
@Composable
private fun SaveFileScene() {
    val colors = NtnTheme.colors
    val example = Media(null, 0, null, 0, 0, 0, tr(R.string.guida_file_esempio), "application/pdf", 248_000)
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().padding(16.dp)) {
        ChatHeader()
        Spacer(Modifier.height(24.dp))
        Box(Modifier.background(colors.surface, RoundedCornerShape(20.dp)).padding(12.dp)) {
            FileRow(example, mapOf(0 to LocalFileState("", false, 0, 0)), mine = false, onDownload = { _, _ -> }, onClick = {})
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.width(200.dp).background(colors.menu, RoundedCornerShape(24.dp)).padding(vertical = 8.dp)) {
            listOf(R.string.rispondi, R.string.salva, R.string.inoltra).forEach {
                Box(
                    Modifier.fillMaxWidth().then(if (it == R.string.salva) Modifier.guideSpot(GuideSpot.SaveFile) else Modifier).heightIn(min = 48.dp).padding(horizontal = 20.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    NtnText(tr(it), NtnTheme.type.body, maxLines = 1)
                }
            }
        }
    }
}

// Le proprie GIF, con due scelte da togliere.
@Composable
private fun GifsScene() {
    val colors = NtnTheme.colors
    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().padding(16.dp)) {
        SelectionHeader(tr(R.string.gif_n, 2), onClose = {})
        Spacer(Modifier.height(16.dp))
        listOf("\uD83C\uDF89", "\uD83D\uDE02", "\uD83D\uDC4B", "\uD83D\uDC31", "\uD83D\uDC4F", "\uD83D\uDE0D").chunked(3).forEachIndexed { row, emojis ->
            Row(Modifier.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                emojis.forEachIndexed { column, emoji ->
                    Box(Modifier.weight(1f).aspectRatio(1f).background(colors.raised, RoundedCornerShape(12.dp))) {
                        NtnText(emoji, NtnTheme.type.title.copy(fontSize = 40.sp, lineHeight = 48.sp), Modifier.align(Alignment.Center))
                        GifCheck(row * 3 + column in setOf(1, 3), Modifier.align(Alignment.TopEnd))
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        GifRemoveBar(onRemove = {}, Modifier.guideSpot(GuideSpot.Gifs))
    }
}

// Un messaggio con le sue reazioni.
@Composable
private fun EmojiScene() {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().padding(16.dp)) {
        ChatHeader()
        Spacer(Modifier.height(24.dp))
        Column(Modifier.widthIn(max = 300.dp).background(colors.surface, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 11.dp)) {
            NtnText(tr(R.string.guida_vocale_esempio) + " \uD83C\uDF70", type.body)
            Row(Modifier.padding(top = 10.dp).guideSpot(GuideSpot.Emoji), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("\uD83D\uDE0D" to "3", "\uD83D\uDD25" to "2", "\uD83C\uDF89" to "1").forEach { (emoji, count) ->
                    Row(
                        Modifier.background(colors.quote, RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        NtnText(emoji, type.bodySmall.copy(fontSize = 14.sp))
                        NtnText(count, type.bodySmall.copy(fontSize = 12.sp))
                    }
                }
            }
        }
    }
}

@Composable
private fun TextBubble(text: String) {
    NtnText(
        text,
        NtnTheme.type.body,
        Modifier
            .widthIn(max = 300.dp)
            .background(NtnTheme.colors.surface, RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
    )
}

// Come la scheda Informazioni.
@Composable
private fun AboutScene() {
    Column(Modifier.fillMaxSize().background(NtnTheme.colors.background).statusBarsPadding().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(32.dp))
        NtnText(tr(R.string.informazioni), NtnTheme.type.title, Modifier.padding(start = 16.dp))
        SectionLabel(tr(R.string.scheda))
        LinkRows(listOf(R.string.l_app, R.string.privacy, R.string.licenze).map { LinkRow(tr(it)) {} }, after = 1)
        Spacer(Modifier.height(2.dp))
        LinkRows(listOf(LinkRow(tr(R.string.feedback)) {}), Modifier.guideSpot(GuideSpot.Feedback), before = 3)
        Spacer(Modifier.height(16.dp))
        LinkRows(listOf(LinkRow(tr(R.string.cerca_aggiornamenti)) {}), Modifier.guideSpot(GuideSpot.Updates))
    }
}

@Composable
private fun VoiceScene() {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().padding(16.dp)) {
        ChatHeader()
        Spacer(Modifier.height(24.dp))
        VoiceBubble {
            NtnText(tr(R.string.guida_vocale_esempio), type.body, Modifier.padding(top = 8.dp))
            NtnText(tr(R.string.trascrizione_automatica), type.bodySmall, Modifier.padding(top = 4.dp), color = colors.textSecondary)
        }
        Spacer(Modifier.height(8.dp))
        VoiceBubble {
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .guideSpot(GuideSpot.Transcribe)
                    .background(colors.raised, RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                NtnText(tr(R.string.trascrivi), type.bodySmall)
            }
        }
    }
}

private val Waveform = listOf(30, 55, 80, 45, 95, 60, 35, 70, 100, 50, 75, 40, 60, 85, 30, 50, 25)

@Composable
private fun VoiceBubble(content: @Composable () -> Unit) {
    val colors = NtnTheme.colors
    Column(
        Modifier
            .widthIn(max = 320.dp)
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.size(36.dp).background(colors.inverse, CircleShape), contentAlignment = Alignment.Center) {
                PlayPauseIcon(false, colors.onInverse)
            }
            Spacer(Modifier.width(4.dp))
            Waveform.forEach {
                Box(Modifier.weight(1f).height((36 * it / 100).dp).background(colors.text, CircleShape))
            }
        }
        content()
    }
}

// Come il gruppo Telefono delle Impostazioni.
@Composable
private fun SettingsScene() {
    val saver by (LocalContext.current.applicationContext as NtnGramApp).saver.on.collectAsState()
    Column(Modifier.fillMaxSize().background(NtnTheme.colors.background).statusBarsPadding().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(32.dp))
        NtnText(tr(R.string.impostazioni), NtnTheme.type.title, Modifier.padding(start = 16.dp))
        SectionLabel(tr(R.string.telefono))
        SwitchRow(
            tr(R.string.risparmio_batteria),
            saver,
            onCheckedChange = {},
            Modifier.guideSpot(GuideSpot.Saver),
            subtitle = tr(if (saver) R.string.acceso else R.string.spento),
        )
        Spacer(Modifier.height(16.dp))
        LinkRows(listOf(R.string.dati_e_memoria, R.string.scorciatoie, R.string.link_di_telegram).map { LinkRow(tr(it)) {} })
    }
}

// La schermata Home del telefono: due widget e il menu dell'icona. Non segue il tema dell'app.
@Composable
private fun HomeScreenScene() {
    val type = NtnTheme.type
    val ink = Color(0xFF1B1B1B)
    Column(Modifier.fillMaxSize().background(Color(0xFF8D8B88)).statusBarsPadding().padding(horizontal = 22.dp, vertical = 24.dp)) {
        Row(Modifier.widthIn(max = 340.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier.weight(1f).aspectRatio(1f).background(Color.White, RoundedCornerShape(24.dp)).padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                NtnText(tr(R.string.w_unread), type.label, color = ink, maxLines = 1)
                NtnText("3", type.number.copy(fontSize = 70.sp, lineHeight = 64.sp), color = ink)
            }
            Box(Modifier.weight(1f).aspectRatio(1f).background(ink, CircleShape).padding(20.dp), contentAlignment = Alignment.Center) {
                NtnText(tr(R.string.scrivi_veloce), type.body.copy(textAlign = TextAlign.Center), color = Color.White)
            }
        }
        Spacer(Modifier.height(24.dp))
        Column(Modifier.widthIn(max = 260.dp).background(Color.White, RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 8.dp)) {
            listOf(tr(R.string.chat_da_leggere_2, 3), FRIEND, OTHER_FRIEND).forEach {
                NtnText(it, type.body, Modifier.padding(vertical = 10.dp), color = ink)
            }
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.size(60.dp).clip(CircleShape).background(Color.Black), contentAlignment = Alignment.Center) {
            // Dell'icona si vedono i 72 punti centrali su 108: il resto lo taglia il cerchio.
            Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.requiredSize(90.dp))
        }
    }
}

// Il retro stilizzato del Phone (3), come nelle immagini di presentazione (promo/phone3.js): solo la disposizione
// di fotocamere, flash, led rosso e Glyph Matrix. Bianco con il tema chiaro, nero con quello scuro.
@Composable
private fun GlyphScene() {
    val light = NtnTheme.colors.background.luminance() > 0.5f
    val leds = remember { initialFrame(FRIEND, GLYPH_SIDE) }
    Box(
        Modifier.fillMaxSize().background(if (light) Color(0xFFD9D9D9) else Color(0xFF2C2C2C)).statusBarsPadding().padding(16.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Canvas(Modifier.widthIn(max = 480.dp).fillMaxSize()) {
            scale(size.width / 870f, pivot = Offset.Zero) { phoneBack(light, leds) }
        }
    }
}

private const val GLYPH_SIDE = 25

private fun DrawScope.phoneBack(light: Boolean, leds: IntArray) {
    val top = if (light) Color(0xFFFFFFFF) else Color(0xFF1E1E1E)
    val low = if (light) Color(0xFFE9E9E9) else Color(0xFF121212)
    val edge = if (light) Color(0xFFD6D6D6) else Color(0xFF2C2C2C)
    val ring = if (light) Color(0xFFC9C9C9) else Color(0xFF3A3A3A)
    val body = Size(867f, 1845f)
    drawRoundRect(
        Brush.linearGradient(0f to top, 0.7f to low, start = Offset.Zero, end = Offset(435f, 1848f)),
        Offset(1.5f, 1.5f),
        body,
        CornerRadius(110f),
    )
    drawRoundRect(edge, Offset(1.5f, 1.5f), body, CornerRadius(110f), Stroke(3f))
    fun lens(x: Float, y: Float, r: Float) {
        val glass = Brush.radialGradient(
            0.1f to Color(0xFF3A3A3A),
            0.32f to Color(0xFF0D0D0D),
            center = Offset(x - 0.2f * r, y - 0.24f * r),
            radius = 1.4f * r,
        )
        drawCircle(glass, r, Offset(x, y))
        drawCircle(ring, r, Offset(x, y), style = Stroke(7f))
    }
    lens(130f, 196f, 73f)
    lens(172f, 442f, 86f)
    lens(436f, 442f, 86f)
    // Flash e led rosso.
    drawCircle(Color(0xFFF3E6CF), 25f, Offset(435f, 174f))
    drawCircle(ring, 25f, Offset(435f, 174f), style = Stroke(7f))
    drawRoundRect(NothingRed, Offset(306f, 531f), Size(40f, 40f), CornerRadius(5f))
    // La Glyph Matrix, con l'iniziale come la disegna Glyph.kt.
    drawCircle(Color(0xFF0B0B0B), 128f, Offset(697f, 174f))
    drawCircle(ring, 128f, Offset(697f, 174f), style = Stroke(6f))
    val half = GLYPH_SIDE / 2
    for (y in 0 until GLYPH_SIDE) for (x in 0 until GLYPH_SIDE) {
        val dx = x - half
        val dy = y - half
        if (dx * dx + dy * dy > 158) continue
        drawRoundRect(
            if (leds[y * GLYPH_SIDE + x] > 0) Color.White else Color(0xFF222222),
            Offset(697f + dx * 9.2f - 3.8f, 174f + dy * 9.2f - 3.8f),
            Size(7.6f, 7.6f),
            CornerRadius(1.6f),
        )
    }
}
