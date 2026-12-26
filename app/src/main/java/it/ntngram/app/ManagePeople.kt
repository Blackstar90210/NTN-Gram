package it.ntngram.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.ChevronIcon
import it.ntngram.app.designsystem.DialogButton
import it.ntngram.app.designsystem.MoreIcon
import it.ntngram.app.designsystem.NtnBoxField
import it.ntngram.app.designsystem.NtnDialog
import it.ntngram.app.designsystem.NtnSwitch
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.AdminRight
import it.ntngram.app.tdlib.Contact
import it.ntngram.app.tdlib.ManagedInfo
import it.ntngram.app.tdlib.ManagedKind
import it.ntngram.app.tdlib.Member
import it.ntngram.app.tdlib.MemberPermission
import it.ntngram.app.tdlib.MemberRole
import it.ntngram.app.tdlib.PersonRights
import it.ntngram.app.tdlib.TelegramEngine
import it.ntngram.app.tdlib.adminRightsFor
import kotlinx.coroutines.delay
import it.ntngram.app.tdlib.TelegramException

private val ManagedInfo.channel get() = kind == ManagedKind.Channel

// Iscritti o membri: un tocco su una persona per nominarla amministratore o toglierla.
@Composable
internal fun MembersPage(telegram: TelegramEngine, info: ManagedInfo, task: ManagedTask, onAdd: () -> Unit, onRights: (Member) -> Unit, onBack: () -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var people by remember { mutableStateOf<List<Member>?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    val offline = LocalOffline.current
    LaunchedEffect(search, info, task.busy, offline) {
        if (task.busy) return@LaunchedEffect
        // Una richiesta quando si smette di scrivere, non a ogni lettera.
        if (search.isNotBlank()) delay(300)
        failed = attemptManaged { people = telegram.managedPeople(info.chatId, search) }
    }
    MembersList(
        info, people, search, { search = it }, task.error ?: failed, onAdd, onRights,
        onRemove = { person ->
            if (!offline) task.run(tr(if (info.channel) R.string.tolto_dal_canale else R.string.tolto_dal_gruppo, person.shownName())) {
                telegram.removePerson(info.chatId, person.userId)
            }
        },
        onBack,
    )
}

@Composable
internal fun MembersList(
    info: ManagedInfo,
    people: List<Member>?,
    search: String,
    onSearch: (String) -> Unit,
    error: String?,
    onAdd: () -> Unit,
    onRights: (Member) -> Unit,
    onRemove: (Member) -> Unit,
    onBack: () -> Unit,
) {
    var chosen by remember { mutableStateOf<Member?>(null) }
    ManagedPage(
        tr(if (info.channel) R.string.iscritti_titolo else R.string.membri_titolo), onBack,
        button = if (info.canInvite) tr(R.string.aggiungi_persone) else null, onButton = onAdd, error = error,
    ) {
        item(key = "cerca") {
            Column {
                NtnBoxField(search, onSearch, tr(R.string.cerca), capitalize = false)
                ManagedLabel(tr(R.string.n_in_tutto, info.people))
            }
        }
        if (people == null) {
            if (error == null) item(key = "attesa") { ManagedNote(tr(R.string.caricamento)) }
            return@ManagedPage
        }
        if (people.isEmpty()) item(key = "vuoto") { ManagedNote(tr(R.string.nessuno_con_questo_nome)) }
        itemsIndexed(people, key = { _, person -> person.userId }) { index, person ->
            val active = person.actions(info).isNotEmpty()
            ManagedRow(
                person.shownName(), person.roleText(info), index, people.lastIndex, person.photo, avatar = true,
                onClick = if (active) ({ chosen = person }) else null,
                trailing = if (active) ({ MoreIcon() }) else null,
            )
        }
        // Telegram ne dà 200 alla volta: le altre si trovano cercando il nome.
        if (search.isBlank() && people.size >= 200) item(key = "altre") { ManagedNote(tr(R.string.le_altre_cercale)) }
    }
    chosen?.let { person ->
        val actions = person.actions(info)
        NtnDialog(
            title = person.shownName(),
            text = person.roleText(info) ?: tr(if (info.channel) R.string.iscritto else R.string.membro).capitalized(),
            buttons = buildList {
                if (PersonAction.Rights in actions) {
                    add(DialogButton(tr(if (person.role == MemberRole.Admin) R.string.cosa_puo_fare else R.string.rendi_amministratore)) { onRights(person) })
                }
                if (PersonAction.Remove in actions) {
                    add(DialogButton(tr(if (info.channel) R.string.rimuovi_dal_canale else R.string.rimuovi_dal_gruppo), destructive = true) { onRemove(person) })
                }
                add(DialogButton(tr(R.string.annulla)) {})
            },
            onDismiss = { chosen = null },
        )
    }
}

internal enum class PersonAction { Rights, Remove }

// Cosa si può fare con una persona: niente con sé stessi e con il proprietario; un amministratore lo toglie solo il proprietario.
internal fun Member.actions(info: ManagedInfo): Set<PersonAction> = buildSet {
    if (userId == info.me || role == MemberRole.Owner) return@buildSet
    if (info.canPromote) add(PersonAction.Rights)
    if (info.owner || info.canBan && role == MemberRole.Member) add(PersonAction.Remove)
}

private fun Member.shownName() = name.ifBlank { tr(R.string.senza_nome) }

private fun String.capitalized() = replaceFirstChar { it.uppercase() }

private fun Member.roleText(info: ManagedInfo): String? {
    val you = userId == info.me
    return when {
        role == MemberRole.Owner && you -> tr(R.string.tu_proprietario)
        role == MemberRole.Owner -> tr(R.string.proprietario).capitalized()
        you -> tr(R.string.tu)
        role == MemberRole.Admin -> tr(R.string.amministratore).capitalized()
        else -> null
    }
}

// Si scelgono dai propri contatti, come quando si crea un gruppo.
@Composable
internal fun AddPeoplePage(telegram: TelegramEngine, info: ManagedInfo, task: ManagedTask, onDone: (notAdded: Int) -> Unit, onBack: () -> Unit) {
    var chosen by rememberSaveable(stateSaver = IdsSaver) { mutableStateOf(emptyList<Long>()) }
    var contacts by remember { mutableStateOf<List<Contact>?>(null) }
    LaunchedEffect(Unit) {
        // Chi c'è già non serve proporlo. Se l'elenco non si legge restano tutti: Telegram ignora chi è già dentro.
        val inside = runCatching { telegram.managedPeople(info.chatId, "") }.getOrDefault(emptyList()).map { it.userId }.toSet()
        contacts = runCatching { telegram.contacts() }.getOrDefault(emptyList()).filter { it.userId !in inside }
    }
    PeoplePage(
        tr(R.string.aggiungi_persone), contacts, chosen, { chosen = it },
        button = when {
            task.busy -> tr(R.string.salvataggio)
            chosen.isEmpty() -> tr(R.string.aggiungi)
            else -> tr(R.string.aggiungi_n, chosen.size)
        },
        onButton = {
            var notAdded = 0
            task.run(then = { onDone(notAdded) }) { notAdded = telegram.addPeople(info.chatId, chosen) }
        },
        onBack = onBack,
        enabled = chosen.isNotEmpty() && !task.busy && !LocalOffline.current,
        error = task.error,
    )
}

@Composable
internal fun AdminsPage(info: ManagedInfo, onRights: (Member) -> Unit, onAdd: () -> Unit, onBack: () -> Unit) {
    ManagedPage(tr(R.string.amministratori), onBack, button = if (info.canPromote) tr(R.string.aggiungi_un_amministratore) else null, onButton = onAdd) {
        itemsIndexed(info.admins, key = { _, admin -> admin.userId }) { index, admin ->
            val active = PersonAction.Rights in admin.actions(info)
            ManagedRow(
                admin.shownName(), if (active) tr(R.string.tocca_cosa_puo_fare) else admin.roleText(info), index, info.admins.lastIndex, admin.photo, avatar = true,
                onClick = if (active) ({ onRights(admin) }) else null,
                trailing = if (active) ({ ChevronIcon() }) else null,
            )
        }
    }
}

// Cosa può fare un amministratore, nuovo o già nominato. Si concede solo quello che si può fare in prima persona.
@Composable
internal fun RightsPage(telegram: TelegramEngine, info: ManagedInfo, userId: Long, name: String, task: ManagedTask, onMoved: (Long) -> Unit, onBack: () -> Unit) {
    var person by remember { mutableStateOf<PersonRights?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    val offline = LocalOffline.current
    LaunchedEffect(offline) {
        if (person == null) failed = attemptManaged { person = telegram.personRights(info.chatId, userId) }
    }
    val shown = adminRightsFor(info.kind).filter { info.owner || it in info.rights }
    var now by remember { mutableStateOf(info.chatId) }
    RightsForm(
        name, shown, info.channel, person, task.busy, task.error ?: failed,
        onSave = { rights ->
            task.run(tr(R.string.salvato_2), then = { if (now != info.chatId) onMoved(now) else onBack() }) {
                try {
                    telegram.saveAdmin(info.chatId, userId, rights, shown) { now = it }
                } catch (e: TelegramException) {
                    // Il gruppo è già passato a supergruppo: si continua da quello.
                    if (now != info.chatId && task.shown) onMoved(now)
                    throw e
                }
            }
        },
        onRemove = { task.run(tr(R.string.non_piu_amministratore, name), then = onBack) { telegram.removeAdmin(info.chatId, userId) } },
        onBack,
    )
}

@Composable
internal fun RightsForm(
    name: String,
    shown: List<AdminRight>,
    channel: Boolean,
    person: PersonRights?,
    busy: Boolean,
    error: String?,
    onSave: (Set<AdminRight>) -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit,
) {
    var chosen by remember(person) { mutableStateOf(person?.rights.orEmpty()) }
    val free = person?.editable == true && !busy && !LocalOffline.current
    ManagedPage(
        name, onBack, tr(if (busy) R.string.salvataggio else R.string.salva), { onSave(chosen) },
        enabled = free && (!person.admin || chosen != person.rights), error = error,
    ) {
        if (person == null) {
            if (error == null) item(key = "attesa") { ManagedNote(tr(R.string.caricamento)) }
            return@ManagedPage
        }
        item(key = "titoletto") { ManagedLabel(tr(R.string.cosa_puo_fare)) }
        itemsIndexed(shown, key = { _, right -> right.name }) { index, right ->
            val on = right in chosen
            ManagedRow(
                tr(if (channel && right == AdminRight.Invite) R.string.diritto_iscritti else right.label), null, index, shown.lastIndex, role = Role.Switch,
                onClick = if (free) ({ chosen = if (on) chosen - right else chosen + right }) else null,
            ) { NtnSwitch(on) }
        }
        if (!person.editable) item(key = "altri") { ManagedNote(tr(R.string.nominato_da_altri)) }
        if (person.admin && person.editable) item(key = "togli") {
            Column {
                Spacer(Modifier.height(24.dp))
                ManagedRow(tr(R.string.togli_da_amministratore), null, 0, 0, color = NtnTheme.colors.danger, onClick = if (free) onRemove else null)
            }
        }
    }
}

private val AdminRight.label
    get() = when (this) {
        AdminRight.Post -> R.string.diritto_pubblicare
        AdminRight.Edit -> R.string.diritto_modificare
        AdminRight.Delete -> R.string.diritto_eliminare
        AdminRight.Ban -> R.string.diritto_bloccare
        AdminRight.Info -> R.string.diritto_dati
        AdminRight.Invite -> R.string.diritto_invitare
        AdminRight.Pin -> R.string.fissare_messaggi
        AdminRight.Promote -> R.string.diritto_nominare
    }

// Nei gruppi pubblici Telegram non lascia ai membri fissare messaggi e cambiare nome e foto.
internal fun ManagedInfo.shownPermissions(): List<MemberPermission> =
    if (username == null) MemberPermission.entries else MemberPermission.entries - MemberPermission.Pin - MemberPermission.Info

@Composable
internal fun PermissionsPage(info: ManagedInfo, busy: Boolean, error: String?, onSave: (Set<MemberPermission>) -> Unit, onBack: () -> Unit) {
    var chosen by remember { mutableStateOf(info.permissions) }
    val shown = info.shownPermissions()
    ManagedPage(
        tr(R.string.cosa_possono_fare), onBack, tr(if (busy) R.string.salvataggio else R.string.salva), { onSave(chosen) },
        enabled = chosen != info.permissions && !busy && !LocalOffline.current, error = error,
    ) {
        itemsIndexed(shown, key = { _, permission -> permission.name }) { index, permission ->
            val on = permission in chosen
            ManagedRow(
                tr(permission.label), null, index, shown.lastIndex, role = Role.Switch,
                onClick = { chosen = if (on) chosen - permission else chosen + permission },
            ) { NtnSwitch(on) }
        }
        item(key = "nota") { ManagedNote(tr(R.string.vale_per_tutti)) }
    }
}

private val MemberPermission.label
    get() = when (this) {
        MemberPermission.Write -> R.string.permesso_scrivere
        MemberPermission.Media -> R.string.permesso_foto
        MemberPermission.Files -> R.string.permesso_file
        MemberPermission.Pin -> R.string.fissare_messaggi
        MemberPermission.Invite -> R.string.permesso_aggiungere
        MemberPermission.Info -> R.string.permesso_dati
    }

// Chi è stato tolto da un gruppo o da un canale: finché è qui non può rientrare.
@Composable
internal fun BlockedPage(telegram: TelegramEngine, info: ManagedInfo, task: ManagedTask, onBack: () -> Unit) {
    var people by remember { mutableStateOf<List<Member>?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    val offline = LocalOffline.current
    LaunchedEffect(info, task.busy, offline) {
        if (!task.busy) failed = attemptManaged { people = telegram.blockedPeople(info.chatId) }
    }
    BlockedList(info, people, task.error ?: failed, onBack) { person ->
        if (!offline) task.run(tr(R.string.puo_rientrare, person.shownName())) { telegram.unblockPerson(info.chatId, person.userId) }
    }
}

@Composable
internal fun BlockedList(info: ManagedInfo, people: List<Member>?, error: String?, onBack: () -> Unit, onUnblock: (Member) -> Unit) {
    var chosen by remember { mutableStateOf<Member?>(null) }
    ManagedPage(tr(R.string.persone_bloccate), onBack, error = error) {
        if (people == null) {
            if (error == null) item(key = "attesa") { ManagedNote(tr(R.string.caricamento)) }
            return@ManagedPage
        }
        itemsIndexed(people, key = { _, person -> person.userId }) { index, person ->
            ManagedRow(person.shownName(), null, index, people.lastIndex, person.photo, avatar = true, onClick = { chosen = person }) { MoreIcon() }
        }
        item(key = "nota") {
            ManagedNote(tr(if (people.isEmpty()) R.string.nessun_bloccato else if (info.channel) R.string.bloccati_nota_canale else R.string.bloccati_nota_gruppo))
        }
    }
    chosen?.let { person ->
        NtnDialog(
            title = person.shownName(),
            text = tr(R.string.togli_il_blocco_nota),
            buttons = listOf(DialogButton(tr(R.string.togli_il_blocco)) { onUnblock(person) }, DialogButton(tr(R.string.annulla)) {}),
            onDismiss = { chosen = null },
        )
    }
}

// Eliminare o uscire: sempre con una conferma.
@Composable
internal fun EndDialog(info: ManagedInfo, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val people = when {
        info.channel && info.people == 1 -> "1 " + tr(R.string.iscritto)
        info.channel -> "${info.people} " + tr(R.string.iscritti)
        info.people == 1 -> "1 " + tr(R.string.membro)
        else -> "${info.people} " + tr(R.string.membri_2)
    }
    NtnDialog(
        title = tr(if (info.owner) R.string.eliminare_nome else R.string.uscire_da_nome, info.title),
        text = when {
            info.owner -> tr(if (info.channel) R.string.elimina_canale_testo else R.string.elimina_gruppo_testo, people)
            else -> tr(if (info.channel) R.string.esci_canale_testo else R.string.esci_gruppo_testo)
        },
        buttons = listOf(
            DialogButton(tr(if (info.owner) R.string.elimina_per_tutti else R.string.esci), destructive = true, onClick = onConfirm),
            DialogButton(tr(R.string.annulla)) {},
        ),
        onDismiss = onDismiss,
    )
}
