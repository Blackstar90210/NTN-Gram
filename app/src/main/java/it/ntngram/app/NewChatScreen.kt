package it.ntngram.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.NtnBoxField
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.named
import it.ntngram.app.tdlib.Contact
import it.ntngram.app.tdlib.Created
import it.ntngram.app.tdlib.ManagedKind
import it.ntngram.app.tdlib.TelegramEngine
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// Le persone scelte si ricordano anche ruotando lo schermo.
internal val IdsSaver = listSaver<List<Long>, Long>(save = { it }, restore = { it })

// Creare un gruppo (persone, poi nome e foto) o un canale (nome, foto e descrizione, poi privato o pubblico).
// appScope: la creazione finisce anche se intanto si esce dalla pagina.
@Composable
fun NewChatScreen(telegram: TelegramEngine, kind: ManagedKind, appScope: CoroutineScope, onDone: (Long) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val group = kind == ManagedKind.Group
    var step by rememberSaveable { mutableIntStateOf(0) }
    var chosen by rememberSaveable(stateSaver = IdsSaver) { mutableStateOf(emptyList<Long>()) }
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    var public by rememberSaveable { mutableStateOf(false) }
    var address by rememberSaveable { mutableStateOf("") }
    var free by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var contacts by remember { mutableStateOf<List<Contact>?>(null) }
    if (group) LaunchedEffect(Unit) { contacts = runCatching { telegram.contacts() }.getOrDefault(emptyList()) }
    val offline = LocalOffline.current

    // Se quando Telegram risponde si è già altrove, non si riporta indietro nessuno.
    val here = remember { booleanArrayOf(true) }
    DisposableEffect(Unit) { onDispose { here[0] = false } }

    fun create() {
        if (busy) return
        busy = true
        error = null
        val title = name.trim()
        val picture = photo
        val username = address.takeIf { public }
        appScope.launch {
            var created: Created? = null
            val problem = attemptManaged {
                created = if (group) telegram.createGroup(title, chosen, picture) else telegram.createChannel(title, description.trim(), picture, username)
            }
            val done = created
            if (done != null) {
                picture?.let { File(it).delete() }
                longToast(context.applicationContext, done.message(group))
                if (here[0]) onDone(done.chatId)
            } else {
                error = problem
            }
            busy = false
        }
    }

    fun back() {
        error = null
        if (step > 0) step-- else onBack()
    }
    BackHandler { back() }

    AnimatedContent(step, transitionSpec = { pageTransition(forward = targetState > initialState) }, label = "creazione") { shown ->
        when {
            group && shown == 0 -> PeoplePage(
                title = tr(R.string.chi_c_e_nel_gruppo),
                contacts = contacts,
                chosen = chosen,
                onChange = { chosen = it },
                button = if (chosen.isEmpty()) tr(R.string.avanti_dopo) else tr(R.string.avanti_n, chosen.size),
                onButton = { step = 1 },
                onBack = ::back,
            )
            shown == 0 -> ManagedPage(tr(R.string.nuovo_canale), ::back, tr(R.string.avanti), { step = 1 }, enabled = name.isNotBlank()) {
                item(key = "modulo") {
                    NameForm(
                        name, { name = it }, tr(R.string.nome_del_canale), photo, { photo = it },
                        description = description, onDescription = { description = it }, descriptionPlaceholder = tr(R.string.di_cosa_parla),
                    )
                }
                item(key = "nota") { ManagedNote(tr(R.string.in_un_canale_scrivono)) }
            }
            group -> ManagedPage(
                tr(R.string.come_si_chiama), ::back,
                tr(if (busy) R.string.creazione_in_corso else R.string.crea_il_gruppo), ::create,
                enabled = name.isNotBlank() && !busy && !offline, error = error,
            ) {
                item(key = "modulo") { NameForm(name, { name = it }, tr(R.string.nome_del_gruppo), photo, { photo = it }) }
                item(key = "nota") {
                    val names = contacts.orEmpty().filter { it.userId in chosen }.map { it.name.firstWord() }
                    val people = when (names.size) {
                        0 -> ""
                        1 -> tr(R.string.con_te_c_e, names.single())
                        else -> tr(R.string.con_te_ci_sono, joinNames(names, tr(R.string.e_tra)))
                    }
                    ManagedNote(people + tr(R.string.gruppo_nasce_privato))
                }
            }
            else -> ManagedPage(
                tr(R.string.chi_puo_trovarlo), ::back,
                tr(if (busy) R.string.creazione_in_corso else R.string.crea_il_canale), ::create,
                enabled = free && !busy && !offline, error = error,
            ) {
                item(key = "indirizzo") { AddressForm(telegram, 0L, public, { public = it }, address, { address = it }, current = "", onFree = { free = it }) }
            }
        }
    }
}

// "Gruppo creato.", più quello che non è riuscito.
private fun Created.message(group: Boolean): String = listOfNotNull(
    tr(if (group) R.string.gruppo_creato else R.string.canale_creato),
    if (notAdded == 1) tr(R.string.n1_non_aggiunto) else if (notAdded > 1) tr(R.string.n_non_aggiunti, notAdded) else null,
    if (photoFailed) tr(R.string.foto_non_caricata) else null,
    if (addressFailed) tr(R.string.indirizzo_non_impostato) else null,
).joinToString(" ")

internal fun String.firstWord(): String = trim().substringBefore(' ').ifEmpty { tr(R.string.senza_nome) }

// La scelta delle persone tra i contatti: ricerca, nomi scelti in alto, cerchi a destra.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PeoplePage(
    title: String,
    contacts: List<Contact>?,
    chosen: List<Long>,
    onChange: (List<Long>) -> Unit,
    button: String,
    onButton: () -> Unit,
    onBack: () -> Unit,
    enabled: Boolean = true,
    error: String? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val found = contacts.orEmpty().filter { it.name.contains(query.trim(), ignoreCase = true) }
    fun toggle(id: Long) = onChange(if (id in chosen) chosen - id else chosen + id)
    ManagedPage(title, onBack, button, onButton, enabled, error) {
        item(key = "cerca") {
            Column {
                NtnBoxField(query, { query = it }, tr(R.string.cerca_nei_contatti), capitalize = false)
                if (chosen.isNotEmpty()) {
                    FlowRow(
                        Modifier.padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        chosen.forEach { id ->
                            val name = contacts.orEmpty().firstOrNull { it.userId == id }?.name.orEmpty()
                            Box(
                                Modifier
                                    .height(ChipHeight)
                                    .clip(ChipShape)
                                    .background(NtnTheme.colors.raised)
                                    .clickable(role = Role.Button) { toggle(id) }
                                    .named(tr(R.string.togli_nome, name))
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                NtnText("${name.firstWord()} ×", NtnTheme.type.bodySmall, maxLines = 1)
                            }
                        }
                    }
                }
                ManagedLabel(tr(R.string.contatti_sezione))
            }
        }
        contactRows(contacts, found, chosen, ::toggle)
    }
}

private fun LazyListScope.contactRows(all: List<Contact>?, found: List<Contact>, chosen: List<Long>, onToggle: (Long) -> Unit) {
    if (found.isEmpty()) {
        item(key = "vuoto") {
            ManagedNote(
                when {
                    all == null -> tr(R.string.caricamento_dei_contatti)
                    all.isEmpty() -> tr(R.string.nessun_contatto)
                    else -> tr(R.string.nessun_contatto_trovato)
                },
            )
        }
    }
    itemsIndexed(found, key = { _, contact -> contact.userId }) { index, contact ->
        ManagedRow(
            contact.name.ifBlank { tr(R.string.senza_nome) }, null, index, found.lastIndex, contact.photo, avatar = true,
            role = Role.Checkbox, onClick = { onToggle(contact.userId) },
        ) { CheckCircle(contact.userId in chosen) }
    }
}
