package it.ntngram.app.designsystem

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

// Come il lettore di schermo chiama i pulsanti fatti solo di un'icona. Le scritte le traduce l'app all'avvio.
object IconLabels {
    var back = ""
    var send = ""
    var down = ""
    var close = ""
    var search = ""
    var more = ""
    var reorder = ""
    var attach = ""
    var record = ""
    var film = ""
    var flip = ""
    var play = ""
    var pause = ""
    var sent = ""
    var read = ""
}

fun Modifier.named(label: String): Modifier = if (label.isEmpty()) this else semantics { contentDescription = label }
