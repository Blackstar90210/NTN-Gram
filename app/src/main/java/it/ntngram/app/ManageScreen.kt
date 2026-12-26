package it.ntngram.app

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.ChatIcon
import it.ntngram.app.designsystem.CheckIcon
import it.ntngram.app.designsystem.ChevronIcon
import it.ntngram.app.designsystem.CloseIcon
import it.ntngram.app.designsystem.NtnButton
import it.ntngram.app.designsystem.NtnSwitch
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.PlusIcon
import it.ntngram.app.tdlib.InviteLink
import it.ntngram.app.tdlib.JoinRequest
import it.ntngram.app.tdlib.ManagedInfo
import it.ntngram.app.tdlib.ManagedKind
import it.ntngram.app.tdlib.Member
import it.ntngram.app.tdlib.TelegramEngine
import it.ntngram.app.tdlib.TelegramException
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import it.ntngram.app.tdlib.AvatarPhoto

// Le pagine della gestione di un gruppo o di un canale.
internal enum class ManagePage {
    Main, Edit, Address, Link, OneLink, LinkForm, Requests, Members, AddPeople, Admins, Rights, Permissions, Blocked,
    Reactions, AutoDelete, SlowMode, Comments, Events, Pinned,
}

// Gli interruttori della pagina di gestione.
internal enum class ManageSwitch { Sign, Approves, OldMessages, Protected, Topics }

// Le pagine aperte una sull'altra, dalla gestione in giù.
private val PathSaver = Saver<List<ManagePage>, String>(
    save = { path -> path.joinToString(",") { it.name } },
    restore = { text -> text.split(",").map { ManagePage.valueOf(it) } },
)

// Quello che serve a ogni modifica: una alla volta, si finisce anche uscendo dalla pagina, l'errore si legge in basso.
internal class ManagedTask(private val context: Context, private val scope: CoroutineScope, private val onDone: () -> Unit) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var shown = true

    fun run(done: String? = null, then: () -> Unit = {}, work: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            val problem = attemptManaged(work)
            busy = false
            if (problem == null) {
                done?.let { shortToast(context, it) }
                if (shown) then()
            } else if (shown) {
                error = problem
            } else {
                longToast(context, problem)
            }
            // Anche dopo un errore: una parte potrebbe essere stata salvata.
            onDone()
        }
    }
}

@Composable
internal fun rememberManagedTask(scope: CoroutineScope, onDone: () -> Unit): ManagedTask {
    val context = LocalContext.current.applicationContext
    val task = remember { ManagedTask(context, scope, onDone) }
    DisposableEffect(task) { onDispose { task.shown = false } }
    return task
}

// La gestione di un gruppo o di un canale. onMoved: il gruppo è passato a supergruppo e ha un altro numero.
@Composable
fun ManageScreen(
    telegram: TelegramEngine,
    chatId: Long,
    appScope: CoroutineScope,
    onMoved: (Long) -> Unit,
    onOpenChat: () -> Unit,
    onOpenMessage: (messageId: Long, topicId: Int) -> Unit,
    onBack: () -> Unit,
) {
    val pinned = remember(chatId) { telegram.openPinned(chatId) }
    DisposableEffect(pinned) { onDispose { telegram.closePinned(pinned) } }
    val pinnedState by pinned.state.collectAsState()
    var path by rememberSaveable(stateSaver = PathSaver) { mutableStateOf(listOf(ManagePage.Main)) }
    // La persona della pagina "Cosa può fare".
    var personId by rememberSaveable { mutableStateOf(0L) }
    var personName by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    var info by remember { mutableStateOf<ManagedInfo?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val task = rememberManagedTask(appScope) { reload++ }
    val managed by telegram.managedChats.collectAsState()
    val live = managed.firstOrNull { it.id == chatId }
    val offline = LocalOffline.current
    LaunchedEffect(reload, live, offline) {
        failed = attemptManaged { info = telegram.managedInfo(chatId) }
    }
    // Non lo si gestisce più (eliminato, o tolti da amministratore): la pagina non ha più senso.
    // Passando a supergruppo il vecchio numero sparisce dall'elenco: lì si va al nuovo, non indietro.
    var seen by remember { mutableStateOf(false) }
    var moved by remember { mutableStateOf(false) }
    LaunchedEffect(live == null, task.busy) {
        if (live != null) seen = true else if (seen && !moved && !task.busy) onBack()
    }

    fun open(page: ManagePage) {
        task.error = null
        path = path + page
    }
    fun back() {
        task.error = null
        if (path.size > 1) path = path.dropLast(1) else onBack()
    }
    fun openRights(person: Member) {
        personId = person.userId
        personName = person.name.ifBlank { tr(R.string.senza_nome) }
        open(ManagePage.Rights)
    }
    fun move(id: Long) {
        moved = true
        onMoved(id)
    }
    // Se nel frattempo il gruppo è passato a supergruppo si continua da quello, anche se poi qualcosa va storto.
    fun runMoving(then: () -> Unit, done: String? = null, work: suspend ((Long) -> Unit) -> Unit) {
        var now = chatId
        task.run(done, then = { if (now != chatId) move(now) else then() }) {
            try {
                work { now = it }
            } catch (e: TelegramException) {
                if (now != chatId && task.shown) move(now)
                throw e
            }
        }
    }
    // La modifica in attesa del sì al passaggio a supergruppo.
    var upgrade by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun askUpgrade(basic: Boolean, change: () -> Unit) {
        if (basic) upgrade = change else change()
    }
    fun switch(now: ManagedInfo, which: ManageSwitch, on: Boolean) {
        if (offline || task.busy) return
        // L'interruttore si sposta subito; se Telegram rifiuta, la rilettura lo rimette a posto.
        when (which) {
            ManageSwitch.Sign -> {
                info = now.copy(signMessages = on)
                task.run { telegram.setSignMessages(chatId, on) }
            }
            ManageSwitch.Approves -> {
                info = now.copy(approves = on)
                task.run { telegram.setApproves(chatId, on) }
            }
            ManageSwitch.Protected -> {
                info = now.copy(protectedContent = on)
                task.run { telegram.setProtected(chatId, on) }
            }
            ManageSwitch.OldMessages -> askUpgrade(now.basic) {
                info = now.copy(oldMessages = on)
                runMoving({}) { moved -> telegram.setOldMessages(chatId, on, moved) }
            }
            ManageSwitch.Topics -> askUpgrade(now.basic) {
                info = now.copy(topics = on)
                runMoving({}) { moved -> telegram.setTopics(chatId, on, moved) }
            }
        }
    }
    // Gli altri link d'invito, e quello aperto ("" = nuovo).
    var links by remember { mutableStateOf<List<InviteLink>?>(null) }
    var linksFailed by remember { mutableStateOf<String?>(null) }
    var linkOpen by rememberSaveable { mutableStateOf("") }
    val showLinks = ManagePage.Link in path
    LaunchedEffect(showLinks, reload, offline) {
        if (showLinks) linksFailed = attemptManaged { links = telegram.inviteLinks(chatId) }
    }
    BackHandler { back() }
    upgrade?.let { change -> UpgradeDialog(onConfirm = change, onDismiss = { upgrade = null }) }

    val current = info
    if (current == null) {
        ManagedPage(null, ::back) { item(key = "attesa") { ManagedNote(failed ?: tr(R.string.caricamento)) } }
        return
    }
    val pages = rememberSaveableStateHolder()
    AnimatedContent(path, transitionSpec = { pageTransition(forward = targetState.size > initialState.size) }, label = "gestione") { shown ->
        val page: @Composable () -> Unit = {
            when (shown.last()) {
                ManagePage.Main -> ManageMain(
                    current,
                    requests = live?.requests ?: 0,
                    pinned = pinnedState.items.size.takeIf { pinnedState.loaded },
                    error = task.error,
                    onOpen = ::open,
                    onSwitch = { which, on -> switch(current, which, on) },
                    onEnd = {
                        if (!offline) task.run(tr(if (current.owner) R.string.eliminato else R.string.sei_uscito), then = onBack) {
                            if (current.owner) telegram.deleteForEveryone(chatId) else telegram.leaveManaged(chatId)
                        }
                    },
                    onOpenChat = onOpenChat,
                    onBack = ::back,
                )
                ManagePage.Edit -> EditPage(
                    title = tr(if (current.kind == ManagedKind.Channel) R.string.il_tuo_canale else R.string.il_tuo_gruppo),
                    name = current.title,
                    description = current.description,
                    photo = current.photo,
                    task = task,
                    onBack = ::back,
                ) { name, description, picture -> telegram.saveManaged(current, name, description, picture) }
                ManagePage.Address -> AddressPage(telegram, current, task, ::move, ::back)
                ManagePage.Link -> LinkPage(
                    current, links, task.busy, task.error ?: linksFailed,
                    onNew = { task.run(tr(R.string.link_nuovo)) { telegram.newInviteLink(chatId) } },
                    onOpen = {
                        linkOpen = it
                        open(if (it.isEmpty()) ManagePage.LinkForm else ManagePage.OneLink)
                    },
                    onBack = ::back,
                )
                ManagePage.OneLink -> OneLinkPage(
                    links?.firstOrNull { it.link == linkOpen }, links != null, task.busy, task.error ?: linksFailed,
                    onEdit = { open(ManagePage.LinkForm) },
                    onRevoke = { task.run(tr(R.string.link_annullato), then = ::back) { telegram.revokeInviteLink(chatId, linkOpen) } },
                    onBack = ::back,
                )
                ManagePage.LinkForm -> {
                    val old = links?.firstOrNull { it.link == linkOpen }
                    // Senza conoscere il link non si può modificare: si salverebbero valori vuoti al posto dei suoi.
                    if (linkOpen.isNotEmpty() && old == null) {
                        OneLinkPage(null, links != null, task.busy, task.error ?: linksFailed, onEdit = {}, onRevoke = {}, onBack = ::back)
                    } else LinkFormPage(
                        old, task.busy, task.error,
                        onSave = { name, expires, limit, approval ->
                            task.run(tr(if (linkOpen.isEmpty()) R.string.link_creato else R.string.salvato_2), then = ::back) {
                                telegram.saveInviteLink(chatId, linkOpen, name, expires, limit, approval)
                            }
                        },
                        onBack = ::back,
                    )
                }
                ManagePage.Reactions -> ReactionsPage(
                    current, telegram.reactionEmoji, task.busy, task.error,
                    onSave = { chosen -> task.run(tr(R.string.salvato_2), then = ::back) { telegram.saveReactions(chatId, chosen) } },
                    onBack = ::back,
                )
                ManagePage.AutoDelete -> AutoDeletePage(
                    current, task.busy, task.error,
                    onSave = { seconds -> task.run(tr(R.string.salvato_2), then = ::back) { telegram.setAutoDelete(chatId, seconds) } },
                    onBack = ::back,
                )
                ManagePage.SlowMode -> SlowModePage(
                    current, task.busy, task.error,
                    onSave = { seconds -> askUpgrade(current.basic) { runMoving(::back, tr(R.string.salvato_2)) { moved -> telegram.setSlowMode(chatId, seconds, moved) } } },
                    onBack = ::back,
                )
                ManagePage.Comments -> CommentsPage(
                    telegram, current, task,
                    onSave = { group ->
                        askUpgrade(group?.basic == true) { task.run(tr(R.string.salvato_2), then = ::back) { telegram.setCommentsGroup(chatId, group?.chatId ?: 0) } }
                    },
                    onBack = ::back,
                )
                ManagePage.Events -> EventsPage(telegram, chatId, ::back)
                ManagePage.Pinned -> PinnedOf(pinned, pinnedState, { onOpenMessage(it.id, it.topicId) }, ::back)
                ManagePage.Requests -> RequestsPage(telegram, chatId, live?.requests ?: 0, appScope, ::back)
                ManagePage.Members -> MembersPage(telegram, current, task, onAdd = { open(ManagePage.AddPeople) }, onRights = ::openRights, onBack = ::back)
                ManagePage.AddPeople -> AddPeoplePage(
                    telegram, current, task,
                    onDone = { notAdded ->
                        when (notAdded) {
                            0 -> shortToast(context, tr(R.string.salvato_2))
                            1 -> longToast(context, tr(R.string.n1_non_aggiunto))
                            else -> longToast(context, tr(R.string.n_non_aggiunti, notAdded))
                        }
                        back()
                    },
                    onBack = ::back,
                )
                ManagePage.Admins -> AdminsPage(current, ::openRights, onAdd = { open(ManagePage.Members) }, onBack = ::back)
                ManagePage.Rights -> RightsPage(telegram, current, personId, personName, task, ::move, ::back)
                ManagePage.Permissions -> PermissionsPage(
                    current, task.busy, task.error,
                    onSave = { chosen -> task.run(tr(R.string.salvato_2), then = ::back) { telegram.saveMemberPermissions(chatId, chosen) } },
                    onBack = ::back,
                )
                ManagePage.Blocked -> BlockedPage(telegram, current, task, ::back)
            }
        }
        // Tornando indietro la pagina di gestione è al punto in cui la si era lasciata.
        if (shown.size == 1) pages.SaveableStateProvider("gestione", page) else page()
    }
}

@Composable
internal fun ManageMain(
    info: ManagedInfo,
    requests: Int,
    // Quanti messaggi fissati, null finché non si sa.
    pinned: Int?,
    error: String?,
    onOpen: (ManagePage) -> Unit,
    onSwitch: (ManageSwitch, Boolean) -> Unit,
    onEnd: () -> Unit,
    onOpenChat: () -> Unit,
    onBack: () -> Unit,
) {
    var ending by remember { mutableStateOf(false) }
    if (ending) EndDialog(info, onConfirm = onEnd, onDismiss = { ending = false })
    val channel = info.kind == ManagedKind.Channel
    ManagedPage(null, onBack, error = error, trailing = { RoundButton(tr(R.string.apri_la_chat), onOpenChat) { ChatIcon() } }) {
        item(key = "nome") {
            val visibility = when {
                channel && info.username != null -> tr(R.string.canale_pubblico) + " · @${info.username}"
                channel -> tr(R.string.canale_privato)
                info.username != null -> tr(R.string.gruppo_pubblico) + " · @${info.username}"
                else -> tr(R.string.gruppo_privato)
            }
            ManagedHead(info.title, visibility + " · " + tr(if (info.owner) R.string.sei_proprietario else R.string.sei_amministratore))
        }
        item(key = "griglia") {
            ManagedGrid(
                {
                    CountCircle(tr(if (channel) R.string.iscritti else R.string.membri_2), info.people, inverted = true, it, onClick = { onOpen(ManagePage.Members) })
                },
                {
                    SquareCard(tr(R.string.amministratori), tr(R.string.n_con_te, info.admins.size.coerceAtLeast(1)), it, onClick = { onOpen(ManagePage.Admins) }) { AdminFaces(info) }
                },
                {
                    SquareCard(
                        tr(R.string.link_d_invito),
                        info.shownLink()?.removePrefix("https://") ?: tr(if (info.canInvite) R.string.link_da_creare else R.string.link_non_visibile),
                        it,
                        onClick = if (info.canInvite || info.username != null) ({ onOpen(ManagePage.Link) }) else null,
                    ) { LinkDots() }
                },
                {
                    CountCircle(tr(R.string.richieste), requests, inverted = false, it, onClick = if (info.canInvite) ({ onOpen(ManagePage.Requests) }) else null)
                },
            )
        }
        // Un blocco per argomento; ognuno c'è solo se ha almeno una voce che questa persona può usare.
        fun block(title: Int, rows: List<@Composable (Int, Int) -> Unit>) {
            if (rows.isEmpty()) return
            item(key = "blocco-$title") { ManagedLabel(tr(title)) }
            itemsIndexed(rows, key = { index, _ -> "riga-$title-$index" }) { index, row -> row(index, rows.lastIndex) }
        }
        fun open(title: Int, value: String, page: ManagePage): @Composable (Int, Int) -> Unit = { index, last ->
            ManagedRow(tr(title), value, index, last, onClick = { onOpen(page) }) { ChevronIcon() }
        }
        fun switch(title: Int, note: Int, on: Boolean, which: ManageSwitch): @Composable (Int, Int) -> Unit = { index, last ->
            ManagedRow(tr(title), tr(note), index, last, role = Role.Switch, onClick = { onSwitch(which, !on) }) { NtnSwitch(on) }
        }
        val public = info.username != null
        block(R.string.presentazione, buildList {
            if (info.canChangeInfo) add(open(R.string.nome_foto_descrizione, tr(R.string.come_si_presenta), ManagePage.Edit))
            if (info.owner) add(open(R.string.chi_puo_trovarlo_voce, tr(if (public) R.string.pubblico else R.string.privato_solo_link), ManagePage.Address))
        })
        block(R.string.chi_entra, buildList {
            if (!channel && public && info.canBan) add(switch(R.string.approva_chi_entra, R.string.approva_gruppo_nota, info.approves, ManageSwitch.Approves))
            // Nei gruppi pubblici e in quelli dei commenti i messaggi di prima si vedono sempre.
            if (!channel && !public && info.linkedChat == 0L && info.canChangeInfo) {
                add(switch(R.string.mostra_messaggi_prima, R.string.mostra_messaggi_prima_nota, info.oldMessages, ManageSwitch.OldMessages))
            }
        })
        block(R.string.messaggi_titolo, buildList {
            add(open(R.string.messaggi_fissati, if (pinned == null) "…" else if (pinned == 0) tr(R.string.nessuno) else "$pinned", ManagePage.Pinned))
            if (channel && info.canChangeInfo) {
                add(switch(R.string.firma_i_messaggi, R.string.firma_nota, info.signMessages, ManageSwitch.Sign))
                add(open(R.string.gruppo_dei_commenti, if (info.linkedChat == 0L) tr(R.string.nessuno) else info.linkedTitle, ManagePage.Comments))
            }
            if (!channel && info.canBan) {
                val shown = info.shownPermissions()
                add(open(R.string.cosa_possono_fare, tr(R.string.n_permessi, shown.count { it in info.permissions }, shown.size), ManagePage.Permissions))
                val slow = when (info.slowMode) {
                    0 -> tr(R.string.spenta)
                    60 -> tr(R.string.un_messaggio_al_minuto)
                    3600 -> tr(R.string.un_messaggio_all_ora)
                    else -> tr(R.string.un_messaggio_ogni, slowModeLabel(info.slowMode))
                }
                add(open(R.string.modalita_lenta, slow, ManagePage.SlowMode))
            }
            if (info.canChangeInfo) {
                add(open(R.string.reazioni, reactionsLabel(info.reactions), ManagePage.Reactions))
                add(open(R.string.eliminazione_automatica, autoDeleteLabel(info.autoDelete), ManagePage.AutoDelete))
            }
            if (info.owner) add(switch(R.string.proteggi_contenuti, R.string.proteggi_contenuti_nota, info.protectedContent, ManageSwitch.Protected))
            // Il gruppo dei commenti di un canale non può avere argomenti.
            if (info.owner && !channel && info.linkedChat == 0L) add(switch(R.string.argomenti_titolo, R.string.argomenti_nota, info.topics, ManageSwitch.Topics))
        })
        block(R.string.controllo, buildList {
            if (!info.basic) add(open(R.string.azioni_recenti, tr(R.string.azioni_recenti_nota), ManagePage.Events))
            val blocked = info.blocked
            if (info.canBan && blocked != null) {
                add(open(R.string.persone_bloccate, if (blocked == 0) tr(R.string.nessuna_persona) else "$blocked", ManagePage.Blocked))
            }
        })
        item(key = "fine") {
            Spacer(Modifier.height(24.dp))
            val possible = !info.owner || info.canBeDeleted
            ManagedRow(
                tr(
                    when {
                        info.owner -> if (channel) R.string.elimina_il_canale else R.string.elimina_il_gruppo
                        channel -> R.string.esci_dal_canale
                        else -> R.string.esci_dal_gruppo
                    },
                ),
                if (possible) null else tr(R.string.non_si_puo_eliminare),
                0, 0,
                color = if (possible) NtnTheme.colors.danger else NtnTheme.colors.textSecondary,
                onClick = if (possible) ({ ending = true }) else null,
            )
        }
    }
}

// Il link da mostrare: per i pubblici l'indirizzo, per i privati quello d'invito.
internal fun ManagedInfo.shownLink(): String? = username?.let { "https://t.me/$it" } ?: link

// Nome grande e una riga che dice cos'è.
@Composable
internal fun ManagedHead(title: String, subtitle: String) {
    Column(Modifier.padding(start = 8.dp, end = 12.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        NtnText(title, NtnTheme.type.title.copy(fontSize = 42.sp, lineHeight = 44.sp))
        NtnText(subtitle, NtnTheme.type.bodySmall, color = NtnTheme.colors.textSecondary)
    }
}

// La griglia del Meteo: a due a due, con 4dp di distanza.
@Composable
internal fun ManagedGrid(vararg cells: @Composable (Modifier) -> Unit) {
    Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        cells.toList().chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { pair.forEach { it(Modifier.weight(1f)) } }
        }
    }
}

// Le facce dei primi tre amministratori, una un po' sopra l'altra.
@Composable
private fun ColumnScope.AdminFaces(info: ManagedInfo) {
    Row(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp)) {
        info.admins.take(3).forEachIndexed { index, admin ->
            Box(
                Modifier
                    .offset(x = (-20 * index + 10 * (minOf(3, info.admins.size) - 1)).dp)
                    .border(2.dp, NtnTheme.colors.surface, CircleShape)
                    .padding(2.dp),
            ) { PhotoAvatar(admin.name.initial(), admin.photo, size = 44.dp) }
        }
    }
}

// Un quadrato di punti che ricorda un codice QR.
@Composable
private fun ColumnScope.LinkDots() {
    val on = NtnTheme.colors.text
    val off = NtnTheme.colors.raised
    Canvas(Modifier.align(Alignment.CenterHorizontally).size(82.dp)) {
        val step = size.width / 4.56f
        val radius = step * 0.28f
        for (k in 0 until 25) drawCircle(if ((k * 7 + k * k) % 3 != 0) on else off, radius, Offset(radius + (k % 5) * step, radius + (k / 5) * step))
    }
}

// Nome, foto e descrizione, di un gruppo, di un canale o di un bot.
@Composable
internal fun EditPage(
    title: String,
    name: String,
    description: String,
    photo: AvatarPhoto?,
    task: ManagedTask,
    nameMax: Int = NAME_MAX,
    descriptionMax: Int = DESCRIPTION_MAX,
    onBack: () -> Unit,
    save: suspend (name: String, description: String, photoPath: String?) -> Unit,
) {
    var newName by rememberSaveable { mutableStateOf(name) }
    var newDescription by rememberSaveable { mutableStateOf(description) }
    var picture by rememberSaveable { mutableStateOf<String?>(null) }
    val changed = newName.trim() != name || newDescription.trim() != description || picture != null
    ManagedPage(
        title, onBack, tr(if (task.busy) R.string.salvataggio else R.string.salva),
        onButton = {
            val path = picture
            task.run(tr(R.string.salvato_2), then = onBack) {
                save(newName.trim(), newDescription.trim(), path)
                path?.let { File(it).delete() }
            }
        },
        enabled = changed && newName.isNotBlank() && !task.busy && !LocalOffline.current,
        error = task.error,
    ) {
        item(key = "modulo") {
            NameForm(
                newName, { newName = it }, tr(R.string.nome), picture, { picture = it }, photo,
                newDescription, { newDescription = it }, tr(R.string.descrizione_facoltativa), nameMax, descriptionMax,
            )
        }
    }
}

// Privato o pubblico, e con che indirizzo: lo decide solo il proprietario.
@Composable
private fun AddressPage(telegram: TelegramEngine, info: ManagedInfo, task: ManagedTask, onMoved: (Long) -> Unit, onBack: () -> Unit) {
    var public by rememberSaveable { mutableStateOf(info.username != null) }
    var address by rememberSaveable { mutableStateOf(info.address) }
    var free by remember { mutableStateOf(false) }
    val changed = public != (info.username != null) || public && address != info.address
    ManagedPage(
        tr(R.string.chi_puo_trovarlo), onBack, tr(if (task.busy) R.string.salvataggio else R.string.salva),
        onButton = {
            var now = info.chatId
            task.run(tr(R.string.salvato_2), then = { if (now != info.chatId) onMoved(now) else onBack() }) {
                if (public) now = telegram.asSupergroup(info.chatId)
                try {
                    telegram.setAddress(now, if (public) address else "")
                } catch (e: TelegramException) {
                    // Il gruppo è già passato a supergruppo: si continua da quello.
                    if (now != info.chatId && task.shown) onMoved(now)
                    throw e
                }
            }
        },
        enabled = changed && free && !task.busy && !LocalOffline.current,
        error = task.error,
    ) {
        item(key = "indirizzo") {
            AddressForm(telegram, info.chatId, public, { public = it }, address, { address = it }, current = info.address, onFree = { free = it })
        }
    }
}

@Composable
internal fun LinkPage(
    info: ManagedInfo,
    // Gli altri link; null finché non si sanno.
    others: List<InviteLink>?,
    busy: Boolean,
    error: String?,
    onNew: () -> Unit,
    // "" = link nuovo.
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
) {
    val link = info.shownLink()
    val offline = LocalOffline.current
    ManagedPage(tr(R.string.link_d_invito), onBack, error = error) {
        if (link == null) {
            item(key = "crea") {
                NtnButton(tr(R.string.crea_il_link), onNew, enabled = !busy && !offline)
                ManagedNote(tr(R.string.link_da_creare_nota))
            }
            return@ManagedPage
        }
        item(key = "link") {
            LinkCard(link)
            ManagedNote(tr(if (info.username != null) R.string.link_pubblico_nota else R.string.link_privato_nota))
        }
        if (!info.canInvite) return@ManagedPage
        if (info.username == null) {
            item(key = "annulla") {
                Spacer(Modifier.height(24.dp))
                RevokeRow(link, tr(R.string.annulla_link_nota), 0, 0, !busy && !offline, onNew)
            }
        }
        if (others != null) {
            item(key = "altri") { ManagedLabel(tr(R.string.altri_link)) }
            itemsIndexed(others, key = { _, other -> other.link }) { index, other ->
                ManagedRow(other.shownTitle(), other.details(nowSeconds()), index, others.size, onClick = { onOpen(other.link) }) { ChevronIcon() }
            }
            item(key = "nuovo") { ManagedRow(tr(R.string.nuovo_link), tr(R.string.nuovo_link_nota), others.size, others.size, onClick = { onOpen("") }) { PlusIcon() } }
        }
    }
}

internal fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

internal fun shortToast(context: Context, text: String) = android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()

// Chi ha chiesto di entrare: si accetta o si rifiuta uno per uno. total è il numero che dà Telegram.
@Composable
private fun RequestsPage(telegram: TelegramEngine, chatId: Long, total: Int, scope: CoroutineScope, onBack: () -> Unit) {
    var list by remember { mutableStateOf<List<JoinRequest>?>(null) }
    var waiting by remember { mutableStateOf(emptySet<Long>()) }
    var error by remember { mutableStateOf<String?>(null) }
    val offline = LocalOffline.current
    // Ne arrivano fino a 100 alla volta: finita la lista, si chiedono le altre.
    LaunchedEffect(total, offline) {
        error = attemptManaged { list = telegram.joinRequests(chatId) }
    }
    RequestList(list, waiting, error, onBack) { person, accept ->
        if (offline) return@RequestList
        waiting = waiting + person.userId
        scope.launch {
            error = attemptManaged { telegram.answerJoinRequest(chatId, person.userId, accept) }
            if (error == null) list = list?.filter { it.userId != person.userId }
            waiting = waiting - person.userId
        }
    }
}

@Composable
internal fun RequestList(list: List<JoinRequest>?, waiting: Set<Long>, error: String?, onBack: () -> Unit, onAnswer: (JoinRequest, Boolean) -> Unit) {
    val colors = NtnTheme.colors
    ManagedPage(tr(if (list != null && list.isEmpty()) R.string.nessuna_richiesta else R.string.vogliono_entrare), onBack, error = error) {
        if (list == null) {
            if (error == null) item(key = "attesa") { ManagedNote(tr(R.string.caricamento)) }
            return@ManagedPage
        }
        if (list.isEmpty()) item(key = "vuoto") { ManagedNote(tr(R.string.nessuna_richiesta_nota)) }
        itemsIndexed(list, key = { _, person -> person.userId }) { index, person ->
            val name = person.name.ifBlank { tr(R.string.senza_nome) }
            val free = person.userId !in waiting
            ManagedRow(name, person.bio, index, list.lastIndex, person.photo, avatar = true) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RoundButton(tr(R.string.rifiuta_nome, name), { if (free) onAnswer(person, false) }, background = colors.raised) { CloseIcon() }
                    RoundButton(tr(R.string.accetta_nome, name), { if (free) onAnswer(person, true) }, background = if (free) colors.inverse else colors.raised) {
                        CheckIcon(read = false, color = if (free) colors.onInverse else colors.textSecondary, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}
