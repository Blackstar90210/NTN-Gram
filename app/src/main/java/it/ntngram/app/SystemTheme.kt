package it.ntngram.app

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import it.ntngram.app.tdlib.Diag

// Il tema scelto in "Tema e stile" di Nothing OS 5.0: 0 Dinamico, 1 Classico, 2 Traslucido.
// Non è documentato da Nothing: se manca (altri telefoni) o non si può leggere, vale come "non traslucido".
object SystemTheme {
    private const val KEY = "nt_theme_style"
    private const val LUCENT = 2

    val uri: android.net.Uri = Settings.Secure.getUriFor(KEY)

    fun isLucent(context: Context): Boolean = try {
        Settings.Secure.getInt(context.contentResolver, KEY, -1) == LUCENT
    } catch (e: SecurityException) {
        Diag.log("Tema di Nothing OS non leggibile: ${e.message}")
        false
    }
}

// Android lo avvia quando cambia il tema, anche con l'app chiusa: i widget si ridisegnano. Chiaro, scuro
// e colori del tema "Dinamico" non passano da qui, li applica da sola la schermata Home.
class SystemThemeJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Widgets.updateAll(this)
        // Rimettersi in ascolto con lo stesso numero prende il posto di jobFinished: nessun cambio va perso.
        schedule(this)
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        private const val ID = 7301

        // In ascolto solo se c'è almeno un widget sulla Home. Dopo un riavvio ci pensa l'avvio dell'app.
        fun watch(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            val manager = AppWidgetManager.getInstance(context)
            val present = listOf(UnreadWidget::class.java, MuteWidget::class.java, FavoritesWidget::class.java, WriteWidget::class.java)
                .any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
            if (!present) scheduler.cancel(ID) else if (scheduler.getPendingJob(ID) == null) schedule(context)
        }

        private fun schedule(context: Context) {
            val job = JobInfo.Builder(ID, ComponentName(context, SystemThemeJob::class.java))
                .addTriggerContentUri(JobInfo.TriggerContentUri(SystemTheme.uri, 0))
                .setTriggerContentUpdateDelay(200)
                .setTriggerContentMaxDelay(1000)
                .build()
            context.getSystemService(JobScheduler::class.java).schedule(job)
        }
    }
}
