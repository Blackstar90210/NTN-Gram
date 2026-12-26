package it.ntngram.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.BackIcon
import it.ntngram.app.designsystem.CameraIcon
import it.ntngram.app.designsystem.CheckIcon
import it.ntngram.app.designsystem.NtnBoxField
import it.ntngram.app.designsystem.NtnButton
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.designsystem.groupShape
import it.ntngram.app.designsystem.named
import it.ntngram.app.tdlib.AddressCheck
import it.ntngram.app.tdlib.AvatarPhoto
import it.ntngram.app.tdlib.TelegramEngine
import it.ntngram.app.tdlib.TelegramException
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// I pezzi comuni alle pagine di "Gestiti".

@Composable
internal fun RoundButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, background: Color = Color.Transparent, content: @Composable () -> Unit) {
    Box(
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(role = Role.Button, onClick = onClick)
            .named(label),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

// Pagina con freccia, titolo serif, un elenco e, se serve, il pulsante principale fermo in basso.
// L'avviso "senza rete" sta sopra il pulsante: MainActivity non mette il suo in queste pagine.
@Composable
internal fun ManagedPage(
    title: String?,
    onBack: () -> Unit,
    button: String? = null,
    onButton: () -> Unit = {},
    enabled: Boolean = true,
    error: String? = null,
    state: LazyListState = rememberLazyListState(),
    trailing: (@Composable () -> Unit)? = null,
    // Il pulsante che toglie qualcosa: grigio con la scritta rossa.
    destructive: Boolean = false,
    // Un avviso di passaggio, sopra il pulsante.
    notice: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val colors = NtnTheme.colors
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val bottom = insets.calculateBottomPadding()
    Box(Modifier.fillMaxSize().background(colors.background)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = state,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = insets.calculateTopPadding(),
                bottom = bottom + if (button != null) 128.dp else 48.dp,
            ),
        ) {
            item(key = "cima") {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    RoundButton("", onBack) { BackIcon() }
                    trailing?.invoke()
                }
            }
            if (title != null) {
                item(key = "titolo") {
                    NtnText(
                        title,
                        NtnTheme.type.title.copy(fontSize = 32.sp, lineHeight = 38.sp),
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
                    )
                }
            }
            content()
        }
        TopFade()
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .then(
                    if (button == null && error == null) Modifier
                    else Modifier.background(Brush.verticalGradient(0f to colors.background.copy(alpha = 0f), 0.34f to colors.background, 1f to colors.background)),
                )
                .padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = bottom + 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OfflinePill()
            notice?.invoke()
            if (error != null) {
                NtnText(
                    error,
                    NtnTheme.type.bodySmall.copy(textAlign = TextAlign.Center),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.danger,
                )
            }
            if (button != null) NtnButton(button, onButton, enabled = enabled, primary = !destructive, destructive = destructive)
        }
    }
}

// Testo d'aiuto grigio sotto un campo o un gruppo di righe.
@Composable
internal fun ManagedNote(text: String, modifier: Modifier = Modifier) {
    NtnText(text, NtnTheme.type.bodySmall, modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), color = NtnTheme.colors.textSecondary)
}

@Composable
internal fun ManagedLabel(text: String) = SectionLabel(text)

// Riga alta almeno 72dp, con la foto davanti e qualcosa in fondo (numero, freccia, cerchio, pulsanti).
@Composable
internal fun ManagedRow(
    title: String,
    subtitle: String?,
    index: Int,
    lastIndex: Int,
    photo: AvatarPhoto? = null,
    avatar: Boolean = false,
    color: Color = NtnTheme.colors.text,
    role: Role = Role.Button,
    subtitleLines: Int = if (avatar) 1 else 3,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .padding(top = if (index == 0) 0.dp else 2.dp)
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(groupShape(index, lastIndex))
            .background(NtnTheme.colors.surface)
            .then(
                when {
                    onClick == null -> Modifier
                    onLongClick == null -> Modifier.clickable(role = role, onClick = onClick)
                    else -> Modifier.combinedClickable(role = role, onClick = onClick, onLongClick = onLongClick)
                },
            )
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (avatar) {
            PhotoAvatar(title.initial(), photo)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            NtnText(title, NtnTheme.type.body.copy(fontSize = 17.sp, lineHeight = 23.sp), color = color, maxLines = if (avatar) 1 else 2)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                NtnText(subtitle, NtnTheme.type.bodySmall, color = NtnTheme.colors.textSecondary, maxLines = subtitleLines)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(14.dp))
            trailing()
        }
    }
}

// Il cerchio della scelta: vuoto, o pieno con la spunta.
@Composable
internal fun CheckCircle(checked: Boolean) {
    val colors = NtnTheme.colors
    Box(
        Modifier
            .size(26.dp)
            .then(if (checked) Modifier.background(colors.inverse, CircleShape) else Modifier.border(1.6.dp, colors.textSecondary, CircleShape)),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) CheckIcon(read = false, color = colors.onInverse, modifier = Modifier.size(16.dp).named(tr(R.string.scelto)))
    }
}

// Foto, nome e descrizione: per creare un gruppo o un canale e per cambiarne i dati.
// photo è la foto di adesso, newPhoto il percorso di quella appena scelta.
@Composable
internal fun NameForm(
    name: String,
    onName: (String) -> Unit,
    namePlaceholder: String,
    newPhoto: String?,
    onPhoto: (String) -> Unit,
    photo: AvatarPhoto? = null,
    description: String? = null,
    onDescription: (String) -> Unit = {},
    descriptionPlaceholder: String = "",
    nameMax: Int = NAME_MAX,
    descriptionMax: Int = DESCRIPTION_MAX,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val path = squarePhoto(context, uri)
            if (path != null) onPhoto(path) else longToast(context, tr(R.string.non_riesco_a_leggere_il))
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(NtnTheme.colors.surface)
                .clickable(role = Role.Button) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                .named(tr(R.string.scegli_la_foto)),
            contentAlignment = Alignment.Center,
        ) {
            val chosen = rememberImage(newPhoto, null, with(LocalDensity.current) { 120.dp.roundToPx() })
            when {
                chosen != null -> Image(chosen, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                photo != null -> PhotoAvatar(name.initial(), photo, size = 120.dp)
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CameraIcon()
                    NtnText(tr(R.string.foto), NtnTheme.type.bodySmall.copy(fontSize = 13.sp), color = NtnTheme.colors.textSecondary)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        NtnBoxField(name, { onName(shorter(it, name, nameMax)) }, namePlaceholder)
        if (description != null) {
            Spacer(Modifier.height(8.dp))
            NtnBoxField(description, { onDescription(shorter(it, description, descriptionMax)) }, descriptionPlaceholder, lines = 5)
        }
    }
}

internal const val NAME_MAX = 128
internal const val DESCRIPTION_MAX = 255

// Oltre il limite di Telegram non si scrive; un testo già più lungo si può solo accorciare.
internal fun shorter(new: String, old: String, max: Int): String = if (new.length <= max || new.length < old.length) new else old

// Privato o pubblico, con il suo indirizzo. onFree dice se quello che c'è si può salvare.
class AddressState(val public: Boolean, val address: String, val check: AddressCheck?, val failed: Boolean)

@Composable
internal fun AddressForm(
    telegram: TelegramEngine,
    chatId: Long,
    public: Boolean,
    onPublic: (Boolean) -> Unit,
    address: String,
    onAddress: (String) -> Unit,
    // L'indirizzo che ha già: non serve controllarlo.
    current: String,
    onFree: (Boolean) -> Unit,
) {
    var state by remember { mutableStateOf<AddressState?>(null) }
    val offline = LocalOffline.current
    LaunchedEffect(public, address, offline) {
        state = null
        onFree(!public || address.isNotEmpty() && address == current)
        if (!public || address == current || !isAddress(address)) return@LaunchedEffect
        // Si aspetta che si finisca di scrivere.
        delay(400)
        val check = try {
            telegram.checkAddress(chatId, address)
        } catch (e: TelegramException) {
            null
        }
        state = AddressState(true, address, check, failed = check == null)
        onFree(check == AddressCheck.Free)
    }
    Column {
        listOf(false, true).forEachIndexed { index, value ->
            ManagedRow(
                tr(if (value) R.string.pubblico else R.string.privato),
                tr(if (value) R.string.pubblico_nota else R.string.privato_nota),
                index,
                1,
                role = Role.RadioButton,
                onClick = { onPublic(value) },
            ) { CheckCircle(public == value) }
        }
        if (public) {
            ManagedLabel(tr(R.string.indirizzo))
            NtnBoxField(address, { onAddress(cleanAddress(it)) }, tr(R.string.indirizzo_esempio), capitalize = false)
            val now = state?.takeIf { it.address == address }
            ManagedNote(
                when {
                    address.isNotEmpty() && address == current -> tr(R.string.indirizzo_attuale, address)
                    !isAddress(address) -> tr(R.string.indirizzo_regole)
                    now == null -> tr(R.string.indirizzo_controllo)
                    now.failed -> tr(R.string.indirizzo_non_controllato)
                    else -> when (now.check) {
                        AddressCheck.Free -> tr(R.string.indirizzo_libero, address)
                        AddressCheck.Invalid -> tr(R.string.indirizzo_regole)
                        AddressCheck.Taken -> tr(R.string.indirizzo_preso, address)
                        AddressCheck.TooMany -> tr(R.string.indirizzo_troppi)
                        else -> tr(R.string.indirizzo_non_disponibile)
                    }
                },
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

// Quello che si scrive o si incolla nel campo dell'indirizzo, ridotto al nome dopo "t.me/".
internal fun cleanAddress(text: String): String =
    text.trim().removePrefix("https://").removePrefix("http://").removePrefix("t.me/").removePrefix("@")
        .filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' }
        .take(32)

private val AddressShape = Regex("[A-Za-z][A-Za-z0-9_]{4,31}")

internal fun isAddress(text: String): Boolean = AddressShape.matches(text)

// "Anna, Bruno e Carla": l'ultima virgola è la congiunzione della lingua.
internal fun joinNames(names: List<String>, and: String): String =
    if (names.size < 2) names.joinToString() else names.dropLast(1).joinToString() + and + names.last()

internal fun longToast(context: Context, text: String) = android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_LONG).show()

// Come attempt, ma un errore che l'app non conosce non resta un codice in inglese da solo.
internal suspend fun attemptManaged(block: suspend () -> Unit): String? = try {
    block()
    null
} catch (e: CancellationException) {
    throw e
} catch (e: TelegramException) {
    val text = e.italian()
    if (text == e.message) tr(R.string.telegram_ha_rifiutato, e.message) else text
}

private const val PHOTO_SIDE = 800

// La foto scelta, ritagliata al centro in un quadrato e senza i dati dello scatto (luogo, telefono), come JPEG
// nella cache dell'app: TDLib la carica da lì. Null se non si può leggere.
internal suspend fun squarePhoto(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    if (!isFromAnotherApp(uri.scheme, uri.authority, context.packageName)) return@withContext null
    runCatching {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val image = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val short = minOf(info.size.width, info.size.height)
            val scale = minOf(1f, PHOTO_SIDE.toFloat() / short)
            decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val side = minOf(image.width, image.height)
        val square = Bitmap.createBitmap(image, (image.width - side) / 2, (image.height - side) / 2, side, side)
        // Un PNG trasparente diventerebbe nero: sotto va il bianco.
        val flat = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(flat).apply {
            drawColor(android.graphics.Color.WHITE)
            drawBitmap(square, 0f, 0f, null)
        }
        val target = File(File(context.cacheDir, "invio").apply { mkdirs() }, "foto_${System.currentTimeMillis()}.jpg")
        target.outputStream().use { flat.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        target.path
    }.getOrNull()
}

internal val ChipShape = RoundedCornerShape(18.dp)
internal val ChipHeight: Dp = 36.dp
