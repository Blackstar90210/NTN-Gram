package it.ntngram.app

import it.ntngram.app.tdlib.SecretState
import it.ntngram.app.designsystem.NothingRed
import it.ntngram.app.designsystem.LockIcon
import androidx.compose.runtime.key
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.offset
import it.ntngram.app.designsystem.bounce
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import it.ntngram.app.designsystem.named
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.Badge
import it.ntngram.app.designsystem.Chip
import it.ntngram.app.designsystem.ChatIcon
import it.ntngram.app.designsystem.ContactsIcon
import it.ntngram.app.designsystem.PencilIcon
import it.ntngram.app.designsystem.SavedIcon
import it.ntngram.app.designsystem.MentionBadge
import it.ntngram.app.designsystem.NavCircle
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SearchIcon
import it.ntngram.app.designsystem.SlidersIcon
import it.ntngram.app.tdlib.ChatKind
import it.ntngram.app.tdlib.ChatSummary
import it.ntngram.app.tdlib.LastMessage
import it.ntngram.app.tdlib.Managed
import it.ntngram.app.tdlib.ManagedKind
import it.ntngram.app.tdlib.TelegramEngine
import it.ntngram.app.tdlib.TextLink

// Le sezioni della pillola in basso.
enum class HomeSection(val label: String) { Chats("Chat"), Contacts(tr(R.string.contatti_sezione)), Saved(tr(R.string.salvati_2)), Managed(tr(R.string.gestiti)) }

@Composable
private fun SectionIcon(section: HomeSection, color: Color) = when (section) {
    HomeSection.Chats -> ChatIcon(color)
    HomeSection.Contacts -> ContactsIcon(color)
    HomeSection.Saved -> SavedIcon(color)
    HomeSection.Managed -> SlidersIcon(color)
}

// Da leggere: con messaggi nuovi o segnata a mano, e non silenziata.
internal fun ChatSummary.isToRead() = (unreadCount > 0 || markedUnread) && !muted

private enum class Filter(val label: String) {
    All(tr(R.string.tutte)),
    Private(tr(R.string.personali)),
    Groups(tr(R.string.gruppi_2)),
    Channels(tr(R.string.canali));

    fun matches(chat: ChatSummary) = when (this) {
        All -> true
        Private -> chat.kind == ChatKind.Private || chat.kind == ChatKind.Saved
        Groups -> chat.kind == ChatKind.Group
        Channels -> chat.kind == ChatKind.Channel
    }
}

@Composable
fun ChatListScreen(
    telegram: TelegramEngine,
    section: HomeSection,
    onSectionChange: (HomeSection) -> Unit,
    chats: List<ChatSummary>,
    archived: List<ChatSummary>,
    myInitial: String,
    actions: ChatListActions,
    onOpenChat: (Long) -> Unit,
    // Per i Messaggi salvati: la chat classica, l'inoltro di un box e i link nel testo.
    onOpenAsChat: (Long) -> Unit,
    onForward: (fromChatId: Long, messageIds: List<Long>, toChatId: Long) -> Unit,
    onLink: (TextLink) -> Unit,
    onOpenArchive: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenSearch: () -> Unit,
    // Per "Gestiti": aprire una voce, crearne una nuova o andare da BotFather.
    onOpenManaged: (Managed) -> Unit,
    onNewChat: (ManagedKind) -> Unit,
    onOpenBotFather: () -> Unit,
) {
    val colors = NtnTheme.colors
    var filter by rememberSaveable { mutableStateOf(Filter.All) }
    // Con la matita accesa restano solo le chat da leggere, come dice il titolo.
    var onlyUnread by rememberSaveable { mutableStateOf(false) }
    // La scorciatoia "Chat da leggere" dell'icona accende lo stesso filtro della matita.
    val wantsToRead by ListRequest.toRead.collectAsState()
    LaunchedEffect(wantsToRead) {
        if (wantsToRead) {
            filter = Filter.All
            onlyUnread = true
            ListRequest.consume()
        }
    }
    val visible = chats.filter(filter::matches).filter { !onlyUnread || it.isToRead() }
    val pinned = visible.filter { it.pinned }
    val others = visible.filterNot { it.pinned }
    val toRead = chats.count { it.isToRead() }
    val insets = WindowInsets.safeDrawing.asPaddingValues()

    // Dai Messaggi salvati, che si aprono anche dall'elenco, indietro si torna alle chat.
    BackHandler(enabled = section == HomeSection.Saved) { onSectionChange(HomeSection.Chats) }

    // Si cambia sezione dalla pillola in basso: le pagine scorrono insieme di lato,
    // nella direzione della barra, partendo e fermandosi morbide.
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        // Cambiando sezione ogni lista resta al punto in cui era.
        val sections = rememberSaveableStateHolder()
        AnimatedContent(
            section,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                val spec = tween<IntOffset>(SECTION_MS, easing = FastOutSlowInEasing)
                slideInHorizontally(spec) { if (forward) it else -it } togetherWith
                    slideOutHorizontally(spec) { if (forward) -it else it }
            },
            label = "sezioni",
        ) { target ->
            sections.SaveableStateProvider(target.name) { when (target) {
                HomeSection.Contacts -> ContactsSection(telegram, insets, onOpenChat)
                HomeSection.Saved -> SavedSection(telegram, insets, (chats + archived).filter { it.canSend && it.secret == null }, onForward, onLink, onOpenAsChat)
                HomeSection.Managed -> ManagedSection(telegram, insets, onOpenManaged, onNewChat, onOpenBotFather)
                HomeSection.Chats -> ChatsList(chats, archived, filter, { filter = it }, toRead, pinned, others, insets, actions, onOpenChat, onOpenArchive, onlyUnread) {
                    onlyUnread = !onlyUnread
                }
            } }
        }

        TopFade()
        // Sfumatura sotto la barra fluttuante, perché le chat non si confondano con lei.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(insets.calculateBottomPadding() + 120.dp)
                .background(Brush.verticalGradient(listOf(colors.background.copy(alpha = 0f), colors.background))),
        )
        // La barra arriva a 72 dp dal bordo: la pastiglia sta 8 dp più su.
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = insets.calculateBottomPadding() + 80.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            UndoPill(actions, Modifier.padding(bottom = 8.dp))
            OfflinePill()
        }
        BottomBar(myInitial, section, onSectionChange, onOpenAccount, onOpenSearch, Modifier.align(Alignment.BottomCenter))
    }
    ChatActionDialogs(actions)
}

@Composable
private fun ChatsList(
    chats: List<ChatSummary>,
    archived: List<ChatSummary>,
    filter: Filter,
    onFilterChange: (Filter) -> Unit,
    toRead: Int,
    pinned: List<ChatSummary>,
    others: List<ChatSummary>,
    insets: PaddingValues,
    actions: ChatListActions,
    onOpenChat: (Long) -> Unit,
    onOpenArchive: () -> Unit,
    onlyUnread: Boolean,
    onToggleUnread: () -> Unit,
) {
    val colors = NtnTheme.colors
    var expanded by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    // La guida mette in evidenza la matita, che sta in cima.
    val guideOpen = LocalGuideSpots.current != null
    LaunchedEffect(guideOpen) { if (guideOpen) listState.scrollToItem(0) }
    // Riordinando si lavora su tutte le fissate, senza filtri.
    val allPinned = chats.filter { it.pinned }
    val reorder = remember(actions.reordering) { PinnedReorder(listState, allPinned.map { it.id }) }
    val reorderingMain = actions.reordering && !actions.reorderArchive
    BackHandler(enabled = reorderingMain) { actions.reordering = false }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = insets.calculateTopPadding() + 48.dp,
            // Spazio per la barra fluttuante in basso.
            bottom = insets.calculateBottomPadding() + 104.dp,
        ),
    ) {
        // Titolo e, a destra, il pulsante tondo con la matita: mostra solo le chat da leggere.
        // Acceso si inverte, come i filtri scelti.
        item {
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.weight(1f)) { Headline(toRead) }
                Box(
                    Modifier
                        .padding(end = 4.dp)
                        .size(48.dp)
                        .guideSpot(GuideSpot.Unread)
                        .clip(CircleShape)
                        .background(if (onlyUnread) colors.chipSelected else colors.raised)
                        .clickable(role = Role.Button, onClick = onToggleUnread)
                        .named(tr(R.string.mostra_solo_da_leggere)),
                    contentAlignment = Alignment.Center,
                ) {
                    PencilIcon(if (onlyUnread) colors.onChipSelected else colors.text)
                }
            }
        }
        if (reorderingMain) {
            pinnedReorderSection(allPinned, reorder, actions)
            return@LazyColumn
        }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Filter.entries.forEach { f ->
                    val unread = if (f == Filter.All) 0 else chats.count { f.matches(it) && it.isToRead() }
                    Chip(f.label, unread, selected = f == filter, onClick = { onFilterChange(f) })
                }
            }
        }
        if (chats.isEmpty()) {
            item {
                NtnText(
                    tr(R.string.caricamento_delle_chat),
                    NtnTheme.type.body,
                    Modifier.padding(start = 16.dp, top = 32.dp),
                    color = colors.textSecondary,
                )
            }
        }
        if (archived.isNotEmpty() && filter == Filter.All && !onlyUnread) {
            item(key = "archive") { ArchiveRow(archived, onOpenArchive, Modifier.padding(top = 24.dp)) }
        }
        chatSection(tr(R.string.fissate), pinned, actions, onOpenChat)
        chatSection(
            if (filter == Filter.All) tr(R.string.tutte_le_chat) else filter.label,
            others,
            actions,
            onOpenChat,
            expanded = if (onlyUnread) null else expanded,
            onToggle = { expanded = !expanded },
        )
    }
}

@Composable
private fun Headline(toRead: Int) {
    if (toRead == 0) BigHeadline(tr(R.string.nessuna_chat_da_leggere)) else BigHeadline(tr(R.string.hai), if (toRead == 1) tr(R.string.n1_chat) else tr(R.string.chat, toRead), tr(R.string.da_leggere_2))
}

// Titolo grande: una frase intera in Gelasio 32 sp, come i titoli delle pagine. Le parole chiave
// ("12 chat") hanno il colore del testo, il resto della frase è in grigio. Senza parole chiave
// ("I tuoi contatti.") la frase è tutta nel colore del testo.
@Composable
fun BigHeadline(before: String, strong: String = "", after: String = "") {
    val colors = NtnTheme.colors
    val text = buildAnnotatedString {
        if (strong.isEmpty()) {
            append(before)
        } else {
            withStyle(SpanStyle(color = colors.textSecondary)) { append(before) }
            append(strong)
            withStyle(SpanStyle(color = colors.textSecondary)) { append(after) }
        }
    }
    BigHeadline(text)
}

@Composable
fun BigHeadline(text: AnnotatedString) {
    BasicText(
        text,
        Modifier.padding(horizontal = 16.dp),
        style = NtnTheme.type.title.copy(fontSize = 32.sp, lineHeight = 38.sp, color = NtnTheme.colors.text),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatRow(
    chat: ChatSummary,
    modifier: Modifier,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    val voiceText = LocalVoiceText.current || chat.kind == ChatKind.Saved
    val last = chat.lastMessage?.let {
        if (hidesVoiceText(it.kind, it.text, voiceText, it.outgoing)) it.copy(text = "", styles = emptyList()) else it
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PhotoAvatar(chat.title.initial(), chat.photo)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (chat.secret == null) {
                    NtnText(chat.title, type.body, Modifier.weight(1f), maxLines = 1)
                } else {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        NtnText(chat.title, type.body, Modifier.weight(1f, fill = false), maxLines = 1)
                        LockIcon(colors.textSecondary, Modifier.padding(start = 6.dp).size(16.dp).named(tr(R.string.chat_segreta)))
                    }
                }
                if (last != null) {
                    Spacer(Modifier.width(8.dp))
                    NtnText(
                        formatListTime(last.date),
                        type.bodySmall.copy(fontSize = 12.sp),
                        color = if ((chat.unreadCount > 0 || chat.markedUnread) && !chat.muted) colors.text else colors.textSecondary,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val previewText = chat.secretPreview() ?: last?.preview(chat.kind) ?: ""
                if (last == null || last.styles.isEmpty()) {
                    NtnText(previewText, type.bodySmall, Modifier.weight(1f), color = colors.textSecondary, maxLines = 1)
                } else {
                    // Grassetto, corsivo e così via anche nell'anteprima; gli spoiler restano puntini.
                    val shift = previewText.length - describe(last.kind, last.text).length + describeShift(last.kind, last.text)
                    BasicText(
                        styledText(
                            previewText,
                            emptyList(),
                            last.styles.map { it.copy(start = it.start + shift, end = it.end + shift) },
                            colors.textSecondary,
                            emptySet(),
                            {},
                            {},
                            interactive = false,
                        ),
                        Modifier.weight(1f),
                        style = type.bodySmall.copy(color = colors.textSecondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        inlineContent = customEmojiContent(last.styles, colors.textSecondary, type.bodySmall.fontSize),
                    )
                }
                if (chat.mentionCount > 0) {
                    Spacer(Modifier.width(6.dp))
                    MentionBadge()
                }
                if (chat.unreadCount > 0) {
                    Spacer(Modifier.width(6.dp))
                    Badge(chat.unreadCount.toString(), muted = chat.muted)
                } else if (chat.markedUnread) {
                    // Segnata da leggere a mano: il badge senza numero.
                    Spacer(Modifier.width(6.dp))
                    Badge("", muted = chat.muted)
                }
            }
        }
        trailing?.invoke()
    }
}

// Quanto dura il passaggio tra una sezione e l'altra. La bolla nella barra si muove invece con la molla.
private const val SECTION_MS = 380

// Barra fluttuante: profilo a sinistra, sezioni al centro, ricerca a destra.
@Composable
internal fun BottomBar(
    myInitial: String,
    section: HomeSection,
    onSectionChange: (HomeSection) -> Unit,
    onOpenAccount: () -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier,
) {
    val colors = NtnTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val accounts = (LocalContext.current.applicationContext as NtnGramApp).accounts
        val slots by accounts.shown.collectAsState()
        val active by accounts.active.collectAsState()
        val elsewhere = slots.filter { it != active }.map { key(it.number) { chatsToRead(it) } }.sum()
        var choosing by remember { mutableStateOf(false) }
        val haptics = LocalHapticFeedback.current
        Box {
            NavCircle(
                onClick = onOpenAccount,
                Modifier.guideSpot(GuideSpot.Account),
                longClickLabel = tr(R.string.cambia_account),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    choosing = true
                },
            ) {
                NtnText(myInitial, NtnTheme.type.initial.copy(fontSize = 24.sp, lineHeight = 24.sp), Modifier.named(tr(R.string.impostazioni)))
            }
            // Il rosso è una presenza: qualcuno ha scritto a un altro account.
            if (elsewhere > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(14.dp)
                        .background(colors.background, CircleShape)
                        .padding(2.dp)
                        .background(NothingRed, CircleShape)
                        .named(tr(R.string.altro_account_da_leggere)),
                )
            }
            if (choosing) AccountMenu(accounts, onDismiss = { choosing = false })
        }
        // Pillola delle sezioni: quella aperta si allarga e mostra solo il nome, le altre restano un'icona.
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .height(56.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(colors.raised)
                .padding(4.dp),
        ) {
            // Sugli schermi stretti le icone cedono un po' di spazio al nome.
            val others = HomeSection.entries.size - 1
            val small = minOf(48.dp, (maxWidth - 96.dp) / others).coerceAtLeast(40.dp)
            val big = maxWidth - small * others
            val measurer = rememberTextMeasurer()
            val nameStyle = NtnTheme.type.body.copy(fontSize = 16.sp)
            // Se nella bolla il nome non ci sta (lingua, schermo, caratteri grandi) si rimpicciolisce, mai tagliato.
            val nameSizes = with(LocalDensity.current) {
                val room = (big - 12.dp).toPx()
                HomeSection.entries.associateWith { (16f * fitScale(measurer.measure(it.label, nameStyle, maxLines = 1).size.width.toFloat(), room)).sp }
            }
            // La bolla è una sola: scivola da una voce all'altra e si assesta.
            val place = animateDpAsState(small * section.ordinal, bounce(), label = "bolla")
            Box(
                Modifier
                    .offset { IntOffset(place.value.roundToPx(), 0) }
                    .width(big)
                    .fillMaxHeight()
                    .background(colors.navSelected, RoundedCornerShape(24.dp)),
            )
            Row(Modifier.fillMaxSize()) {
                HomeSection.entries.forEach { item ->
                    val selected = item == section
                    val width by animateDpAsState(if (selected) big else small, bounce(), label = "sezione")
                    Box(
                        Modifier
                            .width(width.coerceAtLeast(0.dp))
                            .fillMaxHeight()
                            .then(
                                when (item) {
                                    HomeSection.Saved -> Modifier.guideSpot(GuideSpot.Saved)
                                    HomeSection.Managed -> Modifier.guideSpot(GuideSpot.Managed)
                                    else -> Modifier
                                },
                            )
                            .clip(RoundedCornerShape(24.dp))
                            .clickable(role = Role.Tab) { onSectionChange(item) }
                            .named(item.label),
                        contentAlignment = Alignment.Center,
                    ) {
                        // L'icona sfuma nel nome mentre la bolla si allarga; il nome ha già la misura finale.
                        Crossfade(selected, animationSpec = tween(SECTION_MS / 2), label = "nome della sezione") { open ->
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                if (open) {
                                    NtnText(
                                        item.label,
                                        nameStyle.copy(fontSize = nameSizes.getValue(item)),
                                        Modifier.wrapContentWidth(unbounded = true).clearAndSetSemantics {},
                                        maxLines = 1,
                                    )
                                } else {
                                    SectionIcon(item, colors.idle)
                                }
                            }
                        }
                    }
                }
            }
        }
        NavCircle(onClick = onOpenSearch) {
            SearchIcon()
        }
    }
}

// Di quanto rimpicciolire un testo largo width perché stia in room; mai più grande di com'è.
internal fun fitScale(width: Float, room: Float): Float = if (width <= room || width <= 0f) 1f else (room / width).coerceAtLeast(0.6f)

fun String.initial(): String =
    trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#"

// Di una chat segreta nella lista non si legge mai il testo.
private fun ChatSummary.secretPreview(): String? = when (secret) {
    null -> null
    SecretState.Waiting -> tr(R.string.segreta_in_attesa, title)
    SecretState.Closed -> tr(R.string.segreta_chiusa)
    SecretState.Ready -> tr(if (unreadCount > 0) R.string.nuovo_messaggio else R.string.chat_segreta)
}

private fun LastMessage.preview(chatKind: ChatKind): String {
    val prefix = when {
        outgoing && chatKind != ChatKind.Channel && chatKind != ChatKind.Saved -> tr(R.string.tu_prefisso)
        senderName != null -> "$senderName: "
        else -> ""
    }
    return prefix + describe(kind, text)
}
