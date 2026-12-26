package it.ntngram.app.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Valori misurati sugli screenshot di Nothing OS 5.0 (documenti/02_Linguaggio_Nothing_OS_5.md).
@Immutable
data class NtnColors(
    val background: Color,
    val surface: Color,
    val raised: Color,
    val text: Color,
    val textSecondary: Color,
    // L'elemento in primo piano (chip scelto, badge, interruttore) si inverte con il tema.
    val inverse: Color,
    val onInverse: Color,
    val divider: Color,
    // Valori per avatar, chip e barra in basso.
    val avatar: Color,
    val chipSelected: Color,
    val onChipSelected: Color,
    val idle: Color,
    val navSide: Color,
    val navSelected: Color,
    // Ora dentro i fumetti invertiti, e sfondo delle citazioni.
    val onInverseSecondary: Color,
    val quote: Color,
    // Menu a comparsa e finestre di dialogo, misurati sull'app Foto.
    val menu: Color,
    val dialogButton: Color,
    // Il rosso per le scritte: sullo scuro è più chiaro di NothingRed, che lì si leggerebbe male.
    val danger: Color,
    // Lo stesso, dentro i fumetti invertiti.
    val onInverseDanger: Color,
)

// Il rosso si usa solo per presenza e azioni distruttive. Questo è per punti e sfondi; per le scritte c'è danger.
val NothingRed = Color(0xFFD71921)

val DarkColors = NtnColors(
    background = Color(0xFF000000),
    surface = Color(0xFF1B1B1B),
    raised = Color(0xFF303030),
    text = Color(0xFFF1F1F1),
    textSecondary = Color(0xFF9A9A9A),
    inverse = Color(0xFFF1F1F1),
    onInverse = Color(0xFF000000),
    divider = Color(0xFF606060),
    avatar = Color(0xFF303030),
    chipSelected = Color(0xFFFFFFFF),
    onChipSelected = Color(0xFF1B1B1B),
    idle = Color(0xFFA3A3A3),
    navSide = Color(0xFF303030),
    navSelected = Color(0xFF1B1B1B),
    onInverseSecondary = Color(0xFF5E5E5E),
    quote = Color(0xFF303030),
    menu = Color(0xFF121212),
    dialogButton = Color(0xFF292929),
    danger = Color(0xFFFF5A60),
    onInverseDanger = NothingRed,
)

val LightColors = NtnColors(
    background = Color(0xFFF1F1F1),
    surface = Color(0xFFFFFFFF),
    raised = Color(0xFFE2E2E2),
    text = Color(0xFF1B1B1B),
    textSecondary = Color(0xFF636363),
    inverse = Color(0xFF1B1B1B),
    onInverse = Color(0xFFFFFFFF),
    divider = Color(0xFF777777),
    avatar = Color(0xFFF1F1F1),
    chipSelected = Color(0xFFFFFFFF),
    onChipSelected = Color(0xFF1B1B1B),
    idle = Color(0xFF5E5E5E),
    navSide = Color(0xFFFFFFFF),
    navSelected = Color(0xFFFFFFFF),
    onInverseSecondary = Color(0xFFA3A3A3),
    quote = Color(0xFFF1F1F1),
    menu = Color(0xFFFCFCFC),
    dialogButton = Color(0xFFF2F2F2),
    danger = NothingRed,
    onInverseDanger = Color(0xFFFF5A60),
)
