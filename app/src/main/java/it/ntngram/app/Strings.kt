package it.ntngram.app

import android.content.Context
import androidx.annotation.StringRes

// I testi dell'app stanno nelle risorse (res/values*/strings.xml); tr() li legge anche fuori dalle
// schermate (notifiche, widget, funzioni di servizio). La lingua viene dal telefono o dalla scelta in
// Impostazioni › Aspetto; cambiandola l'app riparte, perché alcuni elenchi si preparano all'avvio.
object AppText {
    lateinit var context: Context
}

fun tr(@StringRes id: Int, vararg args: Any?): String = AppText.context.getString(id, *args)
