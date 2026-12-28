package it.ntngram.app

import android.content.Context
import it.ntngram.app.tdlib.DatabaseKeys
import it.ntngram.app.tdlib.Diag
import java.io.File
import java.security.SecureRandom

// La chiave che cifra il database di TDLib: 32 byte casuali, chiusi con una chiave dell'Android
// Keystore (che non esce dal telefono) e salvati nelle preferenze dell'app. Senza il Keystore del
// telefono il file del database non si può leggere (per esempio da un backup o da una copia dei file).
// La chiave del Keystore non chiede lo sblocco dello schermo: le notifiche devono poter aprire
// il database anche a telefono bloccato.
// suffix distingue gli account; vuoto per il primo, i cui nomi e file non cambiano mai.
class DatabaseKeyStore(context: Context, suffix: String, private val dataDir: File, private val topics: File) : DatabaseKeys {
    private val prefs = context.getSharedPreferences("database$suffix", Context.MODE_PRIVATE)
    private val keystore = KeystoreKey(ALIAS + suffix)

    override fun state(): DatabaseKeys.State = when {
        !prefs.contains(KEY_WRAPPED) -> DatabaseKeys.State.None
        prefs.getBoolean(KEY_ACTIVE, false) -> DatabaseKeys.State.Active
        else -> DatabaseKeys.State.Pending
    }

    override fun key(): ByteArray {
        prefs.getString(KEY_WRAPPED, null)?.let { stored ->
            try {
                return keystore.unwrap(stored)
            } catch (e: Exception) {
                // La chiave del Keystore non c'è più (telefono ripristinato, Keystore azzerato): il database
                // non si può più aprire. Si riparte da zero e si rifà l'accesso a Telegram.
                Diag.log("Database: chiave non leggibile (${e.javaClass.simpleName}), riparto da zero")
                reset()
            }
        }
        val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString(KEY_WRAPPED, keystore.wrap(fresh)).putBoolean(KEY_ACTIVE, false).apply()
        return fresh
    }

    override fun activate() {
        prefs.edit().putBoolean(KEY_ACTIVE, true).apply()
    }

    // Toglie la chiave (anche dal Keystore), tutti i file di TDLib (database, foto dei profili, file scaricati)
    // e le liste degli argomenti:
    // quando la chiave è persa e il database non serve a niente, e dopo "Esci".
    fun reset() {
        prefs.edit().clear().apply()
        keystore.delete()
        File(dataDir, "tdlib").deleteRecursively()
        File(dataDir, "tdlib-files").deleteRecursively()
        topics.deleteRecursively()
    }

    private companion object {
        const val ALIAS = "ntngram_database"
        const val KEY_WRAPPED = "chiave"
        const val KEY_ACTIVE = "cifrato"
    }
}
