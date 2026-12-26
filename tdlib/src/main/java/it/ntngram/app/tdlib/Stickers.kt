package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

// Uno sticker da scegliere: il disegno, l'emoji che rappresenta e il pacchetto da cui viene.
class StickerItem internal constructor(internal val sticker: TdApi.Sticker) {
    val media: Media = sticker.toMedia()
    val emoji: String get() = sticker.emoji
}

// Un pacchetto di sticker. Nell'elenco dei propri pacchetti stickers è vuoto: si carica con pack().
class StickerPack(
    val id: Long,
    val title: String,
    val size: Int,
    val installed: Boolean,
    // Il disegno che rappresenta il pacchetto nella riga in alto.
    val cover: Media?,
    val stickers: List<StickerItem> = emptyList(),
)

// Gli sticker dell'account: recenti, preferiti, pacchetti installati e ricerca.
class Stickers internal constructor(private val client: () -> Client, private val fileStore: FileStore) {

    suspend fun recent(): List<StickerItem> = client().query(TdApi.GetRecentStickers(false)).stickers.items()

    suspend fun favorites(): List<StickerItem> = client().query(TdApi.GetFavoriteStickers()).stickers.items()

    // I pacchetti installati, nell'ordine scelto dall'utente.
    suspend fun packs(): List<StickerPack> =
        client().query(TdApi.GetInstalledStickerSets(TdApi.StickerTypeRegular())).sets.map { it.toPack() }

    suspend fun pack(id: Long): StickerPack = with(client().query(TdApi.GetStickerSet(id))) {
        val items = stickers.items()
        StickerPack(id, title, items.size, isInstalled && !isArchived, items.firstOrNull()?.media, items)
    }

    // Tra gli sticker dell'account: per emoji o parola, più i pacchetti con quel nome.
    suspend fun search(query: String, chatId: Long): List<StickerItem> {
        val type = TdApi.StickerTypeRegular()
        val byEmoji = runCatching { client().query(TdApi.GetStickers(type, query, 100, chatId)).stickers.items() }
        val byName = runCatching {
            client().query(TdApi.SearchInstalledStickerSets(type, query, 5)).sets.flatMap { pack(it.id).stickers }
        }
        // Se falliscono tutte e due le ricerche lo si dice, invece di mostrare "nessuno sticker".
        if (byEmoji.isFailure && byName.isFailure) byEmoji.getOrThrow()
        return (byEmoji.getOrDefault(emptyList()) + byName.getOrDefault(emptyList())).distinctBy { it.media.fileId }
    }

    // Aggiunge il pacchetto a quelli dell'account (vale per tutte le app Telegram dell'utente).
    suspend fun install(id: Long) {
        client().query(TdApi.ChangeStickerSet(id, true, false))
    }

    private fun Array<TdApi.Sticker>.items(): List<StickerItem> {
        forEach { fileStore.put(*it.files()) }
        return map { StickerItem(it) }
    }

    private fun TdApi.StickerSetInfo.toPack(): StickerPack {
        val first = covers.firstOrNull()
        first?.let { fileStore.put(*it.files()) }
        return StickerPack(id, title, size, isInstalled && !isArchived, first?.toMedia())
    }
}

internal fun TdApi.Sticker.files(): Array<TdApi.File?> = arrayOf(thumbnail?.file, sticker)

internal fun TdApi.Sticker.toMedia(): Media {
    val mime = when (format) {
        is TdApi.StickerFormatTgs -> Media.STICKER_TGS
        is TdApi.StickerFormatWebm -> Media.STICKER_WEBM
        else -> Media.STICKER_WEBP
    }
    return Media(thumbnail.imageFile()?.id, sticker.id, null, width, height, 0, "", mime, sticker.size, stickerSetId = setId)
}
