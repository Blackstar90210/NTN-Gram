package it.ntngram.app.tdlib

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

// Una emoji personalizzata: uno sticker piccolo, disegnato al posto di un'emoji normale.
// repaint: va colorata come il testo. emoji: quella normale, finché il disegno non c'è.
class CustomEmoji(val media: Media, val repaint: Boolean, val emoji: String)

// Le emoji personalizzate viste finora. Nei messaggi c'è solo il loro numero: il disegno si chiede a Telegram.
class CustomEmojis internal constructor(private val client: () -> Client, private val fileStore: FileStore) {
    private val _state = MutableStateFlow<Map<Long, CustomEmoji>>(emptyMap())
    val state: StateFlow<Map<Long, CustomEmoji>> = _state.asStateFlow()
    private val asked = HashSet<Long>()

    // Quelle già chieste non si richiedono; se Telegram non risponde, si riprova alla prossima occasione.
    fun request(ids: Collection<Long>) {
        val new = synchronized(asked) { ids.filter { it != 0L && asked.add(it) } }
        new.chunked(MAX_REQUEST).forEach { part ->
            client().send(TdApi.GetCustomEmojiStickers(part.toLongArray())) { result ->
                if (result is TdApi.Stickers) add(result.stickers) else synchronized(asked) { asked.removeAll(part.toSet()) }
            }
        }
    }

    private fun add(stickers: Array<TdApi.Sticker>) {
        stickers.forEach { fileStore.put(*it.files()) }
        val found = stickers.mapNotNull { sticker ->
            (sticker.fullType as? TdApi.StickerFullTypeCustomEmoji)?.let {
                it.customEmojiId to CustomEmoji(sticker.toMedia(), it.needsRepainting, sticker.emoji)
            }
        }
        _state.update { it + found }
    }

    // I numeri dei file valgono per un solo accesso.
    internal fun clear() {
        synchronized(asked) { asked.clear() }
        _state.value = emptyMap()
    }

    private companion object {
        const val MAX_REQUEST = 200
    }
}
