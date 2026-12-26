package it.ntngram.app

import androidx.compose.runtime.saveable.Saver

// Dove tornare con "indietro" quando da una scheda si apre un'altra scheda (un membro del gruppo) o una
// chat (il cerchio "Messaggi"): la scheda di partenza e la chat o l'argomento che c'era sotto.
data class ReturnPlace(
    val profile: Long,
    val chat: Long?,
    val topic: Int?,
    val focus: Long,
    // true se da qui si è aperta una chat, false se si è aperta un'altra scheda.
    val openedChat: Boolean,
)

// La scheda a cui torna "indietro" da un'altra scheda; null se sotto c'è una chat o una lista.
fun List<ReturnPlace>.behindProfile(): ReturnPlace? = lastOrNull()?.takeIf { !it.openedChat }

// La scheda a cui torna "indietro" da una chat; null se la chat non è stata aperta da una scheda.
fun List<ReturnPlace>.behindChat(): ReturnPlace? = lastOrNull()?.takeIf { it.openedChat }

// Con che nome si ricorda lo stato di una scheda; level è quante ce ne sono sotto.
fun profileKey(id: Long, level: Int) = "scheda $id $level"

// Le schede da ricordare: quella aperta e quelle a cui si torna con "indietro".
fun List<ReturnPlace>.profileKeys(open: Long?): Set<String> =
    (map { it.profile } + listOfNotNull(open)).mapIndexed { level, id -> profileKey(id, level) }.toSet()

private const val NONE = Long.MIN_VALUE

fun encodePlaces(places: List<ReturnPlace>): LongArray =
    places.flatMap { listOf(it.profile, it.chat ?: NONE, it.topic?.toLong() ?: NONE, it.focus, if (it.openedChat) 1L else 0L) }.toLongArray()

fun decodePlaces(saved: LongArray): List<ReturnPlace> = saved.toList().chunked(5).map { (profile, chat, topic, focus, opened) ->
    ReturnPlace(profile, chat.takeIf { it != NONE }, topic.takeIf { it != NONE }?.toInt(), focus, opened == 1L)
}

// Il percorso resta anche se Android chiude l'app in secondo piano.
val ReturnPlacesSaver = Saver<List<ReturnPlace>, LongArray>(save = { encodePlaces(it) }, restore = ::decodePlaces)
