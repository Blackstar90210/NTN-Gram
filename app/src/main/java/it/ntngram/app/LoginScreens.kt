package it.ntngram.app

import it.ntngram.app.designsystem.BackIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.NtnButton
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTextField
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.tdlib.Authorization
import it.ntngram.app.tdlib.CodeDelivery
import it.ntngram.app.tdlib.TelegramEngine
import it.ntngram.app.tdlib.TelegramException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// Struttura comune delle pagine di accesso: titolo serif, spiegazione,
// campo, e il pulsante in basso, che sale sopra la tastiera.
@Composable
private fun AuthLayout(
    title: String,
    text: String,
    error: String?,
    button: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = NtnTheme.colors
    val type = NtnTheme.type
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding()
            .padding(horizontal = 16.dp),
    ) {
        val cancelAdding = LocalCancelAdding.current
        if (cancelAdding == null) {
            Spacer(Modifier.height(48.dp))
        } else {
            Box(
                Modifier.padding(top = 8.dp, bottom = 16.dp).size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = cancelAdding),
                contentAlignment = Alignment.Center,
            ) { BackIcon() }
        }
        NtnText(title, type.title, Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(12.dp))
        NtnText(text, type.body, Modifier.padding(horizontal = 16.dp), color = colors.textSecondary)
        Spacer(Modifier.height(32.dp))
        content()
        if (error != null) {
            Spacer(Modifier.height(12.dp))
            NtnText(error, type.bodySmall, Modifier.padding(horizontal = 24.dp), color = NtnTheme.colors.danger)
        }
        Spacer(Modifier.weight(1f))
        button()
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun TextLink(text: String, onClick: () -> Unit) {
    NtnText(
        text,
        NtnTheme.type.bodySmall,
        Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        color = NtnTheme.colors.textSecondary,
    )
}

@Composable
fun PhoneScreen(telegram: TelegramEngine, onSubmitted: () -> Unit) {
    var phone by rememberSaveable { mutableStateOf("+39 ") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ready = !busy && phone.count { it.isDigit() } >= 8
    var privacy by rememberSaveable { mutableStateOf(false) }

    fun submit() {
        if (busy || phone.count { it.isDigit() } < 8) return
        busy = true
        error = null
        scope.launch {
            error = attempt { telegram.setPhoneNumber(phone.filter { it.isDigit() || it == '+' }) }
            busy = false
            if (error == null) onSubmitted()
        }
    }

    // L'informativa si legge prima di dare il numero.
    if (privacy) {
        BackHandler { privacy = false }
        AboutPrivacyPage(onBack = { privacy = false })
        return
    }

    AuthLayout(
        title = tr(R.string.accedi),
        text = tr(R.string.inserisci_il_numero_di_telefono),
        error = error,
        button = {
            NtnButton(if (busy) tr(R.string.invio) else tr(R.string.continua), ::submit, enabled = ready)
            Spacer(Modifier.height(16.dp))
            NtnText(
                tr(R.string.questo_client_usa_le_api),
                NtnTheme.type.bodySmall,
                Modifier.align(Alignment.CenterHorizontally),
                color = NtnTheme.colors.textSecondary,
            )
            Box(Modifier.align(Alignment.CenterHorizontally)) {
                TextLink(tr(R.string.privacy)) { privacy = true }
            }
        },
    ) {
        NtnTextField(
            value = phone,
            onValueChange = { phone = it.filter { c -> c.isDigit() || c == '+' || c == ' ' } },
            placeholder = "+39 333 123 4567",
            keyboardType = KeyboardType.Phone,
            onDone = ::submit,
        )
    }
}

@Composable
fun CodeScreen(telegram: TelegramEngine, state: Authorization.WaitCode, onChangeNumber: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ready = !busy && code.isNotEmpty()

    fun submit() {
        if (busy || code.isEmpty()) return
        busy = true
        error = null
        scope.launch {
            error = attempt { telegram.checkCode(code) }
            busy = false
        }
    }

    val text = when (state.delivery) {
        CodeDelivery.TelegramApp -> tr(R.string.telegram_ha_mandato_il_codice)
        CodeDelivery.Sms -> tr(R.string.telegram_ha_mandato_il_codice_2, state.phoneNumber)
        CodeDelivery.Call -> tr(R.string.telegram_ti_chiamera_al_numero, state.phoneNumber)
        CodeDelivery.Other -> tr(R.string.telegram_ha_mandato_il_codice_3, state.phoneNumber)
    }

    AuthLayout(
        title = tr(R.string.codice),
        text = text,
        error = error,
        button = {
            NtnButton(if (busy) tr(R.string.verifica) else tr(R.string.continua), ::submit, enabled = ready)
            TextLink(tr(R.string.cambia_numero), onChangeNumber)
        },
    ) {
        NtnTextField(
            value = code,
            onValueChange = { new ->
                code = new.filter { it.isDigit() }
                // Con tutte le cifre il codice parte da solo.
                if (state.length > 0 && code.length == state.length) submit()
            },
            placeholder = "• ".repeat(state.length.coerceIn(5, 6)).trim(),
            keyboardType = KeyboardType.NumberPassword,
            style = NtnTheme.type.number.copy(fontSize = 28.sp, lineHeight = 28.sp, letterSpacing = 0.2.em),
            onDone = ::submit,
        )
    }
}

@Composable
fun PasswordScreen(telegram: TelegramEngine, state: Authorization.WaitPassword) {
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ready = !busy && password.isNotEmpty()

    fun submit() {
        if (busy || password.isEmpty()) return
        busy = true
        error = null
        scope.launch {
            error = attempt { telegram.checkPassword(password) }
            busy = false
        }
    }

    val hint = if (state.hint.isNotBlank()) tr(R.string.suggerimento, state.hint) else ""
    AuthLayout(
        title = "Password",
        text = tr(R.string.il_tuo_account_usa_la, hint),
        error = error,
        button = { NtnButton(if (busy) tr(R.string.verifica) else tr(R.string.accedi), ::submit, enabled = ready) },
    ) {
        NtnTextField(
            value = password,
            onValueChange = { password = it },
            placeholder = "Password",
            keyboardType = KeyboardType.Password,
            password = true,
            onDone = ::submit,
        )
    }
}

// Passaggi che Telegram può chiedere ma che la prima versione non gestisce.
@Composable
fun UnsupportedScreen(state: Authorization, onChangeNumber: () -> Unit) {
    val text = when (state) {
        Authorization.WaitEmail ->
            tr(R.string.telegram_chiede_di_collegare_un)
        Authorization.WaitRegistration ->
            tr(R.string.questo_numero_non_ha_un)
        else -> tr(R.string.telegram_ha_chiesto_un_passaggio)
    }
    AuthLayout(
        title = tr(R.string.accesso),
        text = text,
        error = null,
        button = { NtnButton(tr(R.string.cambia_numero), onChangeNumber) },
    ) {}
}

// Esegue una richiesta a Telegram e restituisce l'errore in italiano, o null.
suspend fun attempt(block: suspend () -> Unit): String? =
    try {
        block()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: TelegramException) {
        e.italian()
    }

fun TelegramException.italian(): String = when {
    code == 429 || message.startsWith("FLOOD_WAIT") -> tr(R.string.troppi_tentativi)
    message == "PHONE_NUMBER_INVALID" -> tr(R.string.il_numero_non_e_valido)
    message == "PHONE_NUMBER_BANNED" -> tr(R.string.questo_numero_e_bloccato_da)
    message == "PHONE_CODE_INVALID" -> tr(R.string.il_codice_e_sbagliato)
    message == "PHONE_CODE_EXPIRED" -> tr(R.string.il_codice_e_scaduto_tocca)
    message == "PASSWORD_HASH_INVALID" -> tr(R.string.la_password_e_sbagliata)
    message.startsWith("API_ID") -> tr(R.string.api_non_accettata)
    message == "USERNAME_OCCUPIED" || message == "USERNAME_PURCHASE_AVAILABLE" -> tr(R.string.questo_username_e_gia_preso)
    message == "USERNAME_INVALID" -> tr(R.string.username_non_valido_da_5)
    message == "FIRSTNAME_INVALID" -> tr(R.string.il_nome_non_e_valido)
    message == "ABOUT_TOO_LONG" -> tr(R.string.la_bio_e_troppo_lunga)
    message == "FRESH_RESET_AUTHORISATION_FORBIDDEN" ->
        tr(R.string.telegram_permette_di_chiudere_le)
    else -> message
}
