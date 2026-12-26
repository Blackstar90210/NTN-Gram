package it.ntngram.app.tdlib

// Gli eventi dell'app per la diagnostica: vanno nel log di Android con tag NtnGram e,
// se il registro diagnostico è acceso, anche nel suo file (sink). Solo id e contatori,
// mai testi dei messaggi, nomi o numeri di telefono.
object Diag {
    @Volatile
    var sink: ((String) -> Unit)? = null

    fun log(message: String) {
        android.util.Log.i("NtnGram", message)
        sink?.invoke(message)
    }
}
