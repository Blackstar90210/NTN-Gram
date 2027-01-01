package it.ntngram.app

import androidx.compose.runtime.key
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.ActionRow
import it.ntngram.app.designsystem.GroupedRows
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.ChevronIcon
import it.ntngram.app.designsystem.ChoiceRows
import it.ntngram.app.designsystem.DialogButton
import it.ntngram.app.designsystem.LinkRow
import it.ntngram.app.designsystem.LinkRows
import java.io.File
import android.text.format.Formatter
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import it.ntngram.app.tdlib.Connection
import it.ntngram.app.designsystem.DetailRows
import it.ntngram.app.designsystem.DetailRow
import it.ntngram.app.designsystem.NtnButton
import it.ntngram.app.designsystem.NtnDialog
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTextField
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.designsystem.SwitchRow
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.tdlib.ActiveSession
import it.ntngram.app.tdlib.ChatKind
import it.ntngram.app.tdlib.DatabaseKeys
import it.ntngram.app.tdlib.DownloadLevel
import it.ntngram.app.tdlib.DownloadNetwork
import it.ntngram.app.tdlib.StorageKind
import it.ntngram.app.tdlib.StorageUsage
import it.ntngram.app.tdlib.TelegramException
import it.ntngram.app.tdlib.BlockedSender
import it.ntngram.app.tdlib.Privacy
import it.ntngram.app.tdlib.PrivacyItem
import it.ntngram.app.tdlib.PrivacyLevel
import it.ntngram.app.tdlib.PushStatus
import it.ntngram.app.tdlib.Profile
import it.ntngram.app.tdlib.TelegramEngine
import it.ntngram.app.tdlib.TelegramStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class SettingsPage { Main, Profile, Privacy, Blocked, Language, Sessions, Notifications, Theme, Glyph, Voices, Transcription, Links, Shortcuts, Forwarding, Data, Maintenance, About, AboutApp, AboutPrivacy, AboutLicenses, AboutFeedback }

// Le impostazioni, come quelle di Essential Space: titolo serif, scheda del
// profilo, gruppi di righe. Il gesto indietro risale di una pagina alla volta.
@Composable
fun SettingsScreen(
    telegram: TelegramEngine,
    status: TelegramStatus,
    theme: ThemeSetting,
    notifications: NotificationsSetting,
    onChannel: () -> Unit,
    onBack: () -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(SettingsPage.Main) }
    var privacyItem by rememberSaveable { mutableStateOf<PrivacyItem?>(null) }
    // Le voci di privacy restano caricate tra l'elenco e la pagina di una voce.
    val privacy = remember { mutableStateMapOf<PrivacyItem, Privacy>() }
    val themeChoice by theme.choice.collectAsState()
    val notificationsOn by notifications.enabled.collectAsState()
    val item = privacyItem

    fun goBack() {
        if (item != null) {
            privacyItem = null
        } else if (page in AboutSubpages) {
            page = SettingsPage.About
        } else if (page == SettingsPage.Transcription) {
            page = SettingsPage.Voices
        } else if (page != SettingsPage.Main) {
            page = SettingsPage.Main
        } else {
            onBack()
        }
    }
    BackHandler { goBack() }

    val place = SettingsPlace(page, item)
    val pages = rememberSaveableStateHolder()
    AnimatedContent(
        place,
        transitionSpec = { pageTransition(forward = targetState.depth >= initialState.depth) },
        label = "impostazioni",
    ) { shown ->
        val content: @Composable () -> Unit = { SettingsContent(shown, telegram, status, theme, notifications, themeChoice, notificationsOn, privacy, onPrivacyItem = { privacyItem = it }, onPage = { page = it }, onChannel = onChannel, onBack = ::goBack) }
        // Le pagine con altre pagine sotto ricordano a che punto erano.
        if (shown.depth < 2) pages.SaveableStateProvider(shown.page.name, content) else content()
    }
}

// Le pagine a cui si arriva da Informazioni.
private val AboutSubpages = setOf(SettingsPage.AboutApp, SettingsPage.AboutPrivacy, SettingsPage.AboutLicenses, SettingsPage.AboutFeedback, SettingsPage.Maintenance)

// Quale pagina delle impostazioni è aperta; depth dice quanto si è scesi, per il verso dell'animazione.
private data class SettingsPlace(val page: SettingsPage, val item: PrivacyItem?) {
    val depth: Int
        get() = when {
            item != null -> 2
            page == SettingsPage.Main -> 0
            page in AboutSubpages || page == SettingsPage.Blocked || page == SettingsPage.Transcription -> 2
            else -> 1
        }
}

@Composable
private fun SettingsContent(
    place: SettingsPlace,
    telegram: TelegramEngine,
    status: TelegramStatus,
    theme: ThemeSetting,
    notifications: NotificationsSetting,
    themeChoice: ThemeChoice,
    notificationsOn: Boolean,
    privacy: androidx.compose.runtime.snapshots.SnapshotStateMap<PrivacyItem, Privacy>,
    onPrivacyItem: (PrivacyItem) -> Unit,
    onPage: (SettingsPage) -> Unit,
    onChannel: () -> Unit,
    onBack: () -> Unit,
) {
    val page = place.page
    val item = place.item
    when {
        item != null -> PrivacyItemPage(telegram, item, privacy, onBack = onBack)
        page == SettingsPage.Profile -> ProfilePage(telegram, onBack = onBack)
        page == SettingsPage.Privacy -> PrivacyPage(telegram, privacy, onOpen = onPrivacyItem, onBlocked = { onPage(SettingsPage.Blocked) }, onBack = onBack)
        page == SettingsPage.Blocked -> BlockedPage(telegram, onBack = { onPage(SettingsPage.Privacy) })
        page == SettingsPage.Sessions -> SessionsPage(telegram, onBack = onBack)
        page == SettingsPage.Notifications -> NotificationsPage(telegram, notifications, onBack = onBack)
        page == SettingsPage.Language -> LanguagePage(onBack = onBack)
        page == SettingsPage.Theme -> ThemePage(themeChoice, onSelect = theme::set, onBack = onBack)
        page == SettingsPage.Glyph -> GlyphPage(telegram, onBack = onBack)
        page == SettingsPage.Voices -> VoicesPage(onOpen = onPage, onBack = onBack)
        page == SettingsPage.Transcription -> TranscriptionPage(onBack = onBack)
        page == SettingsPage.Links -> LinksPage(onBack = onBack)
        page == SettingsPage.Shortcuts -> ShortcutsPage(onBack = onBack)
        page == SettingsPage.Forwarding -> ForwardingPage(onBack = onBack)
        page == SettingsPage.Data -> DataPage(telegram, onBack = onBack)
        page == SettingsPage.About -> AboutPage(onOpen = onPage, onChannel = onChannel, onManutenzione = { onPage(SettingsPage.Maintenance) }, onBack = onBack)
        page == SettingsPage.AboutApp -> AboutAppPage(onBack = onBack)
        page == SettingsPage.AboutPrivacy -> AboutPrivacyPage(onBack = onBack)
        page == SettingsPage.AboutLicenses -> AboutLicensesPage(onBack = onBack)
        page == SettingsPage.AboutFeedback -> FeedbackPage(onBack = onBack)
        page == SettingsPage.Maintenance -> MaintenancePage(telegram, status, onBack = onBack)
        else -> MainPage(telegram, status, themeChoice, notificationsOn, onOpen = onPage, onBack = onBack)
    }
}

// Freccia indietro in alto, titolo serif e contenuto che scorre.
@Composable
internal fun SettingsLayout(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(NtnTheme.colors.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState()),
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
        Column(Modifier.padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(16.dp))
            NtnText(title, NtnTheme.type.title, Modifier.padding(start = 16.dp))
            content()
            Spacer(Modifier.height(32.dp))
        }
    }
}

// Testo d'aiuto grigio sotto un gruppo di righe.
@Composable
internal fun Hint(text: String, color: Color = NtnTheme.colors.textSecondary) {
    NtnText(text, NtnTheme.type.bodySmall, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), color = color)
}

@Composable
private fun MainPage(
    telegram: TelegramEngine,
    status: TelegramStatus,
    themeChoice: ThemeChoice,
    notificationsOn: Boolean,
    onOpen: (SettingsPage) -> Unit,
    onBack: () -> Unit,
) {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    val account = status.account
    val scope = rememberCoroutineScope()
    var confirmLogOut by remember { mutableStateOf(false) }
    val app = LocalContext.current.applicationContext as NtnGramApp
    var logOutError by remember { mutableStateOf<String?>(null) }
    val forwardTop by app.forwarding.top.collectAsState()
    val slots by app.accounts.shown.collectAsState()
    val active by app.accounts.active.collectAsState()
    val others = slots.filter { it != active }

    SettingsLayout(tr(R.string.impostazioni), onBack) {
        Spacer(Modifier.height(24.dp))
        if (account != null) {
            val room = slots.size < MAX_ACCOUNTS
            val lastRow = others.size + if (room) 1 else 0
            // Scheda del profilo: tocca per modificarlo.
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(groupShape(0, lastRow))
                    .background(colors.surface)
                    .clickable(role = Role.Button) { onOpen(SettingsPage.Profile) }
                    .padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PhotoAvatar(account.firstName.initial(), account.photo, size = 56.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    NtnText(
                        listOf(account.firstName, account.lastName).filter { it.isNotBlank() }.joinToString(" "),
                        type.body.copy(fontSize = 20.sp, lineHeight = 26.sp),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    NtnText(
                        listOfNotNull(account.username?.let { "@$it" }, "+${account.phoneNumber}").joinToString(" · "),
                        type.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(4.dp))
                ChevronIcon()
            }
            // Sotto, gli altri account: un tocco ci passa.
            others.forEachIndexed { index, other ->
                key(other.number) {
                    Spacer(Modifier.height(2.dp))
                    AccountRow(other, current = false, Modifier.clip(groupShape(index + 1, lastRow)).background(colors.surface)) { app.accounts.switchTo(other) }
                }
            }
            if (room) {
                Spacer(Modifier.height(2.dp))
                AddAccountRow(Modifier.clip(groupShape(lastRow, lastRow)).background(colors.surface), app.accounts::add)
            }
        }

        // Il filo delle voci: chi sei, le tue chat, come si vedono, come lavora il telefono, l'app stessa.
        SectionLabel("Account")
        LinkRows(
            listOf(
                LinkRow(tr(R.string.privacy)) { onOpen(SettingsPage.Privacy) },
                LinkRow(tr(R.string.sessioni_attive)) { onOpen(SettingsPage.Sessions) },
            ),
        )

        SectionLabel("Chat")
        LinkRows(
            listOf(
                LinkRow(tr(R.string.notifiche), notificationsSummary(telegram, notificationsOn)) { onOpen(SettingsPage.Notifications) },
                LinkRow(tr(R.string.vocali)) { onOpen(SettingsPage.Voices) },
                LinkRow(tr(R.string.inoltro), forwardTopLabel(forwardTop)) { onOpen(SettingsPage.Forwarding) },
            ),
        )

        SectionLabel(tr(R.string.aspetto))
        // Glyph Matrix solo sui telefoni con la matrice sul retro.
        val glyphRows = if (glyphMatrixSupported) 1 else 0
        LinkRows(
            listOf(
                LinkRow(tr(R.string.tema), themeChoice.label) { onOpen(SettingsPage.Theme) },
                LinkRow(tr(R.string.lingua_dell_app), AppLanguage.label(AppLanguage.current(LocalContext.current))) { onOpen(SettingsPage.Language) },
            ),
            after = 1 + glyphRows,
        )
        val showPhotos by app.avatars.photos.collectAsState()
        Spacer(Modifier.height(2.dp))
        SwitchRow(
            tr(R.string.foto_di_profilo),
            showPhotos,
            onCheckedChange = app.avatars::set,
            shape = groupShape(2, 2 + glyphRows),
            subtitle = tr(R.string.foto_se_spento),
        )
        if (glyphMatrixSupported) {
            val glyphSeconds by app.glyph.seconds.collectAsState()
            Spacer(Modifier.height(2.dp))
            LinkRows(listOf(LinkRow("Glyph Matrix", glyphDurationLabel(glyphSeconds)) { onOpen(SettingsPage.Glyph) }), before = 3)
        }

        SectionLabel(tr(R.string.telefono))
        val saverOn by app.saver.on.collectAsState()
        SwitchRow(
            tr(R.string.risparmio_batteria),
            saverOn,
            onCheckedChange = app.saver::set,
            subtitle = if (saverOn) tr(R.string.acceso) else tr(R.string.spento),
        )
        if (saverOn) SaverNotice() else Hint(tr(R.string.risparmio_cosa_fa))
        Spacer(Modifier.height(16.dp))
        LinkRows(
            listOf(
                LinkRow(tr(R.string.dati_e_memoria)) { onOpen(SettingsPage.Data) },
                LinkRow(tr(R.string.scorciatoie)) { onOpen(SettingsPage.Shortcuts) },
                LinkRow(tr(R.string.link_di_telegram)) { onOpen(SettingsPage.Links) },
            ),
        )

        SectionLabel("NTN-Gram")
        // Riaccendendola, la guida riparte subito sopra la lista delle chat.
        val guideOn by app.guide.on.collectAsState()
        SwitchRow(
            tr(R.string.guida_alle_funzioni),
            guideOn,
            onCheckedChange = { if (it) app.guide.startAgain() else app.guide.set(false) },
            shape = groupShape(0, 1),
            subtitle = tr(R.string.guida_quando_compare),
        )
        Spacer(Modifier.height(2.dp))
        LinkRows(listOf(LinkRow(tr(R.string.informazioni)) { onOpen(SettingsPage.About) }), before = 1)

        Spacer(Modifier.height(24.dp))
        ActionRow(if (others.isEmpty()) tr(R.string.esci_dall_account) else tr(R.string.esci_da, account?.fullName().orEmpty()), onClick = { confirmLogOut = true }, color = NtnTheme.colors.danger)
        logOutError?.let { Hint(it, NtnTheme.colors.danger) }
    }
    if (confirmLogOut) {
        NtnDialog(
            title = if (others.isEmpty()) tr(R.string.uscire_e_cancellare_tutto) else tr(R.string.uscire_da, account?.fullName().orEmpty()),
            text = if (others.isEmpty()) {
                tr(R.string.dal_telefono_si_cancellano_messaggi)
            } else {
                val names = others.mapNotNull { it.telegram.status.value.account?.fullName() }.joinToString(", ")
                tr(R.string.uscire_da_testo) + if (names.isEmpty()) "" else "\n\n" + tr(if (others.size == 1) R.string.resta_collegato else R.string.restano_collegati, names)
            },
            buttons = listOf(
                DialogButton(tr(R.string.esci_e_cancella), destructive = true) {
                    scope.launch { logOutError = attempt { telegram.logOut() } }
                },
                DialogButton(tr(R.string.annulla)) {},
            ),
            onDismiss = { confirmLogOut = false },
        )
    }
}

private const val BIO_MAX = 70

@Composable
private fun ProfilePage(telegram: TelegramEngine, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var original by remember { mutableStateOf<Profile?>(null) }
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        error = attempt {
            val profile = telegram.loadProfile()
            original = profile
            firstName = profile.firstName
            lastName = profile.lastName
            username = profile.username
            bio = profile.bio
        }
    }

    SettingsLayout(tr(R.string.profilo), onBack) {
        val old = original
        if (old == null) {
            Spacer(Modifier.height(24.dp))
            Hint(error ?: tr(R.string.caricamento), if (error != null) NtnTheme.colors.danger else NtnTheme.colors.textSecondary)
            return@SettingsLayout
        }
        val edited = Profile(firstName.trim(), lastName.trim(), username.trim(), bio.trim())

        SectionLabel(tr(R.string.nome))
        NtnTextField(firstName, { firstName = it; saved = false }, tr(R.string.nome))
        Spacer(Modifier.height(8.dp))
        NtnTextField(lastName, { lastName = it; saved = false }, tr(R.string.cognome_facoltativo))

        SectionLabel("Username")
        NtnTextField(username, { username = it.removePrefix("@").trim(); saved = false }, tr(R.string.nessuno))
        Hint(tr(R.string.con_l_username_gli_altri))

        SectionLabel("Bio")
        NtnTextField(
            bio,
            {
                // Una bio più lunga, scritta da un'altra app, si può solo accorciare.
                if (it.length <= BIO_MAX || it.length < bio.length) bio = it
                saved = false
            },
            tr(R.string.qualche_parola_su_di_te),
        )
        Hint(tr(R.string.restano_caratteri_chi_apre_il, (BIO_MAX - bio.length).coerceAtLeast(0)))

        Spacer(Modifier.height(24.dp))
        NtnButton(
            if (saving) tr(R.string.salvataggio) else tr(R.string.salva),
            onClick = {
                saving = true
                scope.launch {
                    error = attempt { telegram.saveProfile(old, edited) }
                    if (error == null) {
                        original = edited
                        saved = true
                    } else {
                        // Una parte potrebbe essere stata salvata: si riparte da quello che ha Telegram.
                        attempt { original = telegram.loadProfile() }
                    }
                    saving = false
                }
            },
            enabled = edited != old && edited.firstName.isNotEmpty() && !saving,
        )
        when {
            error != null -> Hint(error ?: "", NtnTheme.colors.danger)
            saved -> Hint(tr(R.string.salvato_2))
        }
    }
}

private val PrivacyItem.title: String
    get() = when (this) {
        PrivacyItem.PhoneNumber -> tr(R.string.numero_di_telefono)
        PrivacyItem.LastSeen -> tr(R.string.ultimo_accesso)
        PrivacyItem.ProfilePhoto -> tr(R.string.foto_profilo)
        PrivacyItem.Bio -> "Bio"
        PrivacyItem.Forwards -> tr(R.string.messaggi_inoltrati)
        PrivacyItem.Calls -> tr(R.string.chiamate)
        PrivacyItem.ChatInvites -> tr(R.string.gruppi_e_canali)
    }

private val PrivacyItem.question: String
    get() = when (this) {
        PrivacyItem.PhoneNumber -> tr(R.string.chi_puo_vedere_il_mio)
        PrivacyItem.LastSeen -> tr(R.string.chi_puo_vedere_quando_sono)
        PrivacyItem.ProfilePhoto -> tr(R.string.chi_puo_vedere_la_mia)
        PrivacyItem.Bio -> tr(R.string.chi_puo_vedere_la_mia_2)
        PrivacyItem.Forwards -> tr(R.string.chi_puo_risalire_al_mio)
        PrivacyItem.Calls -> tr(R.string.chi_puo_chiamarmi)
        PrivacyItem.ChatInvites -> tr(R.string.chi_puo_aggiungermi_a_gruppi)
    }

// Come nell'app ufficiale, agli inviti nei gruppi non si può rispondere "Nessuno".
private val PrivacyItem.levels: List<PrivacyLevel>
    get() = if (this == PrivacyItem.ChatInvites) {
        listOf(PrivacyLevel.Everyone, PrivacyLevel.Contacts)
    } else {
        PrivacyLevel.entries
    }

private val PrivacyLevel.label: String
    get() = when (this) {
        PrivacyLevel.Everyone -> tr(R.string.tutti)
        PrivacyLevel.Contacts -> tr(R.string.i_miei_contatti)
        PrivacyLevel.Nobody -> tr(R.string.nessuno)
    }

private val seeItems = listOf(
    PrivacyItem.PhoneNumber,
    PrivacyItem.LastSeen,
    PrivacyItem.ProfilePhoto,
    PrivacyItem.Bio,
    PrivacyItem.Forwards,
)
private val allowItems = listOf(PrivacyItem.Calls, PrivacyItem.ChatInvites)

@Composable
private fun PrivacyPage(
    telegram: TelegramEngine,
    privacy: SnapshotStateMap<PrivacyItem, Privacy>,
    onOpen: (PrivacyItem) -> Unit,
    onBlocked: () -> Unit,
    onBack: () -> Unit,
) {
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        PrivacyItem.entries.filter { it !in privacy }.forEach { item ->
            attempt { privacy[item] = telegram.privacy(item) }?.let { error = it }
        }
    }

    fun rows(items: List<PrivacyItem>) = items.map { item ->
        LinkRow(item.title, privacy[item]?.level?.label ?: "…") { onOpen(item) }
    }

    SettingsLayout(tr(R.string.privacy), onBack) {
        Spacer(Modifier.height(8.dp))
        Hint(tr(R.string.valgono_per_tutte_le_app))
        SectionLabel(tr(R.string.chi_puo_vedere))
        LinkRows(rows(seeItems))
        SectionLabel(tr(R.string.chi_puo_contattarti))
        LinkRows(rows(allowItems))
        SectionLabel(tr(R.string.chat_segrete))
        val app = LocalContext.current.applicationContext as NtnGramApp
        val slot by app.accounts.active.collectAsState()
        val secretChats by slot.secretChats.collectAsState()
        var closeFirst by remember { mutableStateOf(false) }
        SwitchRow(
            tr(R.string.segreta_ricevi),
            secretChats,
            onCheckedChange = { on ->
                // Spegnendole, quelle aperte resterebbero mute: prima si chiudono.
                closeFirst = !on && slot.telegram.hasOpenSecretChats()
                if (!closeFirst) app.actions.launch { slot.setSecretChats(on) }
            },
        )
        if (closeFirst) Hint(tr(R.string.segreta_prima_chiudi), NtnTheme.colors.danger)
        Hint(tr(R.string.segreta_ricevi_nota))
        SectionLabel(tr(R.string.persone_bloccate))
        LinkRows(listOf(LinkRow(tr(R.string.utenti_bloccati), onClick = onBlocked)))
        error?.let { Hint(it, NtnTheme.colors.danger) }
    }
}

// Chi è bloccato: un tocco per sbloccare, con un secondo tocco di conferma. Per bloccare qualcuno si
// apre la sua scheda dalla chat.
@Composable
private fun BlockedPage(telegram: TelegramEngine, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<BlockedSender>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf<BlockedSender?>(null) }
    LaunchedEffect(Unit) {
        attempt { list = telegram.blockedSenders() }?.let { error = it }
    }
    BackHandler(onBack = onBack)
    SettingsLayout(tr(R.string.utenti_bloccati), onBack) {
        Spacer(Modifier.height(8.dp))
        Hint(tr(R.string.le_persone_bloccate_non_possono))
        val current = list
        when {
            current == null && error == null -> Hint(tr(R.string.caricamento))
            current != null && current.isEmpty() -> Hint(tr(R.string.non_hai_bloccato_nessuno))
            current != null -> {
                SectionLabel(tr(R.string.bloccati, current.size))
                LinkRows(
                    current.map { sender ->
                        LinkRow(sender.name, if (asking == sender) tr(R.string.tocca_di_nuovo) else tr(R.string.sblocca)) {
                            if (asking != sender) {
                                asking = sender
                            } else {
                                asking = null
                                scope.launch {
                                    attempt { telegram.unblock(sender) }?.let { error = it }
                                    list = list?.filter { it != sender }
                                }
                            }
                        }
                    },
                )
            }
        }
        error?.let { Hint(it, NtnTheme.colors.danger) }
    }
}

@Composable
private fun PrivacyItemPage(
    telegram: TelegramEngine,
    item: PrivacyItem,
    privacy: SnapshotStateMap<PrivacyItem, Privacy>,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    val current = privacy[item]
    val levels = item.levels

    LaunchedEffect(item) {
        if (item !in privacy) error = attempt { privacy[item] = telegram.privacy(item) }
    }

    SettingsLayout(item.title, onBack) {
        Spacer(Modifier.height(8.dp))
        Hint(item.question)
        Spacer(Modifier.height(16.dp))
        if (current == null) {
            Hint(error ?: tr(R.string.caricamento), if (error != null) NtnTheme.colors.danger else NtnTheme.colors.textSecondary)
            return@SettingsLayout
        }
        ChoiceRows(
            levels.map { it.label },
            selected = levels.indexOf(current.level),
            onSelect = { index ->
                val level = levels[index]
                if (level != current.level) {
                    // Si mostra subito la scelta; se Telegram la rifiuta si torna a quella di prima.
                    privacy[item] = current.copy(level = level)
                    scope.launch {
                        error = attempt { telegram.setPrivacy(item, level) }
                        if (error != null) privacy[item] = current
                    }
                }
            },
        )
        if (item == PrivacyItem.LastSeen) {
            Hint(tr(R.string.se_nascondi_il_tuo_ultimo))
        }
        if (current.hasExceptions) {
            Hint(tr(R.string.ci_sono_eccezioni_per_singole))
        }
        error?.let { Hint(it, NtnTheme.colors.danger) }
    }
}

@Composable
private fun SessionsPage(telegram: TelegramEngine, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var sessions by remember { mutableStateOf<List<ActiveSession>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<ActiveSession?>(null) }
    var confirmAll by remember { mutableStateOf(false) }

    suspend fun reload() {
        attempt { sessions = telegram.activeSessions() }?.let { error = it }
    }

    // Chiude una o tutte le altre sessioni, poi ricarica l'elenco.
    fun terminate(block: suspend () -> Unit) {
        scope.launch {
            error = attempt(block)
            reload()
        }
    }

    LaunchedEffect(Unit) { reload() }

    SettingsLayout(tr(R.string.sessioni_attive), onBack) {
        val list = sessions
        if (list == null) {
            Spacer(Modifier.height(24.dp))
            Hint(error ?: tr(R.string.caricamento), if (error != null) NtnTheme.colors.danger else NtnTheme.colors.textSecondary)
            return@SettingsLayout
        }
        val (current, others) = list.partition { it.isCurrent }

        SectionLabel(tr(R.string.questo_telefono))
        SessionRows(current, onClick = null)

        if (others.isEmpty()) {
            Hint(tr(R.string.nessun_altra_sessione_attiva))
        } else {
            Spacer(Modifier.height(16.dp))
            ActionRow(tr(R.string.chiudi_tutte_le_altre_sessioni), onClick = { confirmAll = true }, color = NtnTheme.colors.danger)
            SectionLabel(tr(R.string.altre_sessioni))
            SessionRows(others, onClick = { confirm = it })
            Hint(tr(R.string.tocca_una_sessione_per_chiuderla))
        }
        error?.let { Hint(it, NtnTheme.colors.danger) }
    }

    confirm?.let { session ->
        NtnDialog(
            title = tr(R.string.chiudere_la_sessione),
            text = tr(R.string.su_verra_scollegato_dal_tuo, session.appName, session.device),
            buttons = listOf(
                DialogButton(tr(R.string.chiudi_sessione), destructive = true) {
                    terminate { telegram.terminateSession(session.id) }
                },
                DialogButton(tr(R.string.annulla)) {},
            ),
            onDismiss = { confirm = null },
        )
    }
    if (confirmAll) {
        NtnDialog(
            title = tr(R.string.chiudere_le_altre_sessioni),
            text = tr(R.string.tutti_gli_altri_dispositivi_verranno),
            buttons = listOf(
                DialogButton(tr(R.string.chiudi_tutte), destructive = true) {
                    terminate { telegram.terminateOtherSessions() }
                },
                DialogButton(tr(R.string.annulla)) {},
            ),
            onDismiss = { confirmAll = false },
        )
    }
}

// Una sessione: app e versione, ultimo uso, dispositivo e luogo.
@Composable
private fun SessionRows(sessions: List<ActiveSession>, onClick: ((ActiveSession) -> Unit)?) {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        sessions.forEachIndexed { index, session ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(groupShape(index, sessions.lastIndex))
                    .background(colors.surface)
                    .then(if (onClick != null) Modifier.clickable(role = Role.Button) { onClick(session) } else Modifier)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NtnText(
                        "${session.appName} ${session.appVersion}".trim(),
                        type.body,
                        Modifier.weight(1f),
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(8.dp))
                    NtnText(
                        if (session.isCurrent) tr(R.string.online) else formatListTime(session.lastActive),
                        type.bodySmall.copy(fontSize = 12.sp),
                        color = colors.textSecondary,
                    )
                }
                Spacer(Modifier.height(2.dp))
                val details = listOf(session.device, session.system, session.location).filter { it.isNotBlank() }
                NtnText(details.joinToString(" · "), type.bodySmall, color = colors.textSecondary, maxLines = 2)
            }
        }
    }
}

@Composable
private fun LanguagePage(onBack: () -> Unit) {
    val context = LocalContext.current
    val options = AppLanguage.options
    val current = AppLanguage.current(context)
    SettingsLayout(tr(R.string.lingua_dell_app), onBack) {
        Spacer(Modifier.height(24.dp))
        ChoiceRows(
            options.map { (code, name) -> if (code.isEmpty()) tr(R.string.come_il_telefono) else name },
            selected = options.indexOfFirst { it.first == current }.coerceAtLeast(0),
            onSelect = { AppLanguage.set(context, options[it].first) },
        )
        Hint(tr(R.string.cambiando_lingua_l_app_riparte))
    }
}

private fun forwardTopLabel(top: ForwardTop): String = when (top) {
    ForwardTop.Pinned -> tr(R.string.chat_fissate)
    ForwardTop.MostUsed -> tr(R.string.chat_piu_usate)
    ForwardTop.Recent -> tr(R.string.chat_recenti)
}

// Cosa mostrare in cima all'elenco di "Inoltra a…": le chat fissate (di base), le più usate o le recenti.
@Composable
private fun ForwardingPage(onBack: () -> Unit) {
    val setting = (LocalContext.current.applicationContext as NtnGramApp).forwarding
    val top by setting.top.collectAsState()
    val options = ForwardTop.entries
    SettingsLayout(tr(R.string.inoltro), onBack) {
        Spacer(Modifier.height(24.dp))
        ChoiceRows(options.map(::forwardTopLabel), selected = options.indexOf(top), onSelect = { setting.set(options[it]) })
        Hint(tr(R.string.inoltro_hint))
    }
}

// Cosa resta disattivato finché "Risparmio batteria" è acceso.
@Composable
private fun SaverNotice() {
    Hint(tr(R.string.risparmio_disattivati), NtnTheme.colors.text)
    listOfNotNull(
        R.string.risparmio_download,
        R.string.risparmio_movimento,
        R.string.risparmio_glyph.takeIf { glyphMatrixSupported },
        R.string.risparmio_tema,
        R.string.risparmio_schermo,
    ).forEach { Hint("• " + tr(it)) }
    Hint(tr(R.string.risparmio_resta_attivo))
}

@Composable
private fun SaverSuspends() {
    val on by (LocalContext.current.applicationContext as NtnGramApp).saver.on.collectAsState()
    if (on) Hint(tr(R.string.sospeso_dal_risparmio), NtnTheme.colors.text)
}

@Composable
private fun ThemePage(choice: ThemeChoice, onSelect: (ThemeChoice) -> Unit, onBack: () -> Unit) {
    val options = ThemeChoice.entries
    SettingsLayout(tr(R.string.tema), onBack) {
        Spacer(Modifier.height(24.dp))
        ChoiceRows(options.map { it.label }, selected = options.indexOf(choice), onSelect = { onSelect(options[it]) })
        Hint(tr(R.string.con_come_il_telefono_il))
        SaverSuspends()
    }
}

@Composable
private fun GlyphPage(telegram: TelegramEngine, onBack: () -> Unit) {
    val glyph = (LocalContext.current.applicationContext as NtnGramApp).glyph
    val seconds by glyph.seconds.collectAsState()
    val photo by glyph.photo.collectAsState()
    val contrast by glyph.contrast.collectAsState()
    val chats by telegram.chats.collectAsState()
    val files by telegram.files.collectAsState()
    // Per l'anteprima: la prima chat scelta con una foto, altrimenti la prima chat con una foto.
    val chosen = (LocalContext.current.applicationContext as NtnGramApp).accounts.active.value.glyphChats.ids.collectAsState().value
    val sample = chats.firstOrNull { it.id in chosen && it.photo != null } ?: chats.firstOrNull { it.photo != null }
    val samplePath = sample?.photo?.let { files[it.fileId]?.path }
    LaunchedEffect(sample?.photo?.fileId) {
        sample?.photo?.let { if (files[it.fileId]?.path == null) telegram.download(it.fileId, 16) }
    }
    SettingsLayout("Glyph Matrix", onBack) {
        SaverSuspends()
        SectionLabel(tr(R.string.cosa_si_accende))
        ChoiceRows(
            listOf(tr(R.string.iniziale_a_punti), tr(R.string.foto_di_profilo)),
            selected = if (photo) 1 else 0,
            onSelect = { glyph.setPhoto(it == 1) },
        )
        Hint(tr(R.string.con_foto_di_profilo_la))

        if (photo) {
            SectionLabel(tr(R.string.contrasto_della_foto))
            GlyphContrast(contrast, onChange = glyph::setContrast)
            Hint(tr(R.string.piu_alto_chiari_e_scuri))
            SectionLabel(tr(R.string.anteprima))
            if (samplePath != null) {
                GlyphPreview(samplePath, contrast)
                Hint(tr(R.string.disegnata_sullo_schermo_come_la, sample.title.orEmpty()))
            } else {
                Hint(tr(R.string.per_vedere_l_anteprima_serve))
            }
        }

        SectionLabel(tr(R.string.l_iniziale_resta_accesa))
        ChoiceRows(
            GlyphDurations.map { it.first },
            selected = GlyphDurations.indexOfFirst { it.second == seconds },
            onSelect = { glyph.setSeconds(GlyphDurations[it].second) },
        )
        Hint(
            tr(R.string.le_chat_che_accendono_la),
        )
    }
}

// Cursore da 0 a 100, a toccare o trascinare.
@Composable
private fun GlyphContrast(value: Int, onChange: (Int) -> Unit) {
    val colors = NtnTheme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        var width by remember { mutableStateOf(1) }
        Box(
            Modifier
                .weight(1f)
                .height(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .onSizeChanged { width = it.width.coerceAtLeast(1) }
                .pointerInput(Unit) {
                    detectTapGestures { onChange((it.x / width * 100).toInt()) }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        onChange((change.position.x / width * 100).toInt())
                    }
                },
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(value / 100f)
                    .background(colors.text.copy(alpha = 0.18f)),
            )
            NtnText(tr(R.string.contrasto_valore, value), NtnTheme.type.body, Modifier.align(Alignment.CenterStart).padding(start = 16.dp))
        }
    }
}

// La foto come la vedrà la matrice: 25x25 punti tondi su fondo nero.
@Composable
private fun GlyphPreview(path: String, contrast: Int) {
    val frame = remember(path, contrast) { photoFrame(path, 25, contrast) }
    Box(
        Modifier
            .fillMaxWidth()
            .height(260.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (frame != null) {
            GlyphDots(frame, Modifier.size(220.dp))
        }
    }
}

// I punti della matrice disegnati sullo schermo; il lato si ricava da quanti sono.
@Composable
private fun GlyphDots(frame: IntArray, modifier: Modifier) {
    val side = kotlin.math.sqrt(frame.size.toFloat()).toInt()
    androidx.compose.foundation.Canvas(modifier) {
        val pitch = size.width / side
        frame.forEachIndexed { index, led ->
            if (led > 0) {
                val shade = (led / 4095f).coerceIn(0f, 1f)
                drawCircle(
                    Color(shade, shade, shade),
                    pitch * 0.38f,
                    androidx.compose.ui.geometry.Offset((index % side + 0.5f) * pitch, (index / side + 0.5f) * pitch),
                )
            }
        }
    }
}

// Vocali: come si ascoltano e come si trascrivono.
@Composable
private fun VoicesPage(onOpen: (SettingsPage) -> Unit, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as NtnGramApp
    val model by app.transcriber.model.collectAsState()
    val notification by app.voices.notification.collectAsState()
    val queue by app.voices.queue.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    var cleared by remember { mutableStateOf(false) }
    SettingsLayout(tr(R.string.vocali), onBack) {
        SectionLabel(tr(R.string.ascolto))
        SwitchRow(
            tr(R.string.vocali_in_fila),
            queue,
            onCheckedChange = app.voices::setQueue,
            shape = groupShape(0, 1),
            subtitle = tr(R.string.parte_da_solo_il_successivo),
        )
        Spacer(Modifier.height(2.dp))
        SwitchRow(
            tr(R.string.notifica_durante_l_ascolto),
            notification,
            onCheckedChange = app.voices::setNotification,
            shape = groupShape(1, 1),
            subtitle = tr(R.string.anche_a_schermo_bloccato),
        )

        SectionLabel(tr(R.string.trascrizione))
        LinkRows(
            listOf(
                LinkRow(
                    tr(R.string.trascrizione),
                    when (model) {
                        is Transcriber.ModelState.Ready -> tr(R.string.modello_scaricato)
                        is Transcriber.ModelState.Downloading -> tr(R.string.scarico)
                        Transcriber.ModelState.Missing -> tr(R.string.modello_da_scaricare)
                    },
                ) { onOpen(SettingsPage.Transcription) },
            ),
        )
        Spacer(Modifier.height(16.dp))
        ActionRow(
            if (cleared) tr(R.string.trascrizioni_cancellate) else if (confirmClear) tr(R.string.tocca_di_nuovo_per_cancellare) else tr(R.string.cancella_trascrizioni),
            onClick = {
                if (!confirmClear) {
                    confirmClear = true
                } else {
                    app.transcriber.clearTranscriptions()
                    confirmClear = false
                    cleared = true
                }
            },
        )
    }
}

// Trascrizione dei vocali: la lingua, lo stato del modello e quanto pesa.
@Composable
private fun TranscriptionPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val transcriber = (context.applicationContext as NtnGramApp).transcriber
    val model by transcriber.model.collectAsState()
    val error by transcriber.downloadError.collectAsState()
    val language by transcriber.language.collectAsState()
    val clean by transcriber.clean.collectAsState()
    val voices = (context.applicationContext as NtnGramApp).voices
    val voiceText by voices.text.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    // Il peso sul telefono cambia durante lo scarico: si rilegge a ogni cambio di stato.
    val onDisk = remember(model) { Formatter.formatShortFileSize(context, transcriber.modelBytes()) }

    SettingsLayout(tr(R.string.trascrizione), onBack) {
        Hint(tr(R.string.il_pulsante_trascrivi_sotto_i))

        Hint(tr(R.string.il_modello_si_scarica_una))

        SectionLabel(tr(R.string.lingua))
        ChoiceRows(
            TranscriptionLanguages.map { it.first },
            selected = TranscriptionLanguages.indexOfFirst { it.second == language }.coerceAtLeast(0),
            onSelect = { transcriber.setLanguage(TranscriptionLanguages[it].second) },
        )
        Hint(tr(R.string.scegli_la_lingua_dei_vocali))

        SectionLabel("Audio")
        SwitchRow(tr(R.string.pulisci_l_audio), clean, onCheckedChange = transcriber::setClean, subtitle = tr(R.string.volume_uniforme_e_pause_lunghe))
        Hint(tr(R.string.prima_di_trascrivere_porta_il))

        SectionLabel(tr(R.string.testo_allegato))
        SwitchRow(tr(R.string.mostra_testo_dei_vocali), voiceText, onCheckedChange = voices::setText, subtitle = tr(R.string.scritto_da_altre_app))
        Hint(tr(R.string.testo_dei_vocali_spiegazione))
        Hint(tr(R.string.testo_dei_vocali_avviso), NtnTheme.colors.text)

        SectionLabel(tr(R.string.modello_scelto))
        GroupedRows(
            listOf(
                tr(R.string.dimensione) to TranscriptionModel.sizeLabel,
                tr(R.string.stato) to when (val state = model) {
                    is Transcriber.ModelState.Ready -> tr(R.string.scaricato)
                    is Transcriber.ModelState.Downloading -> tr(R.string.scarico_2, (state.progress * 100).toInt())
                    Transcriber.ModelState.Missing -> tr(R.string.non_scaricato)
                },
                tr(R.string.sul_telefono) to onDisk,
            ),
        )
        error?.let { Hint(tr(R.string.scarico_non_riuscito, it), NtnTheme.colors.danger) }

        Spacer(Modifier.height(16.dp))
        when (model) {
            Transcriber.ModelState.Missing -> {
                ActionRow(tr(R.string.scarica_il_modello), onClick = { transcriber.downloadModel() })
                Hint(tr(R.string.servono_meglio_con_il_wi, TranscriptionModel.sizeLabel))
            }
            is Transcriber.ModelState.Downloading -> Hint(tr(R.string.scarico_in_corso_puoi_uscire))
            Transcriber.ModelState.Ready -> {
                ActionRow(
                    if (confirmDelete) tr(R.string.tocca_di_nuovo_per_eliminare) else tr(R.string.elimina_il_modello),
                    onClick = {
                        if (!confirmDelete) {
                            confirmDelete = true
                        } else {
                            confirmDelete = false
                            transcriber.deleteModel()
                        }
                    },
                    color = NtnTheme.colors.danger,
                )
                Hint(tr(R.string.libera_lo_spazio_le_trascrizioni))
            }
        }
    }
}

// Scorciatoie dell'icona: Chat da leggere e le prime chat fissate.
@Composable
private fun ShortcutsPage(onBack: () -> Unit) {
    val shortcuts = (LocalContext.current.applicationContext as NtnGramApp).shortcuts
    val toRead by shortcuts.toRead.collectAsState()
    val pinned by shortcuts.pinned.collectAsState()
    SettingsLayout(tr(R.string.scorciatoie), onBack) {
        Hint(tr(R.string.tieni_premuta_l_icona_di))
        SectionLabel(tr(R.string.sull_icona))
        SwitchRow(tr(R.string.chat_da_leggere), toRead, onCheckedChange = shortcuts::setToRead, subtitle = tr(R.string.apre_solo_le_chat_con))
        Spacer(Modifier.height(2.dp))
        SwitchRow(tr(R.string.fissate), pinned, onCheckedChange = shortcuts::setPinned, subtitle = tr(R.string.le_prime_chat_fissate_con))
        Hint(tr(R.string.android_mostra_al_massimo_4))
    }
}

// Link di Telegram: tg:// si apre già qui; per t.me Android chiede di attivarlo a mano.
@Composable
private fun LinksPage(onBack: () -> Unit) {
    val context = LocalContext.current
    SettingsLayout(tr(R.string.link_di_telegram), onBack) {
        Hint(tr(R.string.ntn_gram_apre_i_link))
        SectionLabel(tr(R.string.per_i_link_t_me))
        Hint(tr(R.string.android_non_permette_alle_app))
        GroupedRows(
            listOf(
                "1" to tr(R.string.tocca_il_pulsante_qui_sotto),
                "2" to tr(R.string.apri_link_supportati),
                "3" to tr(R.string.attiva_t_me_e_telegram),
            ),
        )
        Spacer(Modifier.height(16.dp))
        ActionRow(
            tr(R.string.apri_le_impostazioni_di_android),
            onClick = {
                runCatching {
                    context.startActivity(
                        android.content.Intent(
                            android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                            android.net.Uri.parse("package:${context.packageName}"),
                        ),
                    )
                }
            },
        )
        Hint(tr(R.string.se_telegram_ufficiale_e_installato))
        SectionLabel(tr(R.string.condividi))
        Hint(tr(R.string.da_qualsiasi_app_condividi_ntn))
    }
}

// Manutenzione: lo stato dell'app in un posto solo, per capire dove si ferma qualcosa.
@Composable
private fun MaintenancePage(telegram: TelegramEngine, status: TelegramStatus, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as NtnGramApp
    val log = app.diagnostic
    val logOn by log.enabled.collectAsState()
    var logSize by remember { mutableStateOf(log.sizeLabel()) }
    val push by telegram.push.collectAsState()
    val check by NotificationCheck.state.collectAsState()
    val info by MaintenanceInfo.state.collectAsState()
    var allowed by remember { mutableStateOf(true) }
    var channelOn by remember { mutableStateOf(true) }
    var space by remember { mutableStateOf("…") }

    // Permesso e categoria si cambiano nelle impostazioni di Android: si ricontrollano ogni secondo.
    LaunchedEffect(Unit) {
        while (true) {
            allowed = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            channelOn = messageChannelOn(context)
            delay(1000)
        }
    }
    LaunchedEffect(Unit) {
        space = withContext(Dispatchers.IO) {
            val bytes = listOf("tdlib", "tdlib-files").sumOf { name ->
                File(app.accounts.active.value.dataDir, name).walkTopDown().filter { it.isFile }.sumOf { it.length() }
            }
            Formatter.formatShortFileSize(context, bytes)
        }
    }

    SettingsLayout(tr(R.string.manutenzione), onBack) {
        Hint(tr(R.string.manutenzione_a_cosa_serve))
        Spacer(Modifier.height(16.dp))
        ActionRow(tr(R.string.chiudi_manutenzione), onClick = {
            app.maintenance.setShown(false)
            // Con la pagina nascosta non si vedrebbe più che il registro è acceso.
            log.setEnabled(false)
            onBack()
        })
        Hint(tr(R.string.chiudi_manutenzione_hint))

        SectionLabel("NTN-GRAM")
        GroupedRows(
            listOf(
                tr(R.string.versione) to BuildConfig.VERSION_NAME,
                "Build" to BuildConfig.VERSION_CODE.toString(),
                tr(R.string.identificativo) to BuildConfig.APPLICATION_ID,
            ),
        )

        // Dove si fermano le notifiche: da Telegram all'app, dall'app ad Android.
        SectionLabel(tr(R.string.notifiche_e_push))
        DetailRows(
            buildList {
                add(DetailRow(tr(R.string.permesso_di_android), value = if (allowed) tr(R.string.concesso) else tr(R.string.negato)))
                if (!channelOn) add(DetailRow(tr(R.string.categoria_messaggi), value = tr(R.string.spenta)))
                add(DetailRow(tr(R.string.push_di_firebase), value = pushLabel(push)))
                add(
                    DetailRow(
                        tr(R.string.ultimo_push_ricevuto),
                        detail = if (push.pushCount == 0) tr(R.string.mai) else
                            tr(R.string.push_ritardo_s, checkTime(push.lastPush), push.pushCount, push.lastDelayMs / 100 / 10.0),
                    ),
                )
                add(
                    DetailRow(
                        tr(R.string.ultimo_avviso_da_telegram),
                        detail = if (check.fromTelegram == 0L) tr(R.string.mai) else tr(R.string.gruppi, checkTime(check.fromTelegram), check.fromTelegramCount),
                    ),
                )
                add(DetailRow(tr(R.string.ultima_notifica_mostrata), value = checkTime(check.shown)))
            },
        )
        if (check.error.isNotEmpty()) Hint(tr(R.string.errore_2, check.error), NtnTheme.colors.danger)
        push.error?.let { Hint(tr(R.string.push, it), NtnTheme.colors.danger) }

        SectionLabel(tr(R.string.connessione_2))
        GroupedRows(
            buildList {
                add("TDLib" to (status.tdlibVersion ?: tr(R.string.avvio)))
                add("Server" to status.connection.label())
                add(tr(R.string.accesso) to status.authorization.label())
                status.error?.let { add(tr(R.string.errore) to it) }
                add(tr(R.string.rete) to if (info.networkOn) tr(R.string.accesa) else tr(R.string.spenta_in_background))
                add(tr(R.string.ultimo_collegamento) to checkTime(info.connectedAt))
            },
        )
        Hint(tr(R.string.questo_client_usa_le_api))

        // Solo sui telefoni con la matrice sul retro.
        if (glyphMatrixSupported) {
            SectionLabel("Glyph Matrix")
            DetailRows(
                listOf(
                    DetailRow(
                        tr(R.string.ultima_accensione),
                        detail = if (info.glyphAt == 0L) {
                            tr(R.string.mai)
                        } else {
                            "${checkTime(info.glyphAt)} · ${info.glyphChat}\n" +
                                tr(if (info.glyphPhoto) R.string.foto_di_profilo_singola else R.string.iniziale_a_punti)
                        },
                        trailing = info.glyphFrame?.let { frame ->
                            {
                                Box(
                                    Modifier.size(64.dp).clip(CircleShape).background(Color.Black),
                                    contentAlignment = Alignment.Center,
                                ) { GlyphDots(frame, Modifier.size(56.dp)) }
                            }
                        },
                    ),
                ),
            )
        }

        SectionLabel(tr(R.string.batteria))
        val usageVersion by Usage.version.collectAsState()
        val gifs by GifPlayers.count.collectAsState()
        var tick by remember { mutableStateOf(0) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(3000)
                tick++
            }
        }
        val today = remember(usageVersion, tick) { Usage.today() }
        GroupedRows(
            listOf(
                tr(R.string.push_ricevuti_oggi) to today.pushes.toString(),
                tr(R.string.ritardo_medio_dei_push) to if (today.pushes == 0) "–" else "${today.averageDelayMs / 1000} s",
                tr(R.string.telefono_tenuto_sveglio_dai_push) to durationLabel(today.wakeMs),
                tr(R.string.rete_accesa_oggi) to tr(R.string.volte, durationLabel(today.networkMs), today.networkTimes),
                tr(R.string.gif_in_movimento_adesso) to gifs.toString(),
            ),
        )
        Hint(tr(R.string.numeri_di_oggi_solo_su))

        SectionLabel(tr(R.string.trascrizione))
        GroupedRows(
            listOf(
                tr(R.string.nome) to TranscriptionModel.TITLE,
                tr(R.string.programma) to tr(R.string.llama_cpp, Transcriber.LLAMA_CPP_VERSION),
                tr(R.string.modello_di) to "Cohere",
                tr(R.string.scaricato_da) to "Hugging Face",
            ),
        )
        Hint(tr(R.string.licenze_della_trascrizione, TranscriptionModel.REPOSITORY))

        SectionLabel(tr(R.string.registro))
        SwitchRow(tr(R.string.registro_diagnostico), logOn, subtitle = if (logOn) tr(R.string.acceso) else tr(R.string.spento), onCheckedChange = {
            log.setEnabled(it)
            logSize = log.sizeLabel()
        })
        Hint(
            tr(R.string.scrive_in_un_file_gli),
        )
        Spacer(Modifier.height(8.dp))
        GroupedRows(listOf(tr(R.string.dimensione) to logSize))
        Hint(tr(R.string.occupa_al_massimo_circa_2))
        Spacer(Modifier.height(16.dp))
        ActionRow(tr(R.string.condividi_registro), onClick = { log.share(context) })
        Spacer(Modifier.height(8.dp))
        ActionRow(tr(R.string.svuota_registro), onClick = {
            log.clear()
            logSize = "0 B"
        }, color = NtnTheme.colors.danger)

        SectionLabel(tr(R.string.spazio))
        GroupedRows(
            listOf(
                tr(R.string.database_e_file) to space,
                tr(R.string.database_cifrato) to if (app.accounts.active.value.keys.state() == DatabaseKeys.State.Active) tr(R.string.si) else tr(R.string.no),
            ),
        )
    }
}

// Cosa impedisce alle notifiche di arrivare; None se è tutto a posto.
private enum class NotificationProblem { None, Permission, Channel, Google }

@Composable
private fun notificationProblem(telegram: TelegramEngine, allowed: Boolean, channelOn: Boolean): NotificationProblem {
    val push by telegram.push.collectAsState()
    val check by NotificationCheck.state.collectAsState()
    return when {
        !allowed -> NotificationProblem.Permission
        !channelOn -> NotificationProblem.Channel
        Push.configured && !push.registered || push.error != null || check.error.isNotEmpty() -> NotificationProblem.Google
        else -> NotificationProblem.None
    }
}

// Lo stato in una parola, per la riga Notifiche di Impostazioni.
@Composable
private fun notificationsSummary(telegram: TelegramEngine, on: Boolean): String {
    val context = LocalContext.current
    val allowed = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val problem = notificationProblem(telegram, allowed, messageChannelOn(context))
    return tr(if (!on) R.string.spente else if (problem != NotificationProblem.None) R.string.da_controllare else R.string.attive)
}

@Composable
private fun NotificationsPage(telegram: TelegramEngine, setting: NotificationsSetting, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Attive o silenziate per categoria, salvate su Telegram come nelle app ufficiali.
    val categories = remember { mutableStateMapOf<ChatKind, Boolean>() }
    LaunchedEffect(Unit) {
        Categories.forEach { (kind, _) -> runCatching { telegram.categoryEnabled(kind) }.onSuccess { categories[kind] = it } }
    }
    val enabled by setting.enabled.collectAsState()
    var allowed by remember { mutableStateOf(true) }
    var channelOn by remember { mutableStateOf(true) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }

    // Il permesso si cambia nelle impostazioni di Android: si ricontrollano ogni secondo.
    LaunchedEffect(Unit) {
        while (true) {
            allowed = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            channelOn = messageChannelOn(context)
            delay(1000)
        }
    }

    SettingsLayout(tr(R.string.notifiche), onBack) {
        Spacer(Modifier.height(24.dp))
        SwitchRow(tr(R.string.notifiche_dei_messaggi), enabled, onCheckedChange = { on -> setting.set(on) })
        Hint(
            if (Push.configured) {
                tr(R.string.i_messaggi_arrivano_da_firebase)
            } else {
                tr(R.string.questa_versione_non_ha_firebase)
            },
        )

        val hideOnLock by setting.hideOnLock.collectAsState()
        Spacer(Modifier.height(16.dp))
        SwitchRow(tr(R.string.nascondi_il_testo_a_schermo), hideOnLock, onCheckedChange = setting::setHideOnLock)
        Hint(tr(R.string.con_l_interruttore_acceso_a))

        if (enabled && !allowed) {
            Spacer(Modifier.height(16.dp))
            ActionRow(tr(R.string.consenti_le_notifiche), onClick = { ask.launch(Manifest.permission.POST_NOTIFICATIONS) })
            Hint(tr(R.string.android_non_permette_ancora_a), NtnTheme.colors.danger)
        }
        if (enabled) {
            when (notificationProblem(telegram, allowed, channelOn)) {
                NotificationProblem.Channel -> Hint(tr(R.string.notifiche_categoria_spenta), NtnTheme.colors.danger)
                NotificationProblem.Google -> Hint(tr(R.string.notifiche_problema_google), NtnTheme.colors.danger)
                else -> {}
            }
        }

        if (enabled && categories.size == Categories.size) {
            SectionLabel(tr(R.string.categorie))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Categories.forEachIndexed { index, (kind, label) ->
                    SwitchRow(
                        label,
                        categories[kind] == true,
                        onCheckedChange = { on ->
                            categories[kind] = on
                            scope.launch {
                                runCatching { telegram.setCategoryEnabled(kind, on) }.onFailure { categories[kind] = !on }
                            }
                        },
                        shape = groupShape(index, Categories.lastIndex),
                    )
                }
            }
            Hint(tr(R.string.le_chat_con_notifiche_scelte))
        }

        val reactionSource by telegram.reactionSource.collectAsState()
        if (enabled && reactionSource >= 0) {
            SectionLabel(tr(R.string.reazioni_ai_tuoi_messaggi))
            ChoiceRows(listOf(tr(R.string.nessuna), tr(R.string.dai_contatti), tr(R.string.da_tutti)), reactionSource, telegram::setReactionSource)
            Hint(tr(R.string.quando_qualcuno_reagisce_a_un))
        }

        SectionLabel("Android")
        LinkRows(
            listOf(
                LinkRow(tr(R.string.suoni_e_vibrazione)) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    }
                },
            ),
        )
        if (enabled) {
            Spacer(Modifier.height(16.dp))
            ActionRow(tr(R.string.invia_una_notifica_di_prova), onClick = { postTestNotification(context) })
            Hint(tr(R.string.se_la_prova_compare_ma))
        }
    }
}

private fun pushLabel(push: PushStatus): String = when {
    !Push.configured -> tr(R.string.non_in_questa_build)
    push.registered -> tr(R.string.registrato)
    push.hasToken -> tr(R.string.in_registrazione)
    else -> tr(R.string.in_attesa_di_google)
}

private val Categories = listOf(
    ChatKind.Private to tr(R.string.chat_private),
    ChatKind.Group to tr(R.string.gruppi_2),
    ChatKind.Channel to tr(R.string.canali),
)

// Dati e memoria: quanto spazio occupano i file scaricati, come liberarlo e cosa scaricare da soli.
@Composable
private fun DataPage(telegram: TelegramEngine, onBack: () -> Unit) {
    val context = LocalContext.current
    val setting = (context.applicationContext as NtnGramApp).data
    val scope = rememberCoroutineScope()
    val size by setting.size.collectAsState()
    val age by setting.age.collectAsState()
    var usage by remember { mutableStateOf<StorageUsage?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    // La categoria (o null = tutto) che aspetta il secondo tocco per essere pulita.
    var confirm by remember { mutableStateOf<Any?>(null) }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(refresh) {
        try {
            usage = telegram.storageUsage()
            failed = false
        } catch (e: TelegramException) {
            failed = true
        }
    }
    fun bytes(value: Long) = Formatter.formatShortFileSize(context, value)
    fun clean(kinds: List<StorageKind>) {
        confirm = null
        busy = true
        scope.launch {
            try {
                telegram.clearStorage(kinds)
                // Le trascrizioni vanno via insieme ai vocali.
                if (StorageKind.Voice in kinds) (context.applicationContext as NtnGramApp).transcriber.clearTranscriptions()
            } catch (e: TelegramException) {
                failed = true
            }
            busy = false
            refresh++
        }
    }
    val labels = listOf(
        StorageKind.Photos to tr(R.string.foto),
        StorageKind.Videos to tr(R.string.video_e_gif),
        StorageKind.Voice to tr(R.string.vocali_e_audio),
        StorageKind.Documents to tr(R.string.documenti_2),
    )

    SettingsLayout(tr(R.string.dati_e_memoria), onBack) {
        Hint(tr(R.string.i_file_di_telegram_che))

        SectionLabel(tr(R.string.spazio_usato))
        val current = usage
        if (current == null) {
            Hint(if (failed) tr(R.string.non_riesco_a_leggere_lo) else tr(R.string.calcolo))
        } else {
            GroupedRows(
                labels.map { (kind, label) -> label to bytes(current.kinds[kind] ?: 0L) } +
                    listOf(
                        tr(R.string.altro_sticker_anteprime) to bytes(current.other),
                        tr(R.string.chat_e_messaggi) to bytes(current.database),
                        tr(R.string.totale) to bytes(current.files + current.database),
                    ),
            )

            SectionLabel(tr(R.string.libera_spazio))
            labels.forEachIndexed { index, (kind, label) ->
                val amount = current.kinds[kind] ?: 0L
                if (index > 0) Spacer(Modifier.height(2.dp))
                ActionRow(
                    if (confirm == kind) tr(R.string.tocca_di_nuovo_togli, label, bytes(amount)) else tr(R.string.togli, label),
                    onClick = {
                        if (busy || amount == 0L) return@ActionRow
                        if (confirm != kind) confirm = kind else clean(listOf(kind))
                    },
                    color = if (amount == 0L) NtnTheme.colors.textSecondary else NtnTheme.colors.text,
                )
            }
            Spacer(Modifier.height(2.dp))
            val total = labels.sumOf { current.kinds[it.first] ?: 0L }
            ActionRow(
                if (busy) tr(R.string.pulizia_in_corso) else if (confirm == tr(R.string.tutto)) tr(R.string.tocca_di_nuovo_libera, bytes(total)) else tr(R.string.libera_tutto),
                onClick = {
                    if (busy || total == 0L) return@ActionRow
                    if (confirm != tr(R.string.tutto)) confirm = tr(R.string.tutto) else clean(labels.map { it.first })
                },
                color = if (total == 0L) NtnTheme.colors.textSecondary else NtnTheme.colors.danger,
            )
            Hint(tr(R.string.non_tocca_i_file_scaricati))
        }

        SectionLabel(tr(R.string.pulizia_automatica))
        NtnText(tr(R.string.spazio_massimo), NtnTheme.type.bodySmall, Modifier.padding(start = 16.dp, bottom = 8.dp), color = NtnTheme.colors.textSecondary)
        ChoiceRows(DataSetting.MaxSizes.map { it.first }, size, onSelect = { setting.setSize(it); scope.launch { cleanNow(setting, telegram); refresh++ } })
        Spacer(Modifier.height(16.dp))
        NtnText(tr(R.string.tieni_i_file_per), NtnTheme.type.bodySmall, Modifier.padding(start = 16.dp, bottom = 8.dp), color = NtnTheme.colors.textSecondary)
        ChoiceRows(DataSetting.MaxAges.map { it.first }, age, onSelect = { setting.setAge(it); scope.launch { cleanNow(setting, telegram); refresh++ } })
        Hint(tr(R.string.con_un_limite_attivo_l))

        SectionLabel(tr(R.string.download_automatico))
        AutoDownloadGrid(setting, telegram)
    }
}

private suspend fun cleanNow(setting: DataSetting, telegram: TelegramEngine) {
    runCatching { setting.cleanIfDue(listOf(telegram), force = true) }
}

// "3 min 20 s", "1 h 05 min": per i tempi di rete e di veglia di Manutenzione.
private fun durationLabel(ms: Long): String {
    val seconds = ms / 1000
    return when {
        seconds < 60 -> "$seconds s"
        seconds < 3600 -> tr(R.string.min_s, seconds / 60, seconds % 60)
        else -> tr(R.string.h_min, seconds / 3600, "%02d".format(seconds % 3600 / 60))
    }
}
