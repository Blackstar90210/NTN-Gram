package it.ntngram.app.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// I caratteri stanno solo qui. Tutti con licenza SIL Open Font License 1.1 (testi in licenze/):
// Geist per il testo e le iniziali, Gelasio (peso 500) per i titoli, Doto (peso 900, a punti) per i grandi numeri.

@OptIn(ExperimentalTextApi::class)
private fun geist(weight: Int) = Font(
    R.font.geist,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Geist = FontFamily(geist(400), geist(500), geist(600))
val Gelasio = FontFamily(Font(R.font.gelasio_medium))
val Doto = FontFamily(Font(R.font.doto_black))

@Immutable
data class NtnType(
    val title: TextStyle,
    val headline: TextStyle,
    val body: TextStyle,
    val bodySmall: TextStyle,
    val label: TextStyle,
    val number: TextStyle,
    // L'iniziale nel cerchio di chi non ha la foto.
    val initial: TextStyle,
)

val DefaultType = NtnType(
    title = TextStyle(fontFamily = Gelasio, fontSize = 40.sp, lineHeight = 44.sp),
    headline = TextStyle(fontFamily = Geist, fontSize = 32.sp, lineHeight = 37.sp, letterSpacing = (-0.01).em),
    body = TextStyle(fontFamily = Geist, fontSize = 16.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = Geist, fontSize = 14.sp, lineHeight = 20.sp),
    label = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.14.em),
    number = TextStyle(fontFamily = Doto, fontSize = 96.sp, lineHeight = 96.sp),
    initial = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 22.sp),
)
