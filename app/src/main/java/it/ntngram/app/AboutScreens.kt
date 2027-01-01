package it.ntngram.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import it.ntngram.app.designsystem.ChevronIcon
import it.ntngram.app.designsystem.DialogButton
import it.ntngram.app.designsystem.GroupedRows
import it.ntngram.app.designsystem.NothingRed
import it.ntngram.app.designsystem.NtnDialog
import it.ntngram.app.designsystem.NtnText
import it.ntngram.app.designsystem.NtnTheme
import it.ntngram.app.designsystem.OutsideIcon
import it.ntngram.app.designsystem.SectionLabel
import it.ntngram.app.designsystem.groupShape
import kotlinx.coroutines.delay

private const val GITHUB = "https://github.com/Blackstar90210/NTN-Gram"
internal const val CHANNEL = "ntngram"
internal const val CONTACT = "lucamaiolini@proton.me"

// Un riquadro di testo; le parti tra **doppi asterischi** sono in grassetto.
@Composable
private fun TextCard(text: String) {
    val colors = NtnTheme.colors
    val style = NtnTheme.type.body.copy(color = colors.text)
    val annotated: AnnotatedString = buildAnnotatedString {
        text.split("**").forEachIndexed { index, part ->
            if (index % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .background(colors.surface, groupShape(0, 0))
            .padding(16.dp),
    ) {
        BasicText(annotated, style = style)
    }
}

// Riga con titolo, spiegazione sotto, valore a destra e freccia; "outside" se porta fuori dall'app.
private data class AboutRow(val title: String, val detail: String? = null, val value: String? = null, val outside: Boolean = false, val onClick: () -> Unit)

@Composable
private fun AboutRows(rows: List<AboutRow>) {
    val colors = NtnTheme.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { index, row ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .androidxClip(groupShape(index, rows.lastIndex))
                    .background(colors.surface)
                    .clickable(role = Role.Button, onClick = row.onClick)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    NtnText(row.title, NtnTheme.type.body)
                    row.detail?.let { NtnText(it, NtnTheme.type.bodySmall, color = colors.textSecondary) }
                }
                row.value?.let {
                    Spacer(Modifier.width(12.dp))
                    NtnText(it, NtnTheme.type.bodySmall, color = colors.textSecondary, maxLines = 1)
                }
                Spacer(Modifier.width(8.dp))
                if (row.outside) OutsideIcon(colors.textSecondary, size = 20.dp) else ChevronIcon()
            }
        }
    }
}

private fun Modifier.androidxClip(shape: androidx.compose.ui.graphics.Shape): Modifier = this.then(Modifier.clip(shape))

// Quanti tocchi sull'icona aprono Manutenzione.
private const val BADGE_TAPS = 7

// L'icona dell'app su un cerchio. A ogni tocco se ne accende un pezzo, dall'alto; dopo l'ultimo
// si apre Manutenzione. Se ci si ferma, l'icona torna com'era.
@Composable
private fun AppBadge(onComplete: () -> Unit) {
    var taps by remember { mutableIntStateOf(0) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(taps) {
        if (taps > 0) {
            delay(2000)
            taps = 0
        }
    }
    val colors = NtnTheme.colors
    val icon = painterResource(R.drawable.ic_launcher_monochrome)
    Canvas(
        Modifier.size(72.dp).pointerInput(Unit) {
            detectTapGestures {
                taps++
                if (taps < BADGE_TAPS) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                } else {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    taps = 0
                    onComplete()
                }
            }
        },
    ) {
        drawCircle(colors.text)
        // Dell'icona si vedono i 72 punti centrali su 108, come nella Home.
        val side = size.width * 1.5f
        val unit = side / 108f
        fun DrawScope.badge(alpha: Float) = translate(-size.width / 4f, -size.height / 4f) {
            with(icon) { draw(Size(side, side), alpha, ColorFilter.tint(colors.background)) }
            drawCircle(NothingRed, 4.1f * unit, Offset(65.7f * unit, 43f * unit), alpha)
        }
        if (taps == 0) {
            badge(1f)
        } else {
            // Il disegno va da 10 a 62 su 72: a ogni tocco se ne accende un settimo.
            badge(0.3f)
            clipRect(bottom = size.height * (10f + 52f * taps / BADGE_TAPS) / 72f) { badge(1f) }
        }
    }
}

// Informazioni su NTN-Gram: la scheda dell'app, con quattro pagine e il rimando alla versione.
@Composable
internal fun AboutPage(onOpen: (SettingsPage) -> Unit, onChannel: () -> Unit, onManutenzione: () -> Unit, onBack: () -> Unit) {
    val colors = NtnTheme.colors
    val maintenance = (LocalContext.current.applicationContext as NtnGramApp).maintenance
    val context = LocalContext.current
    val showMaintenance by maintenance.shown.collectAsState()
    SettingsLayout(tr(R.string.informazioni), onBack) {
        Row(Modifier.padding(start = 16.dp, top = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            AppBadge(onComplete = {
                maintenance.setShown(true)
                onManutenzione()
            })
            Spacer(Modifier.width(16.dp))
            Column {
                NtnText("NTN-Gram", NtnTheme.type.headline)
                NtnText(tr(R.string.client_indipendente), NtnTheme.type.bodySmall, color = colors.textSecondary)
            }
        }
        SectionLabel(tr(R.string.scheda))
        AboutRows(
            listOf(
                AboutRow(tr(R.string.l_app), tr(R.string.che_cos_e_e_come)) { onOpen(SettingsPage.AboutApp) },
                AboutRow(tr(R.string.privacy), tr(R.string.dati_notifiche_e_cancellazione)) { onOpen(SettingsPage.AboutPrivacy) },
                AboutRow(tr(R.string.licenze), tr(R.string.componenti_di_terzi)) { onOpen(SettingsPage.AboutLicenses) },
                AboutRow(tr(R.string.feedback), tr(R.string.feedback_riga)) { onOpen(SettingsPage.AboutFeedback) },
            ),
        )
        SectionLabel(tr(R.string.seguici))
        AboutRows(
            listOf(
                AboutRow("GitHub", tr(R.string.si_apre_nel_browser), outside = true) {
                    if (!openExternal(context, GITHUB)) longToast(context, tr(R.string.github_non_si_apre))
                },
                AboutRow(tr(R.string.canale_telegram), tr(R.string.canale_telegram_riga, "@$CHANNEL"), onClick = onChannel),
            ),
        )
        SectionLabel(tr(R.string.versione))
        GroupedRows(listOf(tr(R.string.versione) to BuildConfig.VERSION_NAME, "Build" to BuildConfig.VERSION_CODE.toString()))
        val updates = (LocalContext.current.applicationContext as NtnGramApp).updates
        Spacer(Modifier.height(8.dp))
        AboutRows(listOf(AboutRow(tr(R.string.cerca_aggiornamenti)) { updates.check() }))
        if (showMaintenance) {
            Spacer(Modifier.height(16.dp))
            AboutRows(listOf(AboutRow(tr(R.string.manutenzione), onClick = onManutenzione)))
        }
        Hint(tr(R.string.contatto_per_la_privacy, CONTACT))
    }
}

@Composable
internal fun AboutAppPage(onBack: () -> Unit) {
    SettingsLayout(tr(R.string.l_app), onBack) {
        SectionLabel(tr(R.string.che_cos_e))
        TextCard(
            tr(R.string.ntn_gram_e_un_app),
        )
        SectionLabel(tr(R.string.a_cosa_serve))
        TextCard(
            tr(R.string.e_nata_per_avere_sul),
        )
        SectionLabel(tr(R.string.come_e_stata_creata))
        TextCard(
            tr(R.string.ntn_gram_e_stata_ideata),
        )
        SectionLabel(tr(R.string.l_ai_dentro_l_app))
        TextCard(
            tr(R.string.l_app_non_usa_intelligenza),
        )
        Hint(tr(R.string.le_trascrizioni_portano_la_scritta))
    }
}

@Composable
internal fun AboutPrivacyPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as NtnGramApp
    val logOn by app.diagnostic.enabled.collectAsState()

    SettingsLayout(tr(R.string.privacy), onBack) {
        Hint(tr(R.string.cosa_fa_l_app_con))
        SectionLabel(tr(R.string.privacy_titolare_titolo))
        TextCard(tr(R.string.privacy_titolare))
        SectionLabel(tr(R.string.i_tuoi_messaggi))
        TextCard(
            tr(R.string.restano_tra_te_e_telegram),
        )
        SectionLabel(tr(R.string.guida_account_titolo))
        TextCard(tr(R.string.privacy_account))
        SectionLabel(tr(R.string.chat_segrete))
        TextCard(tr(R.string.privacy_segrete))
        SectionLabel(tr(R.string.privacy_registrare_titolo))
        TextCard(tr(R.string.privacy_registrare))
        SectionLabel(tr(R.string.annunci_di_telegram))
        TextCard(tr(R.string.annunci_privacy))
        SectionLabel(tr(R.string.privacy_bot_titolo))
        TextCard(tr(R.string.privacy_bot))
        SectionLabel(tr(R.string.notifiche_firebase))
        TextCard(
            tr(R.string.per_gli_avvisi_l_app),
        )
        SectionLabel(tr(R.string.trascrizioni_facoltative))
        TextCard(
            tr(R.string.se_le_usi_l_app),
        )
        SectionLabel(tr(R.string.registro_diagnostico_2, tr(if (logOn) R.string.acceso else R.string.spento)))
        TextCard(tr(R.string.se_lo_accendi_salva_solo))
        SectionLabel(tr(R.string.aggiornamenti))
        TextCard(tr(R.string.privacy_aggiornamenti))
        SectionLabel(tr(R.string.feedback))
        TextCard(tr(R.string.privacy_feedback))
        SectionLabel(tr(R.string.widget_e_notifiche))
        TextCard(tr(R.string.possono_mostrare_nomi_delle_chat))
        SectionLabel(tr(R.string.backup_e_cancellazione))
        TextCard(
            tr(R.string.l_app_e_esclusa_dal),
        )
        SectionLabel(tr(R.string.privacy_base_titolo))
        TextCard(tr(R.string.privacy_base))
        SectionLabel(tr(R.string.privacy_diritti_titolo))
        TextCard(tr(R.string.privacy_diritti))
        Spacer(Modifier.height(2.dp))
        AboutActions(
            listOf(
                Triple(tr(R.string.informativa_di_telegram), NtnTheme.colors.text) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://telegram.org/privacy")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
            ),
        )
        SectionLabel(tr(R.string.contatti_2))
        AboutActions(
            listOf(
                Triple(CONTACT, NtnTheme.colors.text) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$CONTACT")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
            ),
        )
        Hint(tr(R.string.per_domande_sulla_privacy))
    }
}

@Composable
private fun AboutActions(rows: List<Triple<String, Color, () -> Unit>>) {
    val colors = NtnTheme.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { index, (label, color, action) ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .androidxClip(groupShape(index, rows.lastIndex))
                    .background(colors.surface)
                    .clickable(role = Role.Button, onClick = action)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                NtnText(label, NtnTheme.type.body, color = color)
            }
        }
    }
}

private data class License(val name: String, val by: String, val license: String, val url: String, val note: String)

private val Components = listOf(
    License("TDLib", tr(R.string.libreria_di_telegram), "BSL 1.0", "https://github.com/tdlib/td", tr(R.string.libreria_di_telegram_per_collegarsi)),
    License("OpenSSL", "The OpenSSL Project Authors", "Apache 2.0", "https://github.com/openssl/openssl", tr(R.string.cifratura_usata_da_tdlib)),
    License("llama.cpp", tr(R.string.trascrizione_dei_vocali), "MIT", "https://github.com/ggml-org/llama.cpp", tr(R.string.motore_che_esegue_il_modello)),
    License(TranscriptionModel.TITLE, tr(R.string.scaricato_dall_utente_facoltativo), "Apache 2.0", "https://huggingface.co/CohereLabs/cohere-transcribe-2.0-nano", tr(R.string.modello_di_riconoscimento_vocale_di)),
    License("Lottie", "Airbnb", "Apache 2.0", "https://github.com/airbnb/lottie-android", tr(R.string.libreria_per_gli_sticker_animati)),
    License(tr(R.string.glyph_matrix_sdk), "Nothing", "Nothing", "https://github.com/Nothing-Developer-Programme/GlyphMatrix-Developer-Kit", tr(R.string.kit_di_nothing_per_la)),
    License(tr(R.string.firebase_cloud_messaging), tr(R.string.google_per_le_notifiche), "Apache 2.0", "https://github.com/firebase/firebase-android-sdk", tr(R.string.libreria_di_google_per_ricevere)),
    License(tr(R.string.android_jetpack_e_kotlin), tr(R.string.google_e_jetbrains), "Apache 2.0", "https://www.apache.org/licenses/LICENSE-2.0", tr(R.string.librerie_di_android_e_linguaggio)),
)

private val Fonts = listOf(
    License("Geist", "Vercel", "OFL 1.1", "https://openfontlicense.org", tr(R.string.carattere_geist_di_vercel_sil)),
    License("Gelasio", "Eben Sorkin", "OFL 1.1", "https://github.com/SorkinType/Gelasio", tr(R.string.carattere_dei_titoli_2022_the)),
    License("Doto", "Oliver Lalan", "OFL 1.1", "https://github.com/oliverlalan/Doto", tr(R.string.carattere_a_punti_dei_grandi)),
)

@Composable
internal fun AboutLicensesPage(onBack: () -> Unit) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf<License?>(null) }
    SettingsLayout(tr(R.string.licenze), onBack) {
        Hint(tr(R.string.componenti_di_terzi_usati_da))
        SectionLabel(tr(R.string.componenti))
        AboutRows(Components.map { item -> AboutRow(item.name, item.by, item.license) { shown = item } })
        SectionLabel(tr(R.string.caratteri))
        AboutRows(Fonts.map { item -> AboutRow(item.name, item.by, item.license) { shown = item } })
        Hint(tr(R.string.tocca_un_componente_per_leggere))
    }
    shown?.let { item ->
        NtnDialog(
            title = "${item.name} · ${item.license}",
            text = item.note + "\n" + item.url,
            buttons = listOf(
                DialogButton(tr(R.string.apri_la_pagina)) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                },
                DialogButton(tr(R.string.chiudi)) {},
            ),
            onDismiss = { shown = null },
        )
    }
}
