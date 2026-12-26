package it.ntngram.app

import android.content.Context
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.CopyIcon
import it.ntngram.app.designsystem.NtnPanel
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.OutsideIcon
import it.ntngram.app.designsystem.PanelButton
import it.ntngram.app.tdlib.BotButton
import it.ntngram.app.tdlib.BotButtonKind
import it.ntngram.app.tdlib.BotCommand
import it.ntngram.app.tdlib.BotKeyboard
import it.ntngram.app.tdlib.Conversation
import it.ntngram.app.tdlib.LinkKind
import it.ntngram.app.tdlib.TelegramException
import it.ntngram.app.tdlib.TextLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Cosa succede toccando i pulsanti dei bot.
class BotActions internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val conversation: Conversation,
    private val onLink: () -> (TextLink) -> Unit,
) {
    // Una riga breve che compare in basso e sparisce da sola. È un oggetto nuovo ogni volta, anche con lo stesso testo.
    internal class Notice(val text: String)

    internal var notice by mutableStateOf<Notice?>(null)
    // Chi parla e cosa dice, nella finestra con "Chiudi".
    internal var alert by mutableStateOf<Pair<String, String>?>(null)
    internal var site by mutableStateOf<String?>(null)
    // I pulsanti toccati a cui il bot non ha ancora risposto.
    private val waiting = mutableStateListOf<Pair<Long, BotButton>>()

    val busy: Boolean get() = alert != null || site != null

    fun waits(messageId: Long, button: BotButton): Boolean = (messageId to button) in waiting

    // who: il nome del bot, per il titolo dei suoi avvisi.
    fun press(messageId: Long, button: BotButton, who: String) {
        when (button.kind) {
            BotButtonKind.Answer -> ask(messageId, button, who)
            BotButtonKind.Link -> open(button.value)
            BotButtonKind.Copy -> copyToClipboard(context, button.value)
            BotButtonKind.Person -> onLink()(TextLink(0, 0, LinkKind.Mention, "", button.userId))
            BotButtonKind.Reply, BotButtonKind.Disabled -> Unit
            BotButtonKind.Unsupported -> unsupported()
        }
    }

    fun unsupported() = say(tr(R.string.bot_non_supportato))

    private fun ask(messageId: Long, button: BotButton, who: String) {
        val key = messageId to button
        if (key in waiting) return
        waiting.add(key)
        scope.launch {
            try {
                val answer = conversation.press(messageId, button)
                if (answer.text.isNotBlank()) {
                    if (answer.alert) alert = who to answer.text else say(answer.text)
                }
                if (answer.url.isNotBlank()) open(answer.url)
            } catch (e: TelegramException) {
                say(tr(R.string.bot_non_risponde))
            } finally {
                waiting.remove(key)
            }
        }
    }

    // I link di Telegram si aprono nell'app, gli altri nel browser dopo conferma, come per gli annunci.
    private fun open(url: String) {
        if (opensInApp(url)) {
            onLink()(TextLink(0, 0, LinkKind.Url, url))
        } else {
            val address = siteAddress(url)
            if (address != null) site = address else say(tr(R.string.bot_link_non_valido))
        }
    }

    private fun say(text: String) {
        notice = Notice(text)
    }
}

@Composable
fun rememberBotActions(conversation: Conversation, onLink: (TextLink) -> Unit): BotActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val link by rememberUpdatedState(onLink)
    return remember(conversation) { BotActions(context, scope, conversation) { link } }
}

@Composable
fun BotDialogs(actions: BotActions) {
    actions.site?.let { address -> SitePanel(address, tr(R.string.bot_sito_testo)) { actions.site = null } }
    actions.alert?.let { (who, text) ->
        NtnPanel(title = who, text = text, buttons = listOf(PanelButton(tr(R.string.chiudi)) {}), onDismiss = { actions.alert = null })
    }
}

// La domanda prima di uscire da Telegram, con l'indirizzo completo. Serve agli annunci e ai bot.
@Composable
internal fun SitePanel(address: String, text: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    NtnPanel(
        title = tr(R.string.annuncio_aprire_sito),
        text = text,
        buttons = listOf(PanelButton(tr(R.string.annulla)) {}, PanelButton(tr(R.string.apri), primary = true) { openExternal(context, address) }),
        onDismiss = onDismiss,
    ) {
        NtnText(
            address,
            NtnTheme.type.body.copy(fontSize = 15.sp),
            Modifier.fillMaxWidth().background(NtnTheme.colors.dialogButton, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}

// La risposta breve di un bot, in basso sopra i messaggi. Resta più a lungo se il testo è lungo.
@Composable
fun BotNotice(actions: BotActions, modifier: Modifier = Modifier) {
    val notice = actions.notice ?: return
    LaunchedEffect(notice) {
        delay(2500L + notice.text.length * 50L)
        if (actions.notice === notice) actions.notice = null
    }
    NtnText(
        notice.text,
        NtnTheme.type.bodySmall.copy(textAlign = TextAlign.Center),
        modifier
            .padding(12.dp)
            .widthIn(max = 320.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(NtnTheme.colors.inverse)
            .clickable { actions.notice = null }
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = NtnTheme.colors.onInverse,
    )
}

// I pulsanti dentro il fumetto: pillole grigie staccate, sulle righe decise dal bot.
@Composable
fun BotButtons(rows: List<List<BotButton>>, dark: Boolean, waits: (BotButton) -> Boolean, onPress: (BotButton) -> Unit) {
    val colors = NtnTheme.colors
    val fill = if (dark) colors.onInverseSecondary.copy(alpha = 0.25f) else colors.raised
    val ink = if (dark) colors.onInverse else colors.text
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row -> ButtonRow(row, 8.dp) { button -> InlineButton(button, fill, ink, waits(button)) { onPress(button) } } }
    }
}

// Una riga di pulsanti larghi uguali e alti quanto il più alto, anche quando un nome va a capo.
@Composable
private fun ButtonRow(row: List<BotButton>, gap: Dp, button: @Composable (BotButton) -> Unit) {
    Layout({ row.forEach { button(it) } }, Modifier.fillMaxWidth()) { cells, constraints ->
        val space = gap.roundToPx()
        val width = ((constraints.maxWidth - space * (cells.size - 1)) / cells.size).coerceAtLeast(0)
        val height = cells.maxOf { it.minIntrinsicHeight(width) }
        val placed = cells.map { it.measure(Constraints.fixed(width, height)) }
        layout(constraints.maxWidth, height) {
            // L'ultimo arriva fino al bordo anche se la larghezza non si divide in parti uguali.
            placed.forEachIndexed { i, cell -> cell.placeRelative(i * (constraints.maxWidth + space) / placed.size, 0) }
        }
    }
}

@Composable
private fun InlineButton(button: BotButton, fill: Color, ink: Color, waiting: Boolean, onPress: () -> Unit) {
    val enabled = button.kind != BotButtonKind.Disabled
    val action = when (button.kind) {
        BotButtonKind.Link -> tr(R.string.apri)
        BotButtonKind.Copy -> tr(R.string.copia)
        else -> null
    }
    val waitingLabel = tr(R.string.bot_in_attesa)
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(fill)
            .clickable(enabled = enabled, onClickLabel = action, role = Role.Button, onClick = onPress)
            .then(if (waiting) Modifier.semantics { stateDescription = waitingLabel } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val padding = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        val label: @Composable (Modifier) -> Unit = { modifier ->
            NtnText(
                button.text,
                NtnTheme.type.body.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
                modifier,
                color = if (waiting || !enabled) ink.copy(alpha = 0.6f) else ink,
                maxLines = 3,
            )
        }
        if (waiting) {
            Row(padding, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                label(Modifier.weight(1f, fill = false))
                WaitingDots(ink)
            }
        } else {
            label(padding)
        }
        val corner = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 12.dp)
        when (button.kind) {
            BotButtonKind.Link -> OutsideIcon(ink.copy(alpha = 0.6f), corner)
            BotButtonKind.Copy -> CopyIcon(ink.copy(alpha = 0.6f), corner)
            else -> Unit
        }
    }
}

// Tre puntini che si accendono a turno finché il bot risponde.
@Composable
private fun WaitingDots(color: Color) {
    val step = rememberInfiniteTransition(label = "attesa").animateFloat(0f, 3f, infiniteRepeatable(tween(900), RepeatMode.Restart), label = "puntini")
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { i ->
            Box(
                Modifier
                    .size(5.dp)
                    .graphicsLayer { alpha = if (step.value.toInt() == i) 1f else 0.3f }
                    .background(color, CircleShape),
            )
        }
    }
}

// Le tastiere nascoste (chat e messaggio): lo restano anche uscendo e rientrando nella chat.
object HiddenKeyboards {
    private val hidden = mutableStateListOf<Pair<Long, Long>>()

    fun has(chatId: Long, keyboard: BotKeyboard): Boolean = (chatId to keyboard.messageId) in hidden

    fun set(chatId: Long, keyboard: BotKeyboard, hide: Boolean) {
        hidden.remove(chatId to keyboard.messageId)
        if (hide) hidden.add(chatId to keyboard.messageId)
    }
}

// Le risposte pronte, sotto il campo di testo al posto della tastiera. Se sono tante si scorrono.
@Composable
fun BotKeyboardPanel(keyboard: BotKeyboard, onPress: (BotButton) -> Unit) {
    val colors = NtnTheme.colors
    // Con il telefono in orizzontale resta spazio anche per i messaggi.
    val screen = LocalConfiguration.current.screenHeightDp
    val limit = (screen * if (screen < 480) 0.3f else 0.4f).dp
    Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = limit)
                .clip(RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            keyboard.rows.forEach { row ->
                ButtonRow(row, 2.dp) { button ->
                    Box(
                        Modifier
                            .heightIn(min = 54.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.surface)
                            .clickable(role = Role.Button) { onPress(button) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        NtnText(button.text, NtnTheme.type.body.copy(textAlign = TextAlign.Center), maxLines = 3)
                    }
                }
            }
        }
    }
}

// Il comando che si sta scrivendo (senza la /), o null se non è un comando.
internal fun commandQueryOf(text: String): String? =
    if (text.startsWith("/") && text.none { it.isWhitespace() }) text.drop(1) else null

internal fun matchingCommands(commands: List<BotCommand>, query: String?): List<BotCommand> =
    if (query == null) emptyList() else commands.filter { it.command.startsWith(query, ignoreCase = true) }

// I comandi del bot mentre si scrive /, sopra la barra di scrittura.
@Composable
fun BotCommandList(commands: List<BotCommand>, onPick: (BotCommand) -> Unit) {
    val colors = NtnTheme.colors
    LazyColumn(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.35f).dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.raised),
    ) {
        items(commands) { command ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { onPick(command) }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                NtnText("/${command.command}", NtnTheme.type.body.copy(fontWeight = FontWeight.Medium))
                if (command.description.isNotBlank()) {
                    NtnText(command.description, NtnTheme.type.bodySmall, color = colors.textSecondary, maxLines = 2)
                }
            }
        }
    }
}

// La presentazione del bot in una chat ancora vuota.
@Composable
fun BotDescription(text: String, modifier: Modifier = Modifier) {
    val colors = NtnTheme.colors
    Box(modifier.padding(16.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NtnText(tr(R.string.bot_cosa_fa), NtnTheme.type.title.copy(fontSize = 26.sp, lineHeight = 32.sp))
            NtnText(text, NtnTheme.type.body.copy(lineHeight = 21.sp))
        }
    }
}

// "Avvia", al posto della barra di scrittura.
@Composable
fun BotStartButton(onStart: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(NtnTheme.colors.inverse)
            .clickable(role = Role.Button, onClick = onStart)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        NtnText(tr(R.string.bot_avvia), NtnTheme.type.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium), color = NtnTheme.colors.onInverse)
    }
}
