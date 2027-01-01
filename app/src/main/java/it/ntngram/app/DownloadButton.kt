package it.ntngram.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ntngram.app.designsystem.NothingRed
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// Il tasto di download è fatto di punti: tutti da 3 dp, e ogni punto sta a esattamente 6 dp dai vicini
// in qualunque direzione (reticolo esagonale, non griglia quadrata: sulla griglia le diagonali
// starebbero a 8,5 dp e sembrerebbero troppo rade).
private const val DOT = 3f
private const val STEP = 6f
private val H3 = STEP * sqrt(3f) / 2f
private val D2 = STEP / sqrt(2f)

private typealias DotPoints = List<Pair<Float, Float>>

// Freccia verso il basso: punta, due ali e un gambo di 4 punti (la y cresce verso il basso).
private val ARROW: DotPoints = listOf(
    0f to 0f, -H3 to -3f, H3 to -3f, -2 * H3 to -6f, 2 * H3 to -6f,
    0f to -6f, 0f to -12f, 0f to -18f, 0f to -24f,
)

// X di 9 punti: passo diagonale di 4,24 dp, cioè 6 dp reali tra i centri.
private val CROSS: DotPoints = buildList {
    add(0f to 0f)
    for (k in 1..2) {
        add(k * D2 to k * D2)
        add(-k * D2 to k * D2)
        add(k * D2 to -k * D2)
        add(-k * D2 to -k * D2)
    }
}

// Triangolo del play, 15 punti: colonne a 5,2 dp, righe a 6 dp, ogni colonna sfalsata di mezzo passo.
private val PLAY: DotPoints = buildList {
    for (c in 0..4) {
        val n = 5 - c
        for (k in 0 until n) add(c * H3 to (k - (n - 1) / 2f) * STEP)
    }
}

// Il + della galleria e dei pulsanti «aggiungi»: centro e `arm` punti per braccio, sempre a 6 dp l'uno dall'altro.
// Con 2 punti per braccio sono 9 punti (il + del «+N»), con 1 sono 5.
private fun plusPoints(arm: Int): DotPoints = buildList {
    add(0f to 0f)
    for (k in 1..arm) {
        add(k * STEP to 0f)
        add(-k * STEP to 0f)
        add(0f to k * STEP)
        add(0f to -k * STEP)
    }
}

private const val RING_DOTS = 22
private const val RING_RADIUS = 21f

@Composable
private fun DotShape(points: DotPoints, color: Color, modifier: Modifier = Modifier) {
    val minX = points.minOf { it.first }
    val minY = points.minOf { it.second }
    val width = points.maxOf { it.first } - minX + DOT
    val height = points.maxOf { it.second } - minY + DOT
    Canvas(modifier.size(width.dp, height.dp)) {
        points.forEach { (x, y) ->
            drawCircle(color, DOT.dp.toPx() / 2, Offset((x - minX + DOT / 2).dp.toPx(), (y - minY + DOT / 2).dp.toPx()))
        }
    }
}

@Composable
fun DotArrow(color: Color, modifier: Modifier = Modifier) = DotShape(ARROW, color, modifier)

// Il triangolo di punti è spostato di 3,5 dp a destra: il centro ottico di un triangolo non è il centro del suo riquadro.
@Composable
fun DotPlay(color: Color, modifier: Modifier = Modifier) =
    DotShape(PLAY, color, modifier.semantics { contentDescription = tr(R.string.riproduci) }.then(Modifier.padding(start = 7.dp)))

@Composable
fun DotPlus(color: Color, modifier: Modifier = Modifier, arm: Int = 2) = DotShape(plusPoints(arm), color, modifier)

// La X di 9 punti da sola, per togliere un elemento da un elenco.
@Composable
fun DotCross(color: Color, modifier: Modifier = Modifier) = DotShape(CROSS, color, modifier)

// Anello di 22 punti in un quadrato da 48 dp che si accendono in senso orario a partire dall'alto,
// con la X al centro per annullare. I punti spenti restano al 28 % di opacità.
@Composable
fun DotProgress(progress: Float, color: Color, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), tween(250, easing = LinearEasing), label = "anello")
    Canvas(modifier.size(48.dp)) { ring(shown, color, RING_RADIUS.dp.toPx(), DOT.dp.toPx() / 2, CROSS, 1f) }
}

private fun DrawScope.ring(progress: Float, color: Color, radius: Float, dot: Float, mark: DotPoints, markScale: Float) {
    for (i in 0 until RING_DOTS) {
        val angle = 2.0 * PI * i / RING_DOTS
        val lit = (progress * RING_DOTS - i).coerceIn(0f, 1f)
        drawCircle(
            color.copy(alpha = color.alpha * (0.28f + 0.72f * lit)),
            dot,
            Offset(center.x + radius * sin(angle).toFloat(), center.y - radius * cos(angle).toFloat()),
        )
    }
    mark.forEach { (x, y) -> drawCircle(color, dot, Offset(center.x + (x * markScale).dp.toPx(), center.y + (y * markScale).dp.toPx())) }
}

// Spunta di 6 punti, già nella misura dell'anello grande.
private val TICK: DotPoints = listOf(-12f to 0f, -7f to 5f, -2f to 10f, 3f to 5f, 8f to 0f, 13f to -5f)

// Cosa c'è al centro dell'anello grande.
enum class RingMark { Cancel, Done, Failed }

// Lo stesso anello in un quadrato da 112 dp, per l'aggiornamento dell'app: rosso se si è interrotto.
@Composable
fun BigDotProgress(progress: Float, mark: RingMark, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), tween(250, easing = LinearEasing), label = "anello grande")
    val color = if (mark == RingMark.Failed) NothingRed else NtnTheme.colors.text
    Canvas(modifier.size(112.dp)) {
        val done = mark == RingMark.Done
        ring(shown, color, (RING_RADIUS * 2.4f).dp.toPx(), 3.2.dp.toPx(), if (done) TICK else CROSS, if (done) 1f else 2f)
    }
}

// Capsula sopra l'anteprima sfocata di foto e video: freccia e dimensione, poi anello con la percentuale.
@Composable
fun DownloadCapsule(running: Boolean, progress: Float, size: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = if (running) tr(R.string.annulla) else tr(R.string.scarica)
    Row(
        modifier
            .size(width = 144.dp, height = 56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (running) {
            DotProgress(progress, Color.White)
            Spacer(Modifier.width(10.dp))
            NtnText(
                "${(progress * 100).toInt()} %",
                NtnTheme.type.number.copy(fontSize = 17.sp, lineHeight = 22.sp),
                Modifier.widthIn(min = 44.dp),
                color = Color.White,
                maxLines = 1,
            )
        } else {
            DotArrow(Color.White)
            if (size > 0) {
                Spacer(Modifier.width(10.dp))
                NtnText(formatSize(size), NtnTheme.type.body.copy(fontSize = 15.sp), color = Color.White, maxLines = 1)
            }
        }
    }
}

// Cerchio da 48 dp di vocali e documenti: freccia, oppure anello con la X mentre scarica.
@Composable
fun DownloadCircle(running: Boolean, progress: Float, circle: Color, dots: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = if (running) tr(R.string.annulla) else tr(R.string.scarica)
    Box(
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(circle)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (running) DotProgress(progress, dots) else DotArrow(dots)
    }
}
