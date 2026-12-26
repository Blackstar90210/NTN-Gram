package it.ntngram.app

import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.LocaleList
import android.os.Looper

// La lingua dell'app: quella del telefono (Android 13+ la ricorda per ogni app) oppure una scelta in
// Impostazioni › Aspetto. Cambiandola l'app riparte, perché alcuni elenchi si preparano all'avvio.
object AppLanguage {
    // Il nome di ogni lingua è scritto nella lingua stessa, così si riconosce anche se l'app è in un'altra.
    val options: List<Pair<String, String>> = listOf(
        "" to "",
        "it" to "Italiano",
        "en" to "English",
        "fr" to "Français",
        "es" to "Español",
        "de" to "Deutsch",
        "hi" to "हिन्दी",
    )

    // "" se segue il telefono.
    fun current(context: Context): String {
        val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
        return if (locales.isEmpty) "" else locales[0].language
    }

    fun label(code: String): String =
        if (code.isEmpty()) tr(R.string.come_il_telefono) else options.firstOrNull { it.first == code }?.second ?: code

    fun set(context: Context, code: String) {
        if (code == current(context)) return
        val manager = context.getSystemService(LocaleManager::class.java)
        manager.applicationLocales = if (code.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(code)
        restart(context)
    }

    private fun restart(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        val app = context.applicationContext
        Handler(Looper.getMainLooper()).postDelayed({
            app.startActivity(Intent.makeRestartActivityTask(launch.component))
            Runtime.getRuntime().exit(0)
        }, 400)
    }
}
