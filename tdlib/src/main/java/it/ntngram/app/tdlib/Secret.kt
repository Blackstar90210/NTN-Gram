package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

// Waiting: l'altra persona non si è ancora collegata; finché non lo fa non si può scrivere.
enum class SecretState { Waiting, Ready, Closed }

internal fun TdApi.SecretChatState?.toSecretState(): SecretState = when (this) {
    is TdApi.SecretChatStateReady -> SecretState.Ready
    is TdApi.SecretChatStateClosed -> SecretState.Closed
    else -> SecretState.Waiting
}

// L'impronta della chiave: la stessa immagine e gli stessi numeri sui due telefoni.
class SecretKey(private val hash: ByteArray) {
    // 144 quadratini, riga per riga, ognuno con un numero di colore da 0 a 3: due bit per volta,
    // partendo dai più bassi di ogni byte.
    val pixels: List<Int> = List(SIDE * SIDE) { i -> (hash.getOrElse(i / 4) { 0 }.toInt() shr (i % 4 * 2)) and 3 }

    // I primi 32 byte, in quattro righe da otto.
    val lines: List<String> = hash.take(32).chunked(8).map { row -> row.joinToString(" ") { "%02X".format(it) } }

    companion object {
        const val SIDE = 12
    }
}

// Apre una chat segreta nuova con una persona e ne dà il numero.
internal suspend fun Client.createSecretChat(userId: Long): Long = query(TdApi.CreateNewSecretChat(userId)).id

// Chiude la chat e ne toglie i messaggi da questo telefono. Se era già chiusa resta solo da toglierla.
internal suspend fun Client.closeSecretChat(store: ChatStore, chatId: Long) {
    val secret = store.secretChat(chatId)
    if (secret != null && secret.state !is TdApi.SecretChatStateClosed) query(TdApi.CloseSecretChat(secret.id))
    query(TdApi.DeleteChatHistory(chatId, true, false))
}
