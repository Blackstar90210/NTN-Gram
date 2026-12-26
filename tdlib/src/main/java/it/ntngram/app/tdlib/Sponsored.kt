package it.ntngram.app.tdlib

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

// Gli annunci ufficiali di Telegram, che le app devono mostrare (termini API, punto 3.3). Li sceglie
// Telegram. Un annuncio non è un messaggio: non entra mai tra i messaggi della conversazione, così non
// conta tra i non letti e non si può citare, inoltrare o scegliere.

// A quale annuncio si riferiscono vista, tocco e segnalazione.
sealed interface AdRef {
    data class InChat(val chatId: Long, val id: Long) : AdRef
    data class InVideo(val id: Long) : AdRef
}

data class Ad(
    val ref: AdRef,
    // Etichetta "Consigliato" al posto di "Sponsorizzato".
    val recommended: Boolean,
    val canReport: Boolean,
    val title: String,
    val text: String,
    // Solo indirizzi e @nomi: sono i soli pezzi del testo che si toccano.
    val links: List<TextLink>,
    val styles: List<TextStyleSpan>,
    val kind: ContentKind,
    // Foto, video o GIF dell'annuncio, da scaricare per intero prima di mostrarlo.
    val media: Media?,
    val button: String,
    val colorId: Int,
    val url: String,
    val logo: Media?,
    // Chi paga l'annuncio e altre informazioni; vuoti se Telegram non ne dà.
    val sponsorInfo: String,
    val additionalInfo: String,
)

// between: quanti messaggi almeno tra un annuncio e l'altro; 0 = uno solo, dopo l'ultimo messaggio.
data class ChatAds(val items: List<Ad> = emptyList(), val between: Int = 0)

class VideoAd(val ad: Ad, val minSeconds: Int, val maxSeconds: Int)

// I tempi sono secondi di riproduzione: in pausa non scorrono.
class VideoAds(val items: List<VideoAd>, val startDelay: Int, val betweenDelay: Int)

class ReportChoice(val id: ByteArray, val text: String)

sealed interface AdReport {
    data object Sent : AdReport
    // Troppo vecchio, o Telegram non lo trova più.
    data object Expired : AdReport
    // Telegram chiede il motivo, anche più volte di seguito.
    class Choose(val title: String, val options: List<ReportChoice>) : AdReport
    // Telegram non mostrerà più annunci a questo account.
    data object Hidden : AdReport
    data object NeedsPremium : AdReport
    data object Failed : AdReport
}

// I colori di Telegram, per tema (0xRRGGBB). Quelli da 0 a 6 non arrivano da TDLib: li sceglie l'app.
data class AccentColor(val light: Int, val dark: Int)

internal class AccentColors {
    private val _state = MutableStateFlow<Map<Int, AccentColor>>(emptyMap())
    val state: StateFlow<Map<Int, AccentColor>> = _state.asStateFlow()

    fun set(update: TdApi.UpdateAccentColors) {
        _state.value = update.colors.mapNotNull { color ->
            val light = color.lightThemeColors.firstOrNull() ?: return@mapNotNull null
            color.id to AccentColor(light, color.darkThemeColors.firstOrNull() ?: light)
        }.toMap()
    }
}

private fun adLinks(text: TdApi.FormattedText?): List<TextLink> =
    text?.links().orEmpty().filter { it.kind == LinkKind.Url || it.kind == LinkKind.Mention }

internal fun TdApi.SponsoredMessage.toAd(chatId: Long, fileStore: FileStore): Ad {
    val (kind, text) = content.describe()
    fileStore.put(*content.files())
    fileStore.put(*sponsor.photo?.sizes.orEmpty().map { it.photo }.toTypedArray())
    return Ad(
        ref = AdRef.InChat(chatId, messageId),
        recommended = isRecommended,
        canReport = canBeReported,
        title = title,
        text = text,
        links = adLinks(content.formattedText()),
        styles = content.formattedText()?.styles().orEmpty(),
        kind = kind,
        media = content.media(),
        button = buttonText,
        colorId = accentColorId,
        url = sponsor.url,
        logo = sponsor.photo?.toMedia(),
        sponsorInfo = sponsor.info,
        additionalInfo = additionalInfo,
    )
}

private fun TdApi.VideoMessageAdvertisement.toVideoAd() = VideoAd(
    Ad(
        ref = AdRef.InVideo(uniqueId),
        recommended = false,
        canReport = canBeReported,
        title = title,
        text = text,
        links = emptyList(),
        styles = emptyList(),
        kind = ContentKind.Text,
        media = null,
        button = "",
        colorId = 0,
        url = sponsor.url,
        logo = null,
        sponsorInfo = sponsor.info,
        additionalInfo = additionalInfo,
    ),
    minSeconds = minDisplayDuration,
    maxSeconds = maxDisplayDuration,
)

// Gli annunci del video di un messaggio; null se il messaggio non ne prevede.
internal suspend fun Client.videoAds(chatId: Long, messageId: Long): VideoAds? {
    if (!query(TdApi.GetMessageProperties(chatId, messageId)).canGetVideoAdvertisements) return null
    val found = query(TdApi.GetVideoMessageAdvertisements(chatId, messageId))
    if (found.advertisements.isEmpty()) return null
    return VideoAds(found.advertisements.map { it.toVideoAd() }, found.startDelay, found.betweenDelay)
}

// Da chiamare solo quando tutto il testo dell'annuncio è sullo schermo. La fonte indicata è quella che
// TDLib pretende per gli annunci; senza "forza la lettura" non può segnare letto nulla.
internal fun Client.adViewed(ref: AdRef) {
    val request = when (ref) {
        is AdRef.InChat -> TdApi.ViewMessages(ref.chatId, longArrayOf(ref.id), TdApi.MessageSourceChatHistory(), false)
        is AdRef.InVideo -> TdApi.ViewVideoMessageAdvertisement(ref.id)
    }
    send(request) {}
}

internal fun Client.adClicked(ref: AdRef, media: Boolean, fullscreen: Boolean) {
    val request = when (ref) {
        is AdRef.InChat -> TdApi.ClickChatSponsoredMessage(ref.chatId, ref.id, media, fullscreen)
        is AdRef.InVideo -> TdApi.ClickVideoMessageAdvertisement(ref.id)
    }
    send(request) {}
}

// option: il motivo scelto; vuoto la prima volta, e allora Telegram risponde con i motivi.
internal suspend fun Client.reportAd(ref: AdRef, option: ByteArray): AdReport = try {
    val result = when (ref) {
        is AdRef.InChat -> query(TdApi.ReportChatSponsoredMessage(ref.chatId, ref.id, option))
        is AdRef.InVideo -> query(TdApi.ReportVideoMessageAdvertisement(ref.id, option))
    }
    when (result) {
        is TdApi.ReportSponsoredResultOk -> AdReport.Sent
        is TdApi.ReportSponsoredResultOptionRequired -> AdReport.Choose(result.title, result.options.map { ReportChoice(it.id, it.text) })
        is TdApi.ReportSponsoredResultAdsHidden -> AdReport.Hidden
        is TdApi.ReportSponsoredResultPremiumRequired -> AdReport.NeedsPremium
        is TdApi.ReportSponsoredResultFailed -> AdReport.Expired
        else -> AdReport.Failed
    }
} catch (e: TelegramException) {
    Diag.log("Segnalazione di un annuncio non riuscita: ${e.code}")
    AdReport.Failed
}
