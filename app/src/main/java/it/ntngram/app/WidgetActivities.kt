package it.ntngram.app

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.NtnButton
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.designsystem.SendIcon
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.tdlib.Authorization
import it.ntngram.app.tdlib.ChatKind
import it.ntngram.app.tdlib.ChatSummary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// Il tema dell'app (o del telefono) per le finestre dei widget.
@Composable
private fun WidgetTheme(app: NtnGramApp, slot: AccountSlot, content: @Composable () -> Unit) {
    val dark = appInDarkTheme(app)
    NtnTheme(dark = dark) {
        CompositionLocalProvider(
            LocalFiles provides slot.telegram.files.collectAsState(),
            LocalDownload provides slot.telegram::download,
            LocalShowPhotos provides app.avatars.photos.collectAsState().value,
            content = content,
        )
    }
}

private fun ChatKind.label() = when (this) {
    ChatKind.Private -> tr(R.string.privata)
    ChatKind.Group -> tr(R.string.gruppo)
    ChatKind.Channel -> tr(R.string.canale)
    ChatKind.Saved -> tr(R.string.salvati_2)
}

// Configurazione dei widget Preferiti (da 1 a 5 chat) e Scrivi veloce (dove scrivere). Entrambi: il tema.
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        // Se si esce senza finire, il widget non viene aggiunto.
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val app = application as NtnGramApp
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider?.className
        val favorites = provider == FavoritesWidget::class.java.name
        val done = {
            Widgets.updateAll(this)
            app.widgetHost.refreshChats()
            setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            finish()
        }
        // Un widget nuovo è dell'account in uso; riaprendo le scelte resta del suo.
        val chosen = if (WidgetStore.isSet(this, widgetId)) app.accounts.byNumber(WidgetStore.account(this, widgetId)) else null
        val slot = chosen ?: app.accounts.active.value
        WidgetStore.setAccount(this, widgetId, slot.number)
        setContent {
            WidgetTheme(app, slot) {
                if (favorites) FavoritesConfig(app, slot, widgetId, onDone = done, onCancel = this::finish)
                else WriteConfig(app, slot, widgetId, onDone = done, onCancel = this::finish)
            }
        }
    }
}

@Composable
private fun ConfigFrame(title: String, subtitle: String, onCancel: () -> Unit, onDone: () -> Unit, content: @Composable () -> Unit) {
    val colors = NtnTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding(),
    ) {
        Box(
            Modifier
                .padding(start = 12.dp, top = 8.dp)
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) { BackIcon() }
        NtnText(title, NtnTheme.type.title, Modifier.padding(start = 32.dp, top = 8.dp))
        NtnText(subtitle, NtnTheme.type.body, Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp), color = colors.textSecondary)
        Box(Modifier.weight(1f)) { content() }
        NtnButton(tr(R.string.fine), onDone, Modifier.padding(16.dp))
    }
}

@Composable
private fun ThemeChoiceRow(widgetId: Int, app: NtnGramApp) {
    val colors = NtnTheme.colors
    var theme by remember { mutableStateOf(WidgetStore.theme(app, widgetId)) }
    SectionLabel(tr(R.string.tema_del_widget))
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
        listOf(tr(R.string.automatico), tr(R.string.chiaro), tr(R.string.scuro)).forEachIndexed { index, label ->
            val selected = theme == index
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (selected) colors.inverse else colors.surface)
                    .clickable(role = Role.Button) {
                        theme = index
                        WidgetStore.setTheme(app, widgetId, index)
                    }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                NtnText(label, NtnTheme.type.body, color = if (selected) colors.onInverse else colors.text, maxLines = 1)
            }
        }
    }
}

@Composable
private fun FavoritesConfig(app: NtnGramApp, slot: AccountSlot, widgetId: Int, onDone: () -> Unit, onCancel: () -> Unit) {
    val colors = NtnTheme.colors
    val main by slot.telegram.chats.collectAsState()
    val archived by slot.telegram.archivedChats.collectAsState()
    // Le chat segrete non stanno nella Home.
    val chats = (main + archived).filter { it.secret == null }
    var chosen by remember { mutableStateOf(WidgetStore.favorites(app, widgetId)) }
    // Chi sceglie vede il widget già come sarà: le scelte si salvano a ogni tocco.
    fun toggle(id: Long) {
        chosen = if (id in chosen) chosen - id else if (chosen.size < 5) chosen + id else chosen
        WidgetStore.setFavorites(app, widgetId, chosen)
    }
    ConfigFrame(tr(R.string.preferiti), tr(R.string.scegli_fino_a_5_chat), onCancel, onDone) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) {
            item { SectionLabel(tr(R.string.chat_di_5, chosen.size)) }
            itemsIndexed(chats, key = { _, chat -> chat.id }) { index, chat ->
                val selected = chat.id in chosen
                Row(
                    Modifier
                        .padding(top = if (index == 0) 0.dp else 2.dp)
                        .fillMaxWidth()
                        .clip(groupShape(index, chats.lastIndex))
                        .background(colors.surface)
                        .clickable(role = Role.Checkbox) { toggle(chat.id) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PhotoAvatar(chat.title.initial(), chat.photo, size = 40.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        NtnText(chat.title, NtnTheme.type.body, maxLines = 1)
                        NtnText(chat.kind.label(), NtnTheme.type.bodySmall, color = colors.textSecondary)
                    }
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .then(if (selected) Modifier.background(colors.inverse) else Modifier.border(1.5.dp, colors.textSecondary, CircleShape)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) NtnText("✓", NtnTheme.type.bodySmall, color = colors.onInverse)
                    }
                }
            }
            item {
                NtnText(
                    tr(R.string.il_puntino_compare_quando_la),
                    NtnTheme.type.bodySmall,
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    color = colors.textSecondary,
                )
            }
            item { ThemeChoiceRow(widgetId, app) }
        }
    }
}

@Composable
private fun WriteConfig(app: NtnGramApp, slot: AccountSlot, widgetId: Int, onDone: () -> Unit, onCancel: () -> Unit) {
    val colors = NtnTheme.colors
    val main by slot.telegram.chats.collectAsState()
    val archived by slot.telegram.archivedChats.collectAsState()
    val chats = (main + archived).filter { it.kind != ChatKind.Saved && !it.isForum && it.secret == null }
    var target by remember { mutableStateOf(WidgetStore.target(app, widgetId)) }
    var picking by remember { mutableStateOf(false) }
    fun choose(id: Long, name: String) {
        target = id to name
        WidgetStore.setTarget(app, widgetId, id, name)
    }
    ConfigFrame(tr(R.string.scrivi_veloce), tr(R.string.scegli_dove_arriva_il_testo), onCancel, onDone) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) {
            item { SectionLabel(tr(R.string.scrivi_a)) }
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .clickable(role = Role.RadioButton) { choose(0L, tr(R.string.salvati_2)); picking = false }
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                ) {
                    NtnText(tr(R.string.messaggi_salvati), NtnTheme.type.body, Modifier.weight(1f))
                    if (target.first == 0L) NtnText("✓", NtnTheme.type.body)
                }
            }
            item {
                Row(
                    Modifier
                        .padding(top = 2.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .clickable(role = Role.Button) { picking = !picking }
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                ) {
                    NtnText(tr(R.string.una_chat), NtnTheme.type.body, Modifier.weight(1f))
                    NtnText(if (target.first != 0L) target.second else tr(R.string.scegli), NtnTheme.type.body, color = colors.textSecondary, maxLines = 1)
                }
            }
            if (picking) {
                itemsIndexed(chats, key = { _, chat -> chat.id }) { index, chat ->
                    Row(
                        Modifier
                            .padding(top = if (index == 0) 8.dp else 2.dp)
                            .fillMaxWidth()
                            .clip(groupShape(index, chats.lastIndex))
                            .background(colors.surface)
                            .clickable(role = Role.RadioButton) { choose(chat.id, chat.title); picking = false }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PhotoAvatar(chat.title.initial(), chat.photo, size = 40.dp)
                        Spacer(Modifier.width(14.dp))
                        NtnText(chat.title, NtnTheme.type.body, Modifier.weight(1f), maxLines = 1)
                        if (target.first == chat.id) NtnText("✓", NtnTheme.type.body)
                    }
                }
            }
            item {
                NtnText(
                    tr(R.string.tocca_il_widget_scrivi_nella),
                    NtnTheme.type.bodySmall,
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    color = colors.textSecondary,
                )
            }
            item { ThemeChoiceRow(widgetId, app) }
        }
    }
}

// La finestrella di Scrivi veloce: un campo di testo sopra la home, senza aprire l'app intera.
class QuickWriteActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.fixKeyboardInsets()
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val app = application as NtnGramApp
        val (chatId, name) = WidgetStore.target(app, widgetId)
        val slot = app.accounts.byNumber(WidgetStore.account(app, widgetId)) ?: app.accounts.first
        setContent {
            WidgetTheme(app, slot) {
                QuickWrite(app, slot, chatId, name, onClose = this::finish)
            }
        }
    }
}

@Composable
private fun QuickWrite(app: NtnGramApp, slot: AccountSlot, chatId: Long, name: String, onClose: () -> Unit) {
    val colors = NtnTheme.colors
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(
        Modifier
            .fillMaxSize()
            .clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, onClick = onClose)
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .padding(start = 11.dp, end = 11.dp, top = 140.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(colors.menu)
                .clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {}
                .padding(20.dp),
        ) {
            NtnText(tr(R.string.scrivi_a_nome, name.uppercase()), NtnTheme.type.label.copy(fontSize = 12.sp), maxLines = 1)
            Spacer(Modifier.height(16.dp))
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 220.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.raised)
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .focusRequester(focus),
                textStyle = NtnTheme.type.body.copy(color = colors.text),
                cursorBrush = SolidColor(colors.text),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                NtnText(
                    tr(R.string.annulla),
                    NtnTheme.type.body,
                    Modifier
                        .weight(1f)
                        .clickable(role = Role.Button, onClick = onClose)
                        .padding(vertical = 12.dp),
                    color = colors.textSecondary,
                )
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(if (text.isNotBlank() && !sending) colors.inverse else colors.raised)
                        .clickable(enabled = text.isNotBlank() && !sending, role = Role.Button) {
                            sending = true
                            scope.launch {
                                val ok = send(app, slot, chatId, text.trim())
                                if (ok) {
                                    onClose()
                                } else {
                                    sending = false
                                    Toast.makeText(app, tr(R.string.non_e_stato_possibile_inviare), Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    SendIcon(if (text.isNotBlank() && !sending) colors.onInverse else colors.textSecondary)
                }
            }
        }
    }
}

// Aspetta che l'accesso sia pronto (l'app può essere appena partita) e invia; la rete resta accesa
// ancora un po' perché il messaggio parta davvero.
private suspend fun send(app: NtnGramApp, slot: AccountSlot, chatId: Long, text: String): Boolean {
    app.network.acquire("scrivi veloce", slot)
    try {
        val ready = withTimeoutOrNull(20_000) { slot.telegram.status.first { it.authorization == Authorization.Ready } }
        if (ready == null) return false
        val target = if (chatId != 0L) chatId else slot.telegram.savedChatId()
        return runCatching { slot.telegram.saveNote(target, text) }.isSuccess
    } finally {
        app.network.release(10_000L, tr(R.string.scrivi_veloce_finito), slot)
    }
}
