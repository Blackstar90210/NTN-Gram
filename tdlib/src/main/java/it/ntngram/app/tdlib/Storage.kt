package it.ntngram.app.tdlib

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

// Le categorie di file che la schermata Dati e memoria mostra e che si possono pulire.
enum class StorageKind { Photos, Videos, Voice, Documents }

// files: tutti i file scaricati; kinds: la parte di ciascuna categoria; database: chat e messaggi.
// Quello che non è in nessuna categoria (stickers, miniature, foto profilo) è files meno la somma.
data class StorageUsage(val kinds: Map<StorageKind, Long>, val files: Long, val database: Long) {
    val other: Long get() = (files - kinds.values.sum()).coerceAtLeast(0)
}

// Reti per cui TDLib tiene impostazioni di download automatico separate.
enum class DownloadNetwork { WiFi, Mobile, Roaming }

private fun StorageKind.fileTypes(): List<TdApi.FileType> = when (this) {
    StorageKind.Photos -> listOf(TdApi.FileTypePhoto())
    StorageKind.Videos -> listOf(TdApi.FileTypeVideo(), TdApi.FileTypeVideoNote(), TdApi.FileTypeAnimation())
    StorageKind.Voice -> listOf(TdApi.FileTypeVoiceNote(), TdApi.FileTypeAudio())
    StorageKind.Documents -> listOf(TdApi.FileTypeDocument())
}

private fun TdApi.FileType.kind(): StorageKind? = when (this) {
    is TdApi.FileTypePhoto -> StorageKind.Photos
    is TdApi.FileTypeVideo, is TdApi.FileTypeVideoNote, is TdApi.FileTypeAnimation -> StorageKind.Videos
    is TdApi.FileTypeVoiceNote, is TdApi.FileTypeAudio -> StorageKind.Voice
    is TdApi.FileTypeDocument -> StorageKind.Documents
    else -> null
}

internal suspend fun Client.storageUsage(): StorageUsage {
    val fast = query(TdApi.GetStorageStatisticsFast())
    val full = query(TdApi.GetStorageStatistics(0))
    val kinds = StorageKind.entries.associateWith { 0L }.toMutableMap()
    full.byChat.forEach { chat ->
        chat.byFileType.forEach { type ->
            type.fileType.kind()?.let { kinds[it] = (kinds[it] ?: 0L) + type.size }
        }
    }
    return StorageUsage(kinds, fast.filesSize.coerceAtLeast(full.size), fast.databaseSize)
}

// Toglie dal telefono i file delle categorie scelte che sono più grandi del limite o più vecchi
// del tempo indicato (0 e 0 = tutti). I messaggi restano su Telegram: i file si riscaricano al tocco.
// I file scaricati nell'ultima ora (nell'ultimo minuto se si pulisce tutto) non si toccano, perché potrebbero essere in uso.
internal suspend fun Client.clearStorage(kinds: Collection<StorageKind>, keepBytes: Long, olderThanSeconds: Int) {
    query(
        TdApi.OptimizeStorage(
            keepBytes,
            olderThanSeconds,
            if (keepBytes == 0L && olderThanSeconds == 0) 0 else Int.MAX_VALUE,
            if (keepBytes == 0L && olderThanSeconds == 0) 60 else 3600,
            kinds.flatMap { it.fileTypes() }.toTypedArray(),
            LongArray(0),
            LongArray(0),
            true,
            0,
        ),
    )
}

// Livelli di download automatico, uguali per ogni rete.
// -1 = come Telegram (le impostazioni consigliate da Telegram), poi dal più prudente al più largo.
object DownloadLevel {
    const val TELEGRAM = -1
    const val NOTHING = 0
    const val PHOTOS = 1
    const val SMALL_FILES = 2
    const val VIDEOS = 3
}

internal suspend fun Client.setAutoDownload(network: DownloadNetwork, level: Int) {
    val presets = query(TdApi.GetAutoDownloadSettingsPresets())
    val base = presets.medium
    val settings = when (level) {
        DownloadLevel.TELEGRAM -> base
        DownloadLevel.NOTHING -> copyOf(base, enabled = false, photo = 0, video = 0, other = 0)
        DownloadLevel.PHOTOS -> copyOf(base, enabled = true, photo = 2_000_000, video = 0, other = 0)
        DownloadLevel.SMALL_FILES -> copyOf(base, enabled = true, photo = 2_000_000, video = 0, other = 3_000_000)
        else -> copyOf(base, enabled = true, photo = 2_000_000, video = 10_000_000, other = 3_000_000)
    }
    val type = when (network) {
        DownloadNetwork.WiFi -> TdApi.NetworkTypeWiFi()
        DownloadNetwork.Mobile -> TdApi.NetworkTypeMobile()
        DownloadNetwork.Roaming -> TdApi.NetworkTypeMobileRoaming()
    }
    query(TdApi.SetAutoDownloadSettings(settings, type))
}

// Download automatico a griglia: per ogni rete si sceglie se scaricare audio, immagini e video (fino a un peso).
// L'audio usa lo stesso limite "altri file" di TDLib, quindi comprende anche i documenti piccoli.
internal suspend fun Client.setAutoDownloadGrid(network: DownloadNetwork, audio: Boolean, images: Boolean, videoBytes: Long) {
    val base = query(TdApi.GetAutoDownloadSettingsPresets()).medium
    val settings = copyOf(
        base,
        enabled = audio || images || videoBytes > 0,
        photo = if (images) 10_000_000 else 0,
        video = videoBytes,
        other = if (audio) 5_000_000L else 0L,
    )
    val type = when (network) {
        DownloadNetwork.WiFi -> TdApi.NetworkTypeWiFi()
        DownloadNetwork.Mobile -> TdApi.NetworkTypeMobile()
        DownloadNetwork.Roaming -> TdApi.NetworkTypeMobileRoaming()
    }
    query(TdApi.SetAutoDownloadSettings(settings, type))
}

private fun copyOf(base: TdApi.AutoDownloadSettings, enabled: Boolean, photo: Int, video: Long, other: Long) =
    TdApi.AutoDownloadSettings(enabled, photo, video, other, base.videoUploadBitrate, false, false, false, base.useLessDataForCalls)
