package it.ntngram.app.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Icone a tratto, disegnate su una griglia 24x24.
private fun lines(vararg points: List<Pair<Float, Float>>) = points.toList()

private val ArrowBack = lines(listOf(20f to 12f, 4f to 12f), listOf(10f to 6f, 4f to 12f, 10f to 18f))
private val ArrowForward = lines(listOf(4f to 12f, 20f to 12f), listOf(14f to 6f, 20f to 12f, 14f to 18f))
private val ArrowUp = lines(listOf(12f to 19f, 12f to 5f), listOf(6f to 11f, 12f to 5f, 18f to 11f))
private val ArrowDown = lines(listOf(12f to 5f, 12f to 19f), listOf(6f to 13f, 12f to 19f, 18f to 13f))
private val Save = lines(listOf(12f to 4f, 12f to 15f), listOf(7f to 10f, 12f to 15f, 17f to 10f), listOf(5f to 20f, 19f to 20f))
private val Star = lines(
    listOf(12f to 3.5f, 14.6f to 8.9f, 20.5f to 9.7f, 16.2f to 13.8f, 17.2f to 19.7f, 12f to 16.9f, 6.8f to 19.7f, 7.8f to 13.8f, 3.5f to 9.7f, 9.4f to 8.9f, 12f to 3.5f),
)
private val Plus = lines(listOf(12f to 5f, 12f to 19f), listOf(5f to 12f, 19f to 12f))
private val Close =lines(listOf(6f to 6f, 18f to 18f), listOf(18f to 6f, 6f to 18f))
private val CheckSingle = lines(listOf(4f to 12.5f, 8f to 16.5f, 16f to 7.5f))
private val CheckDouble = lines(listOf(1f to 12.5f, 5f to 16.5f, 13f to 7.5f), listOf(10f to 16.5f, 18f to 7.5f))
private val Chevron = lines(listOf(9f to 6f, 15f to 12f, 9f to 18f))
private val Reply = lines(listOf(9f to 5f, 3f to 11f, 9f to 17f), listOf(3f to 11f, 14f to 11f, 18f to 13f, 20f to 17f, 20f to 20f))

private val Picture = lines(
    listOf(4f to 5f, 20f to 5f, 20f to 19f, 4f to 19f, 4f to 5f),
    listOf(4f to 16f, 9f to 11.5f, 13f to 15.5f, 15.5f to 13f, 20f to 17f),
    listOf(15f to 8.5f, 15.8f to 9.3f, 15f to 10.1f, 14.2f to 9.3f, 15f to 8.5f),
)
private val Page = lines(listOf(14f to 3f, 6f to 3f, 6f to 21f, 18f to 21f, 18f to 7f, 14f to 3f), listOf(14f to 3f, 14f to 7f, 18f to 7f))

@Composable
private fun StrokeIcon(shape: List<List<Pair<Float, Float>>>, color: Color, size: Dp, strokeWidth: Float, modifier: Modifier) {
    Canvas(modifier.size(size)) {
        val scale = this.size.width / 24f
        shape.forEach { line ->
            val path = Path()
            line.forEachIndexed { i, (x, y) ->
                val point = Offset(x * scale, y * scale)
                if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            }
            drawPath(path, color, style = Stroke(strokeWidth * scale, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun BackIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(ArrowBack, color, 24.dp, 1.8f, modifier.named(IconLabels.back))

// Freccia verso destra: dalla scheda di una chat al messaggio di origine.
@Composable
fun ForwardIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(ArrowForward, color, 20.dp, 1.8f, modifier)

@Composable
fun SendIcon(color: Color, modifier: Modifier = Modifier) =
    StrokeIcon(ArrowUp, color, 24.dp, 1.8f, modifier.named(IconLabels.send))

// Freccia verso un vassoio: salva nella Galleria.
@Composable
fun SaveIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(Save, color, 24.dp, 1.8f, modifier)

// Stella: gli sticker preferiti.
@Composable
fun StarIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(Star, color, 22.dp, 1.8f, modifier)

// Orologio: gli sticker usati di recente.
@Composable
fun ClockIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) {
    Canvas(modifier.size(22.dp)) {
        val s = size.width / 24f
        val stroke = Stroke(1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawCircle(color, 9f * s, Offset(12f * s, 12f * s), style = stroke)
        drawPath(
            Path().apply {
                moveTo(12f * s, 7f * s)
                lineTo(12f * s, 12f * s)
                lineTo(15f * s, 14f * s)
            },
            color,
            style = stroke,
        )
    }
}

// Freccia verso il basso: torna all'ultimo messaggio.
@Composable
fun DownIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(ArrowDown, color, 24.dp, 1.8f, modifier.named(IconLabels.down))

@Composable
fun PlusIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(Plus, color, 24.dp, 1.6f, modifier.named(IconLabels.attach))

@Composable
fun CloseIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(Close, color, 20.dp, 1.8f, modifier.named(IconLabels.close))

// Freccia ">" delle righe che aprono un'altra pagina.
@Composable
fun ChevronIcon(color: Color = NtnTheme.colors.textSecondary, modifier: Modifier = Modifier) =
    StrokeIcon(Chevron, color, 20.dp, 1.8f, modifier)

// Lente della ricerca: cerchio e manico.
@Composable
fun SearchIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) {
    Canvas(modifier.named(IconLabels.search).size(24.dp)) {
        val s = size.width / 24f
        drawCircle(color, radius = 6.5f * s, center = Offset(10.5f * s, 10.5f * s), style = Stroke(1.8f * s))
        drawLine(color, Offset(15.5f * s, 15.5f * s), Offset(20f * s, 20f * s), 1.8f * s, StrokeCap.Round)
    }
}

// Tre punti in colonna: "altre opzioni".
@Composable
fun MoreIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) {
    Canvas(modifier.named(IconLabels.more).size(24.dp)) {
        val s = size.width / 24f
        listOf(5f, 12f, 19f).forEach { y -> drawCircle(color, radius = 1.6f * s, center = Offset(12f * s, y * s)) }
    }
}

// Tre righe: la maniglia per trascinare una riga.
@Composable
fun GripIcon(color: Color = NtnTheme.colors.textSecondary, modifier: Modifier = Modifier) {
    Canvas(modifier.named(IconLabels.reorder).size(24.dp)) {
        val s = size.width / 24f
        listOf(7f, 12f, 17f).forEach { y -> drawLine(color, Offset(5f * s, y * s), Offset(19f * s, y * s), 1.8f * s, StrokeCap.Round) }
    }
}

// Lucchetto: corpo e anello, per bloccare la registrazione.
@Composable
fun LockIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) {
    Canvas(modifier.size(24.dp)) {
        val s = size.width / 24f
        val stroke = Stroke(1.8f * s, cap = StrokeCap.Round)
        drawRoundRect(
            color,
            topLeft = Offset(5f * s, 11f * s),
            size = androidx.compose.ui.geometry.Size(14f * s, 9f * s),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.5f * s),
            style = stroke,
        )
        drawArc(
            color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(8f * s, 4f * s),
            size = androidx.compose.ui.geometry.Size(8f * s, 8f * s),
            style = stroke,
        )
        // L'anello arriva fino al corpo: staccato sembrerebbe aperto.
        listOf(8f, 16f).forEach { x -> drawLine(color, Offset(x * s, 8f * s), Offset(x * s, 11f * s), 1.8f * s) }
    }
}

// Microfono: capsula, arco e asta.
@Composable
fun MicIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.named(IconLabels.record).size(24.dp)) {
        val s = size.width / 24f
        val stroke = Stroke(1.8f * s, cap = StrokeCap.Round)
        drawRoundRect(
            color,
            topLeft = Offset(9f * s, 3f * s),
            size = androidx.compose.ui.geometry.Size(6f * s, 11f * s),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * s),
            style = stroke,
        )
        drawArc(
            color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(5f * s, 4f * s),
            size = androidx.compose.ui.geometry.Size(14f * s, 14f * s),
            style = stroke,
        )
        drawLine(color, Offset(12f * s, 18f * s), Offset(12f * s, 21f * s), 1.8f * s, StrokeCap.Round)
    }
}

// Videocamera: per registrare un videomessaggio.
@Composable
fun FilmIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.named(IconLabels.film).size(24.dp)) {
        val s = size.width / 24f
        drawRoundRect(
            color,
            topLeft = Offset(2.5f * s, 6.5f * s),
            size = androidx.compose.ui.geometry.Size(13f * s, 11f * s),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * s),
            style = Stroke(1.8f * s),
        )
        val lens = Path().apply {
            moveTo(15.5f * s, 10.8f * s)
            lineTo(21f * s, 7.8f * s)
            lineTo(21f * s, 16.2f * s)
            lineTo(15.5f * s, 13.2f * s)
        }
        drawPath(lens, color, style = Stroke(1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

// Due frecce in tondo: passa dalla fotocamera davanti a quella dietro.
@Composable
fun FlipIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.named(IconLabels.flip).size(24.dp)) {
        val s = size.width / 24f
        val stroke = Stroke(1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val box = androidx.compose.ui.geometry.Size(15f * s, 15f * s)
        drawArc(color, 190f, 140f, false, Offset(4.5f * s, 4.5f * s), box, style = stroke)
        drawArc(color, 10f, 140f, false, Offset(4.5f * s, 4.5f * s), box, style = stroke)
        fun head(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            val path = Path().apply {
                moveTo(x1 * s, y1 * s)
                lineTo(x2 * s, y2 * s)
                lineTo(x3 * s, y3 * s)
            }
            drawPath(path, color, style = stroke)
        }
        head(18.6f, 4.2f, 18.5f, 8.2f, 14.5f, 8.1f)
        head(5.4f, 19.8f, 5.5f, 15.8f, 9.5f, 15.9f)
    }
}

// Triangolo pieno per avviare la riproduzione, due barre per metterla in pausa.
@Composable
fun PlayPauseIcon(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.named(if (playing) IconLabels.pause else IconLabels.play).size(16.dp)) {
        val w = size.width
        val h = size.height
        if (playing) {
            drawRect(color, Offset(w * 0.2f, 0f), androidx.compose.ui.geometry.Size(w * 0.2f, h))
            drawRect(color, Offset(w * 0.6f, 0f), androidx.compose.ui.geometry.Size(w * 0.2f, h))
        } else {
            val path = Path().apply {
                moveTo(w * 0.25f, 0f)
                lineTo(w, h / 2)
                lineTo(w * 0.25f, h)
                close()
            }
            drawPath(path, color)
        }
    }
}

// Spunta singola: inviato. Doppia: letto.
@Composable
fun CheckIcon(read: Boolean, color: Color, modifier: Modifier = Modifier) =
    StrokeIcon(if (read) CheckDouble else CheckSingle, color, 14.dp, 1.8f, modifier.named(if (read) IconLabels.read else IconLabels.sent))

// Freccia "rispondi", che compare trascinando un messaggio.
@Composable
fun ReplyIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(Reply, color, 22.dp, 1.8f, modifier)

// "i" in un cerchio: informazioni.
@Composable
fun InfoIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) {
    Canvas(modifier.size(22.dp)) {
        val s = size.width / 24f
        drawCircle(color, radius = 8.5f * s, center = Offset(12f * s, 12f * s), style = Stroke(1.7f * s))
        drawLine(color, Offset(12f * s, 11f * s), Offset(12f * s, 16f * s), 1.7f * s, StrokeCap.Round)
        drawCircle(color, radius = 1f * s, center = Offset(12f * s, 7.9f * s))
    }
}

private val Flag = lines(listOf(6f to 21f, 6f to 4f, 17f to 4f, 14.5f to 8f, 17f to 12f, 6f to 12f))

// Bandierina: segnala.
@Composable
fun FlagIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(Flag, color, 22.dp, 1.7f, modifier)

private val Outside = lines(listOf(7f to 17f, 17f to 7f), listOf(9f to 7f, 17f to 7f, 17f to 15f))
private val Sheets = lines(listOf(8f to 8f, 20f to 8f, 20f to 20f, 8f to 20f, 8f to 8f), listOf(16f to 8f, 16f to 4f, 4f to 4f, 4f to 16f, 8f to 16f))

// Angolo dei pulsanti dei bot: freccia verso fuori (apre un link) e due fogli (copia un testo).
@Composable
fun OutsideIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier, size: Dp = 13.dp) =
    StrokeIcon(Outside, color, size, 2f, modifier)

@Composable
fun CopyIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(Sheets, color, 13.dp, 2f, modifier)

// La tastiera del bot, da riaprire.
@Composable
fun KeyboardIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) {
    Canvas(modifier.size(24.dp)) {
        val s = size.width / 24f
        drawRoundRect(color, Offset(3f * s, 4f * s), Size(18f * s, 16f * s), CornerRadius(4f * s), style = Stroke(1.7f * s))
        for (x in listOf(8f, 12f, 16f)) for (y in listOf(10f, 14.5f)) drawCircle(color, 1.1f * s, Offset(x * s, y * s))
    }
}

private val Bubble = lines(listOf(4f to 5f, 20f to 5f, 20f to 16f, 9f to 16f, 4f to 20f, 4f to 5f))
private val Bookmark = lines(listOf(7f to 4f, 17f to 4f, 17f to 20f, 12f to 16f, 7f to 20f, 7f to 4f))
private val Pencil = lines(listOf(4f to 20f, 8f to 20f, 19f to 9f, 15f to 5f, 4f to 16f, 4f to 20f), listOf(14f to 6f, 18f to 10f))

// Icone a tratto sottile della barra in basso.
@Composable
fun ChatIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(Bubble, color, 22.dp, 1.6f, modifier)

@Composable
fun SavedIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(Bookmark, color, 22.dp, 1.6f, modifier)

// Allegati di un appunto: foto o video, e file.
@Composable
fun PictureIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(Picture, color, 24.dp, 1.6f, modifier)

@Composable
fun FileIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(Page, color, 24.dp, 1.6f, modifier)

// Matita del pulsante "nuovo messaggio".
@Composable
fun PencilIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(Pencil, color, 22.dp, 1.6f, modifier)

private val Pin = lines(
    listOf(9f to 4f, 15f to 4f, 14.2f to 10f, 17.5f to 13.5f, 6.5f to 13.5f, 9.8f to 10f, 9f to 4f),
    listOf(12f to 13.5f, 12f to 20f),
)
private val Rows = lines(listOf(4f to 7f, 20f to 7f), listOf(4f to 12f, 20f to 12f), listOf(4f to 17f, 14f to 17f))

@Composable
fun PinIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier, size: Dp = 22.dp) =
    StrokeIcon(Pin, color, size, 1.6f, modifier)

@Composable
fun ListIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) =
    StrokeIcon(Rows, color, 22.dp, 1.6f, modifier)

// Due cursori: la sezione "Gestiti".
@Composable
fun SlidersIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) {
    Canvas(modifier.size(22.dp)) {
        val s = size.width / 24f
        val width = 1.6f * s
        fun line(from: Float, to: Float, y: Float) = drawLine(color, Offset(from * s, y * s), Offset(to * s, y * s), width, StrokeCap.Round)
        line(4f, 13f, 7f)
        line(19f, 20f, 7f)
        line(4f, 5f, 17f)
        line(11f, 20f, 17f)
        drawCircle(color, 2.6f * s, Offset(16f * s, 7f * s), style = Stroke(width))
        drawCircle(color, 2.6f * s, Offset(8f * s, 17f * s), style = Stroke(width))
    }
}

// Macchina fotografica: la foto di un gruppo, di un canale o di un bot.
@Composable
fun CameraIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) {
    Canvas(modifier.size(26.dp)) {
        val s = size.width / 24f
        val stroke = Stroke(1.6f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val body = Path().apply {
            moveTo(4f * s, 8f * s)
            for ((x, y) in listOf(8f to 8f, 9.5f to 5.5f, 14.5f to 5.5f, 16f to 8f, 20f to 8f, 20f to 19f, 4f to 19f)) lineTo(x * s, y * s)
            close()
        }
        drawPath(body, color, style = stroke)
        drawCircle(color, 3.4f * s, Offset(12f * s, 13f * s), style = stroke)
    }
}

// Omino dei contatti: testa tonda e spalle.
@Composable
fun ContactsIcon(color: Color = NtnTheme.colors.text, modifier: Modifier = Modifier) {
    Canvas(modifier.size(22.dp)) {
        val s = size.width / 24f
        val stroke = Stroke(1.6f * s, cap = StrokeCap.Round)
        drawCircle(color, radius = 4f * s, center = Offset(12f * s, 8f * s), style = stroke)
        val shoulders = Path().apply {
            moveTo(4f * s, 20f * s)
            cubicTo(5.5f * s, 16.5f * s, 8.5f * s, 15f * s, 12f * s, 15f * s)
            cubicTo(15.5f * s, 15f * s, 18.5f * s, 16.5f * s, 20f * s, 20f * s)
        }
        drawPath(shoulders, color, style = stroke)
    }
}
