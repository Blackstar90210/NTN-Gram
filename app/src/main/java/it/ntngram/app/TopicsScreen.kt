package it.ntngram.app

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.MenuItem
import it.ntngram.app.designsystem.NtnMenu
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.tdlib.ChatKind
import it.ntngram.app.tdlib.ChatSummary
import it.ntngram.app.tdlib.TopicList
import it.ntngram.app.tdlib.TopicSummary
import kotlinx.coroutines.delay

// Gli argomenti di un gruppo diviso in topic: stesse righe della lista chat,
// fissati in alto. Toccando il nome del gruppo si apre la sua scheda; tenendo
// premuto un argomento si può silenziarlo.
@Composable
fun TopicsScreen(
    topicList: TopicList,
    onOpenTopic: (Int) -> Unit,
    onOpenProfile: () -> Unit,
    onMute: (TopicSummary, Int) -> Unit,
    onBack: () -> Unit,
) {
    val state by topicList.state.collectAsState()
    val colors = NtnTheme.colors
    var menuFor by remember { mutableStateOf<Int?>(null) }
    var muteAsk by remember { mutableStateOf<TopicSummary?>(null) }
    muteAsk?.let { topic ->
        MuteDialog(topic.name, null, topic.muted, onMute = { onMute(topic, it) }, onDismiss = { muteAsk = null })
    }
    // La lista compare tutta insieme, in dissolvenza, quando gli argomenti sono arrivati:
    // niente righe che spuntano una sotto l'altra. Se tardano, intanto il nome del gruppo e l'attesa.
    var slow by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (state.loaded || slow) 1f else 0f, tween(180), label = "argomenti")
    LaunchedEffect(Unit) {
        delay(700)
        slow = true
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .topAndSidesPadding(),
    ) {
        Box(
            Modifier
                .padding(start = 12.dp, top = 8.dp)
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            BackIcon()
        }
        val listState = rememberLazyListState()
        // Telegram manda gli argomenti a blocchi: vicino al fondo si chiede il blocco dopo.
        LaunchedEffect(state.hasMore, state.topics.size) {
            if (!state.hasMore) return@LaunchedEffect
            snapshotFlow { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= listState.layoutInfo.totalItemsCount - 15 }
                .collect { if (it) topicList.loadMore() }
        }
        Box(Modifier.fillMaxSize()) { LazyColumn(
            Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha },
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottomInset() + 32.dp),
        ) {
            item {
                Column(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button, onClick = onOpenProfile)
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    NtnText(state.title, NtnTheme.type.title, maxLines = 2)
                    val count = maxOf(state.total, state.topics.size)
                    if (count > 0) {
                        NtnText(
                            if (count == 1) tr(R.string.n1_argomento) else tr(R.string.argomenti, count),
                            NtnTheme.type.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
            val note = when {
                !state.loaded -> tr(R.string.carico_argomenti)
                state.error != null -> tr(R.string.non_riesco_a_caricare_gli, state.error)
                state.topics.isEmpty() -> tr(R.string.questo_gruppo_non_ha_ancora)
                else -> null
            }
            if (note != null) {
                item {
                    NtnText(note, NtnTheme.type.body, Modifier.padding(start = 16.dp, top = 24.dp, end = 16.dp), color = colors.textSecondary)
                }
            }
            topicSection(tr(R.string.fissati), state.topics.filter { it.pinned }, menuFor, { menuFor = it }, onOpenTopic, { muteAsk = it })
            topicSection(tr(R.string.argomenti_2), state.topics.filterNot { it.pinned }, menuFor, { menuFor = it }, onOpenTopic, { muteAsk = it })
            item { Spacer(Modifier.height(8.dp)) }
        }
            BottomFade()
        }
    }
}

private fun LazyListScope.topicSection(
    title: String,
    topics: List<TopicSummary>,
    menuFor: Int?,
    onMenu: (Int?) -> Unit,
    onOpenTopic: (Int) -> Unit,
    onAskMute: (TopicSummary) -> Unit,
) {
    if (topics.isEmpty()) return
    item(key = "label-$title") { SectionLabel(title) }
    itemsIndexed(topics, key = { _, topic -> topic.id }) { index, topic ->
        Box(Modifier.padding(top = if (index == 0) 0.dp else 2.dp)) {
            ChatRow(
                topic.asChat(),
                Modifier,
                groupShape(index, topics.lastIndex),
                onClick = { onOpenTopic(topic.id) },
                onLongClick = { onMenu(topic.id) },
            )
            if (menuFor == topic.id) {
                NtnMenu(
                    listOf(MenuItem(muteLabel(topic.muted)) { onAskMute(topic) }),
                    onDismiss = { onMenu(null) },
                    alignEnd = true,
                )
            }
        }
    }
}

// Un argomento mostrato con la stessa riga di una chat di gruppo.
private fun TopicSummary.asChat() = ChatSummary(
    id = id.toLong(),
    title = if (closed) tr(R.string.chiuso_2, name) else name,
    kind = ChatKind.Group,
    lastMessage = lastMessage,
    unreadCount = unreadCount,
    mentionCount = mentionCount,
    muted = muted,
    pinned = pinned,
)
