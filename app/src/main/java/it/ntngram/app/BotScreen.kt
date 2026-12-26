package it.ntngram.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.ChatIcon
import it.ntngram.app.designsystem.ChevronIcon
import it.ntngram.app.designsystem.NtnSwitch
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.BotInfo
import it.ntngram.app.tdlib.TelegramEngine
import kotlinx.coroutines.CoroutineScope

// La gestione di un bot: da qui come si presenta e cosa fa nei gruppi; chiave, comandi ed eliminazione restano a BotFather.
@Composable
fun BotScreen(telegram: TelegramEngine, userId: Long, appScope: CoroutineScope, onOpenChat: () -> Unit, onOpenBotFather: () -> Unit, onBack: () -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var info by remember { mutableStateOf<BotInfo?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val task = rememberManagedTask(appScope) { reload++ }
    val offline = LocalOffline.current
    LaunchedEffect(reload, offline) { failed = attemptManaged { info = telegram.botInfo(userId) } }

    fun back() {
        task.error = null
        if (editing) editing = false else onBack()
    }
    BackHandler { back() }
    val current = info
    if (current == null) {
        ManagedPage(null, ::back) { item(key = "attesa") { ManagedNote(failed ?: tr(R.string.caricamento)) } }
        return
    }
    AnimatedContent(editing, transitionSpec = { pageTransition(forward = targetState) }, label = "bot") { edit ->
        if (edit) {
            EditPage(tr(R.string.il_tuo_bot), current.name, current.description, current.photo, task, BOT_NAME_MAX, BOT_DESCRIPTION_MAX, ::back) { name, description, picture ->
                telegram.saveBot(current, name, description, picture)
            }
        } else {
            BotMain(
                current, task.error,
                onEdit = { editing = true },
                onJoinsGroups = {
                    info = current.copy(joinsGroups = it)
                    task.run { telegram.setBotJoinsGroups(userId, it) }
                },
                onReadsAll = {
                    info = current.copy(readsAll = it)
                    task.run { telegram.setBotReadsAll(userId, it) }
                },
                onOpenChat, onOpenBotFather, ::back,
            )
        }
    }
}

// I limiti di Telegram per i bot.
private const val BOT_NAME_MAX = 64
private const val BOT_DESCRIPTION_MAX = 512

@Composable
internal fun BotMain(
    info: BotInfo,
    error: String?,
    onEdit: () -> Unit,
    onJoinsGroups: (Boolean) -> Unit,
    onReadsAll: (Boolean) -> Unit,
    onOpenChat: () -> Unit,
    onOpenBotFather: () -> Unit,
    onBack: () -> Unit,
) {
    ManagedPage(null, onBack, error = error, trailing = { RoundButton(tr(R.string.apri_la_chat), onOpenChat) { ChatIcon() } }) {
        item(key = "nome") { ManagedHead(info.name, "Bot · @${info.username} · " + tr(R.string.creato_da_te)) }
        item(key = "griglia") {
            ManagedGrid(
                { CountCircle(tr(R.string.utenti_attivi), info.activeUsers, inverted = true, it, onClick = null) },
                {
                    SquareCard(tr(R.string.comandi), tr(R.string.n_con_botfather, info.commands), it, onClick = onOpenBotFather) {
                        NtnText("/", NtnTheme.type.number.copy(fontSize = 44.sp, lineHeight = 44.sp), Modifier.align(Alignment.CenterHorizontally))
                    }
                },
            )
        }
        if (info.canBeEdited) {
            item(key = "gestione") { ManagedLabel(tr(R.string.gestione)) }
            item(key = "dati") { ManagedRow(tr(R.string.nome_foto_descrizione), tr(R.string.come_si_presenta), 0, 2, onClick = onEdit) { ChevronIcon() } }
            item(key = "gruppi") {
                ManagedRow(tr(R.string.entra_nei_gruppi), null, 1, 2, role = Role.Switch, onClick = { onJoinsGroups(!info.joinsGroups) }) { NtnSwitch(info.joinsGroups) }
            }
            item(key = "legge") {
                ManagedRow(tr(R.string.legge_tutto), tr(R.string.legge_tutto_nota), 2, 2, role = Role.Switch, onClick = { onReadsAll(!info.readsAll) }) { NtnSwitch(info.readsAll) }
            }
        }
        item(key = "botfather") { ManagedLabel(tr(R.string.con_botfather)) }
        item(key = "chiave") { ManagedRow(tr(R.string.chiave_di_accesso), tr(R.string.chiave_di_accesso_nota), 0, 1, onClick = onOpenBotFather) { ChevronIcon() } }
        item(key = "elimina") { ManagedRow(tr(R.string.elimina_il_bot), null, 1, 1, color = NtnTheme.colors.danger, onClick = onOpenBotFather) { ChevronIcon() } }
        item(key = "nota") { ManagedNote(tr(R.string.con_botfather_nota)) }
    }
}
