package it.ntngram.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import it.ntngram.app.tdlib.AvatarPhoto
import android.graphics.drawable.Icon
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import it.ntngram.app.designsystem.emojiInColor
import it.ntngram.app.tdlib.NotificationMessage
import it.ntngram.app.tdlib.StyleKind
import android.app.Person
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.os.Looper
import it.ntngram.app.tdlib.ChatNotifications
import it.ntngram.app.tdlib.Diag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

internal const val CHANNEL_MESSAGES = "messaggi"
private const val MESSAGE_TAG = "chat"
private const val SUMMARY_TAG = "riepilogo"
private const val GROUP_KEY = "messaggi-ntngram"
private const val EXTRA_GROUP_IDS = "gruppi"
private const val EXTRA_MAX_IDS = "ultime"
private const val EXTRA_GROUP_ID = "gruppo"
private const val EXTRA_MAX_ID = "ultima"
private const val EXTRA_MESSAGE_IDS = "messaggi"
private const val EXTRA_REPLY_TO = "risposta_a"
private const val EXTRA_IS_GROUP = "gruppo_di_persone"
private const val KEY_REPLY = "risposta"
private const val ACTION_REPLY = "it.ntngram.app.RISPONDI"
private const val ACTION_MARK_READ = "it.ntngram.app.LETTO"
const val EXTRA_CHAT_ID = "chat"
const val EXTRA_TOPIC_ID = "argomento"
const val EXTRA_FOCUS_MESSAGE = "messaggio_da_aprire"

fun createMessageChannels(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(
        NotificationChannel(CHANNEL_MESSAGES, tr(R.string.messaggi_2), NotificationManager.IMPORTANCE_HIGH),
    )
    // La categoria della vecchia notifica fissa non serve più.
    manager.deleteNotificationChannel("collegamento")
}

// Apre l'app sulla chat indicata (notifiche e scorciatoie).
fun openChatIntent(context: Context, chatId: Long, topicId: Int = 0, messageId: Long = 0L): Intent =
    Intent(context, MainActivity::class.java)
        .putExtra(EXTRA_CHAT_ID, chatId)
        .putExtra(EXTRA_TOPIC_ID, topicId)
        .putExtra(EXTRA_FOCUS_MESSAGE, messageId)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

// Mostra le notifiche dei messaggi che TDLib prepara e accende la Glyph Matrix. Vive quanto il
// processo dell'app, che Android risveglia a ogni push di Firebase (Push.kt).
class NotificationHost(private val app: NtnGramApp) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false
    private lateinit var notifier: MessageNotifier
    // Aperta solo quando serve: chi non usa la Glyph Matrix non la tocca mai.
    private var glyphs: GlyphDisplay? = null

    @Synchronized
    fun start() {
        if (started) return
        started = true
        createMessageChannels(app)
        Diag.log("Glyph: telefono compatibile: $glyphMatrixSupported, chat scelte: ${app.glyph.chats.value.size}")
        val telegram = app.telegram
        // Un messaggio nuovo da una chat scelta nella sua scheda accende l'iniziale sul retro.
        notifier = MessageNotifier(app) { group ->
            val chosen = group.chatId in app.glyph.chats.value
            Diag.log("Glyph: messaggio dalla chat ${group.chatId}, scelta: $chosen, matrice aperta: ${glyphs != null}")
            if (chosen && !app.mute.isMuted() && !app.saver.on.value) glyphs?.showInitial(group.chatId, group.chatTitle, app.glyph.seconds.value, glyphPhoto(group.chatPhoto))
        }
        scope.launch {
            app.notificationsSetting.hideOnLock.drop(1).collect { notifier.lockChanged() }
        }
        // Quando una foto di profilo finisce di scaricarsi, le notifiche in attesa si aggiornano con la foto.
        scope.launch { telegram.files.collect { notifier.avatarsArrived() } }
        scope.launch {
            // Con le notifiche spente nelle impostazioni non si mostra niente.
            combine(telegram.notifications, app.notificationsSetting.enabled) { groups, on ->
                if (on) groups else emptyMap()
            }.collect { groups ->
                if (groups.isNotEmpty()) NotificationCheck.fromTelegram(groups.size)
                // Un errore su una notifica non deve fermare quelle che arrivano dopo.
                try {
                    notifier.show(groups)
                } catch (e: Exception) {
                    NotificationCheck.failed("notifica", e)
                }
                try {
                    followNotifications(groups)
                } catch (e: Exception) {
                    NotificationCheck.failed("Glyph", e)
                }
            }
        }
        // Con "Silenzia" acceso il retro resta spento: niente iniziali nuove, e si toglie quella accesa.
        scope.launch {
            app.mute.until.collect { if (app.mute.isMuted()) glyphs?.clear() }
        }
        // Lo stesso con "Risparmio batteria".
        scope.launch {
            app.saver.on.collect { if (it) glyphs?.clear() }
        }
        // La matrice si apre appena una chat la usa, così è già pronta quando arriva il messaggio.
        scope.launch {
            combine(app.glyph.chats, app.saver.on) { chats, saver -> chats.isNotEmpty() && !saver }
                .collect { if (it) openGlyphs() }
        }
    }

    // Con "finché c'è la notifica", letta o scartata la notifica l'iniziale si spegne,
    // o passa alla chat scelta con la notifica più recente.
    private fun followNotifications(groups: Map<Int, ChatNotifications>) {
        if (app.glyph.seconds.value != 0) return
        val display = glyphs ?: return
        val shown = display.shown()
        if (shown != null && groups.values.none { it.chatId == shown }) {
            display.hide(shown)
            if (app.mute.isMuted() || app.saver.on.value) return
            groups.values
                .filter { it.chatId in app.glyph.chats.value }
                .maxByOrNull { it.messages.lastOrNull()?.date ?: 0 }
                ?.let { display.showInitial(it.chatId, it.chatTitle, 0, glyphPhoto(it.chatPhoto)) }
        }
    }

    // La foto della chat per la Glyph, se l'utente ha scelto "Foto di profilo" e il file è già sul telefono.
    // Se manca si chiede a TDLib e per questa volta resta l'iniziale.
    private fun glyphPhoto(photo: AvatarPhoto?): String? {
        if (photo == null || !app.glyph.photo.value) return null
        val path = app.telegram.files.value[photo.fileId]?.path
        if (path == null) app.telegram.download(photo.fileId, 16)
        return path
    }

    @Synchronized
    private fun openGlyphs() {
        if (glyphs == null && glyphMatrixSupported) {
            Diag.log("Glyph: apro la matrice")
            glyphs = runCatching { GlyphDisplay(app).also { it.start() } }
                .onFailure { NotificationCheck.failed("Glyph", it) }
                .getOrNull()
        }
    }
}

// Una notifica "conversazione" di Android per ogni gruppo di notifiche di TDLib.
private class MessageNotifier(
    private val app: NtnGramApp,
    private val onNewMessage: (ChatNotifications) -> Unit,
) {

    private val context: Context = app
    // Le foto già pronte, tonde, per id del file; e quelle richieste a TDLib e non ancora arrivate.
    private val avatarBitmaps = HashMap<Int, Bitmap>()
    private val wanted = HashSet<Int>()

    private val manager = context.getSystemService(NotificationManager::class.java)
    private val shortcuts = context.getSystemService(ShortcutManager::class.java)
    private var shown = emptyMap<Int, ChatNotifications>()

    @Synchronized
    fun show(groups: Map<Int, ChatNotifications>) {
        (shown.keys - groups.keys).forEach { manager.cancel(MESSAGE_TAG, it) }
        groups.values.forEach { group ->
            val before = shown[group.groupId]
            if (before == null) pushShortcut(group)
            if (before != group) post(group)
            if (group.alert && before?.messages?.lastOrNull()?.id != group.messages.lastOrNull()?.id) onNewMessage(group)
        }
        shown = groups
        postSummary(groups)
    }

    private var summarySignature: List<Any>? = null

    // A schermo bloccato: se l'utente lo ha scelto, al posto del testo c'è "Nuovo messaggio".
    private fun Notification.Builder.lockScreen(): Notification.Builder {
        if (!app.notificationsSetting.hideOnLock.value) return setVisibility(Notification.VISIBILITY_PRIVATE)
        val hidden = Notification.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("NTN-Gram")
            .setContentText(tr(R.string.nuovo_messaggio))
            .build()
        return setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(hidden)
    }

    // L'interruttore "Nascondi il testo a schermo bloccato" è cambiato: si riscrivono le notifiche in corso, senza suonare.
    fun lockChanged() {
        shown.values.forEach { post(it.copy(alert = false)) }
        summarySignature = null
        postSummary(shown)
    }

    // Un solo riepilogo per tutte le notifiche dei messaggi: "N nuovi messaggi da M chat".
    // Non suona mai (suonano le singole chat); sparisce quando non resta nessuna notifica.
    private fun postSummary(groups: Map<Int, ChatNotifications>) {
        if (groups.isEmpty()) {
            if (summarySignature != null) manager.cancel(SUMMARY_TAG, SUMMARY_ID)
            summarySignature = null
            return
        }
        val messages = groups.values.sumOf { it.messages.size }
        // Gli argomenti dello stesso gruppo contano come una sola chat.
        val chats = groups.values.map { it.chatId }.distinct().size
        val newest = groups.values.sortedByDescending { it.messages.lastOrNull()?.date ?: 0 }
        val signature = listOf(messages, chats, newest.map { it.chatTitle to it.messages.lastOrNull()?.id })
        if (signature == summarySignature) return
        summarySignature = signature
        val news = if (messages == 1) tr(R.string.n1_nuovo_messaggio) else tr(R.string.nuovi_messaggi, messages)
        val title = if (chats == 1) tr(R.string.da_1_chat_2, news) else tr(R.string.da_chat_2, news, chats)
        val inbox = Notification.InboxStyle().setBigContentTitle(title)
        newest.take(6).forEach { group ->
            val last = group.messages.lastOrNull()
            val text = when {
                last == null || !last.showPreview -> tr(R.string.nuovo_messaggio)
                else -> describe(last.kind, maskSpoilers(last.text, last.styles))
            }
            inbox.addLine("${group.chatTitle}: $text")
        }
        val notification = Notification.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setStyle(inbox)
            .setGroup(GROUP_KEY)
            .setGroupSummary(true)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .lockScreen()
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    SUMMARY_REQUEST,
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            // Scartare il riepilogo scarta tutte le chat.
            .setDeleteIntent(
                PendingIntent.getBroadcast(
                    context,
                    SUMMARY_REQUEST,
                    Intent(context, DismissReceiver::class.java)
                        .putExtra(EXTRA_GROUP_IDS, groups.keys.toIntArray())
                        .putExtra(EXTRA_MAX_IDS, groups.values.map { g -> g.messages.maxOf { it.id } }.toIntArray()),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        manager.notify(SUMMARY_TAG, SUMMARY_ID, notification)
        Diag.log("Riepilogo: $messages messaggi da $chats chat")
    }

    // La foto di profilo come icona tonda; null se è spenta nelle impostazioni o non è ancora scaricata
    // (in quel caso la si chiede e la notifica si aggiorna appena arriva).
    private fun avatar(photo: AvatarPhoto?): Icon? {
        if (photo == null || !app.avatars.photos.value) return null
        avatarBitmaps[photo.fileId]?.let { return Icon.createWithBitmap(it) }
        val path = app.telegram.files.value[photo.fileId]?.path
        if (path == null) {
            if (wanted.add(photo.fileId)) app.telegram.download(photo.fileId, 32)
            return null
        }
        val bitmap = roundBitmap(path) ?: return null
        avatarBitmaps[photo.fileId] = bitmap
        return Icon.createWithBitmap(bitmap)
    }

    private fun roundBitmap(path: String): Bitmap? {
        val source = BitmapFactory.decodeFile(path) ?: return null
        val side = minOf(source.width, source.height)
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = BitmapShader(
            Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side),
            Shader.TileMode.CLAMP,
            Shader.TileMode.CLAMP,
        )
        Canvas(out).drawCircle(side / 2f, side / 2f, side / 2f, paint)
        return out
    }

    // Una foto richiesta è arrivata: le notifiche mostrate si rifanno con la foto, senza far suonare.
    @Synchronized
    fun avatarsArrived() {
        if (wanted.isEmpty()) return
        val files = app.telegram.files.value
        val ready = wanted.filter { files[it]?.path != null }
        if (ready.isEmpty()) return
        wanted.removeAll(ready.toSet())
        shown.values.forEach { group ->
            pushShortcut(group)
            post(group.copy(alert = false))
        }
    }

    @Synchronized
    fun clear() {
        shown.keys.forEach { manager.cancel(MESSAGE_TAG, it) }
        manager.cancel(SUMMARY_TAG, SUMMARY_ID)
        summarySignature = null
        shown = emptyMap()
    }

    // Android mette le notifiche tra le conversazioni solo se la chat ha una scorciatoia.
    private fun pushShortcut(group: ChatNotifications) {
        try {
            shortcuts.pushDynamicShortcut(
                ShortcutInfo.Builder(context, shortcutId(group))
                    .setShortLabel(group.chatTitle)
                    .setLongLived(true)
                    .apply { avatar(group.chatPhoto)?.let { setIcon(it) } }
                    .setPerson(Person.Builder().setName(group.chatTitle).setKey(shortcutId(group)).build())
                    .setIntent(openChatIntent(context, group.chatId).setAction(Intent.ACTION_VIEW))
                    .build(),
            )
        } catch (e: IllegalStateException) {
            // Troppe scorciatoie in poco tempo: la notifica esce comunque, solo non tra le conversazioni.
        }
    }

    // Il messaggio da raggiungere toccando la notifica: quello solo, la reazione o la menzione; con più
    // messaggi normali 0, cioè il primo non letto della chat.
    private fun focusMessage(group: ChatNotifications): Long {
        val known = group.messages.filter { it.messageId != 0L }
        known.firstOrNull { it.reaction.isNotEmpty() || it.mention }?.let { return it.messageId }
        return if (known.size == 1 && group.messages.size == 1) known.first().messageId else 0L
    }

    private fun post(original: ChatNotifications) {
        // Con "Silenzia" acceso (widget) le notifiche si vedono ma non suonano né vibrano.
        val group = if (original.alert && app.mute.isMuted()) original.copy(alert = false) else original
        Diag.log("Notifica gruppo ${group.groupId} (chat ${group.chatId}): ${group.messages.size} messaggi, suona ${group.alert}")
        // Nei gruppi con argomenti il titolo dice anche l'argomento; se i messaggi sono di
        // argomenti diversi, il nome dell'argomento sta accanto a chi scrive.
        val topicIds = group.messages.map { it.topicId }.distinct()
        val oneTopic = if (topicIds.size == 1) group.messages.last().topicName.takeIf { it.isNotEmpty() } else null
        val title = if (oneTopic != null) "${group.chatTitle} › $oneTopic" else group.chatTitle
        val style = Notification.MessagingStyle(Person.Builder().setName(tr(R.string.tu)).build())
            .setConversationTitle(if (group.isGroupChat) title else null)
            .setGroupConversation(group.isGroupChat)
        group.messages.forEach { message ->
            val sender = message.senderId?.let {
                val name = if (oneTopic == null && message.topicName.isNotEmpty()) {
                    "${message.senderName} · ${message.topicName}"
                } else {
                    message.senderName
                }
                Person.Builder().setName(name).setKey(it.toString()).setIcon(avatar(message.senderPhoto)).build()
            }
            style.addMessage(Notification.MessagingStyle.Message(notificationText(message), message.date * 1000L, sender))
        }
        val last = group.messages.last()
        val notification = Notification.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setStyle(style)
            .setShortcutId(shortcutId(group))
            .apply { avatar(group.chatPhoto ?: last.senderPhoto)?.let { setLargeIcon(it) } }
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setWhen(last.date * 1000L)
            .setShowWhen(true)
            .setAutoCancel(true)
            // Suona solo quando arriva un messaggio nuovo, non quando se ne toglie uno letto
            // né quando all'avvio TDLib ripropone le notifiche ancora attive.
            .setOnlyAlertOnce(!group.alert)
            .lockScreen()
            // Tutte le chat stanno nello stesso gruppo del riepilogo. Il riepilogo non suona mai:
            // suona la singola chat, a meno che sia silenziosa (allora suonerebbe solo il riepilogo, cioè niente).
            .setGroup(GROUP_KEY)
            .setGroupAlertBehavior(if (group.alert) Notification.GROUP_ALERT_CHILDREN else Notification.GROUP_ALERT_SUMMARY)
            .addAction(replyAction(group, topicIds, last))
            .addAction(markReadAction(group, topicIds, last))
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    group.groupId,
                    // Con messaggi di un solo argomento si apre l'argomento, altrimenti il gruppo.
                    openChatIntent(context, group.chatId, if (topicIds.size == 1) last.topicId else 0, focusMessage(group)),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .setDeleteIntent(
                PendingIntent.getBroadcast(
                    context,
                    group.groupId,
                    Intent(context, DismissReceiver::class.java)
                        .putExtra(EXTRA_GROUP_ID, group.groupId)
                        .putExtra(EXTRA_MAX_ID, last.id),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        manager.notify(MESSAGE_TAG, group.groupId, notification)
        NotificationCheck.shown(group.chatTitle)
    }

    // Il testo con grassetto, corsivo e così via; gli spoiler diventano puntini.
    private fun notificationText(message: NotificationMessage): CharSequence {
        if (message.reaction.isNotEmpty()) {
            if (!message.showPreview) return tr(R.string.nuova_reazione)
            val original = message.text.replace('\n', ' ').take(80)
            val reaction = emojiInColor(message.reaction)
            return if (original.isBlank()) tr(R.string.ha_reagito, reaction) else tr(R.string.ha_reagito_a, reaction, original)
        }
        if (!message.showPreview) return tr(R.string.nuovo_messaggio)
        val masked = maskSpoilers(message.text, message.styles)
        val full = describe(message.kind, masked)
        if (message.styles.isEmpty()) return full
        val shift = describeShift(message.kind, message.text)
        val result = SpannableStringBuilder(full)
        message.styles.forEach { span ->
            val start = (span.start + shift).coerceIn(0, full.length)
            val end = (span.end + shift).coerceIn(0, full.length)
            if (start >= end) return@forEach
            val what: Any? = when (span.kind) {
                StyleKind.Bold -> StyleSpan(Typeface.BOLD)
                StyleKind.Italic, StyleKind.Quote -> StyleSpan(Typeface.ITALIC)
                StyleKind.Underline -> UnderlineSpan()
                StyleKind.Strike -> StrikethroughSpan()
                StyleKind.Code, StyleKind.Pre -> TypefaceSpan("monospace")
                StyleKind.Spoiler -> null
            }
            if (what != null) result.setSpan(what, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return result
    }

    // I dati che servono alle due azioni: dove si trova la conversazione e quali messaggi sono arrivati.
    private fun actionIntent(action: String, receiver: Class<*>, group: ChatNotifications, topicIds: List<Int>, last: NotificationMessage): Intent =
        Intent(context, receiver)
            .setAction(action)
            .putExtra(EXTRA_GROUP_ID, group.groupId)
            .putExtra(EXTRA_MAX_ID, last.id)
            .putExtra(EXTRA_CHAT_ID, group.chatId)
            .putExtra(EXTRA_TOPIC_ID, if (topicIds.size == 1) last.topicId else 0)
            .putExtra(EXTRA_MESSAGE_IDS, group.messages.map { it.messageId }.filter { it != 0L }.toLongArray())
            .putExtra(EXTRA_REPLY_TO, if (group.isGroupChat) last.messageId else 0L)
            .putExtra(EXTRA_IS_GROUP, group.isGroupChat)

    private fun replyAction(group: ChatNotifications, topicIds: List<Int>, last: NotificationMessage): Notification.Action {
        // Chi risponde scrive nella notifica: l'intento deve poter essere completato, quindi è modificabile.
        val intent = PendingIntent.getBroadcast(
            context,
            group.groupId,
            actionIntent(ACTION_REPLY, ReplyReceiver::class.java, group, topicIds, last),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        return Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_notification), tr(R.string.rispondi), intent)
            .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel(tr(R.string.rispondi)).build())
            .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
            .setAllowGeneratedReplies(false)
            .build()
    }

    private fun markReadAction(group: ChatNotifications, topicIds: List<Int>, last: NotificationMessage): Notification.Action {
        val intent = PendingIntent.getBroadcast(
            context,
            group.groupId,
            actionIntent(ACTION_MARK_READ, MarkReadReceiver::class.java, group, topicIds, last),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_notification), tr(R.string.segna_come_letto), intent)
            .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .build()
    }

    private fun shortcutId(group: ChatNotifications) = "chat-${group.chatId}"
}

// Notifica scartata con uno swipe: TDLib non la ripropone.
class DismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Il riepilogo scartato: tutte le chat che c'erano.
        val groupIds = intent.getIntArrayExtra(EXTRA_GROUP_IDS)
        if (groupIds != null) {
            val maxIds = intent.getIntArrayExtra(EXTRA_MAX_IDS) ?: IntArray(0)
            val telegram = (context.applicationContext as NtnGramApp).telegram
            groupIds.forEachIndexed { i, id -> telegram.dismissNotifications(id, maxIds.getOrElse(i) { Int.MAX_VALUE }) }
            return
        }
        val groupId = intent.getIntExtra(EXTRA_GROUP_ID, 0)
        if (groupId == 0) return
        (context.applicationContext as NtnGramApp).telegram
            .dismissNotifications(groupId, intent.getIntExtra(EXTRA_MAX_ID, 0))
    }
}

// "Segna come letto" dalla notifica. La rete di TDLib è spenta in background: si accende il tempo
// di comunicare la lettura a Telegram.
class MarkReadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as NtnGramApp
        val groupId = intent.getIntExtra(EXTRA_GROUP_ID, 0)
        val pending = goAsync()
        app.network.acquire("segna come letto")
        app.telegram.markNotificationRead(
            intent.getLongExtra(EXTRA_CHAT_ID, 0),
            intent.getIntExtra(EXTRA_TOPIC_ID, 0),
            intent.getLongArrayExtra(EXTRA_MESSAGE_IDS) ?: LongArray(0),
            groupId,
            intent.getIntExtra(EXTRA_MAX_ID, 0),
        ) {
            context.getSystemService(NotificationManager::class.java).cancel(MESSAGE_TAG, groupId)
            app.network.release(READ_GRACE_MS, tr(R.string.segnato_come_letto))
            pending.finish()
        }
    }
}

// "Rispondi" dalla notifica: il testo scritto nella notifica diventa un messaggio nella stessa chat (e argomento).
class ReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as NtnGramApp
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_REPLY)?.toString()?.trim()
        val groupId = intent.getIntExtra(EXTRA_GROUP_ID, 0)
        val manager = context.getSystemService(NotificationManager::class.java)
        if (text.isNullOrEmpty()) {
            manager.cancel(MESSAGE_TAG, groupId)
            return
        }
        val pending = goAsync()
        app.network.acquire("risposta dalla notifica")
        app.telegram.replyFromNotification(
            chatId = intent.getLongExtra(EXTRA_CHAT_ID, 0),
            topicId = intent.getIntExtra(EXTRA_TOPIC_ID, 0),
            replyToId = intent.getLongExtra(EXTRA_REPLY_TO, 0),
            text = text,
            messageIds = intent.getLongArrayExtra(EXTRA_MESSAGE_IDS) ?: LongArray(0),
            groupId = groupId,
            maxNotificationId = intent.getIntExtra(EXTRA_MAX_ID, 0),
        ) { sent ->
            Diag.log("Risposta dalla notifica ${if (sent) "inviata" else "non inviata"}")
            manager.cancel(MESSAGE_TAG, groupId)
            if (!sent) {
                android.os.Handler(Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(context, tr(R.string.risposta_non_inviata), android.widget.Toast.LENGTH_LONG).show()
                }
            }
            // Il messaggio parte quando c'è la rete: la si tiene accesa ancora un po'.
            app.network.release(REPLY_GRACE_MS, tr(R.string.risposta_inviata))
            pending.finish()
        }
    }
}

private const val SUMMARY_ID = 1

// Le azioni del riepilogo: un numero che nessuna chat può avere (i gruppi di TDLib partono da 1),
// altrimenti il riepilogo prenderebbe il posto delle azioni della chat con lo stesso numero.
private const val SUMMARY_REQUEST = -1
private const val READ_GRACE_MS = 3_000L
private const val REPLY_GRACE_MS = 10_000L
