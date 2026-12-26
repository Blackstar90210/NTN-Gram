package it.ntngram.app.cohere

import java.io.File

internal object CohereNative {
    init {
        System.loadLibrary("ntncohere")
    }

    external fun init(textPath: String, audioPath: String, threads: Int): Long
    external fun free(model: Long)
    external fun transcribe(model: Long, language: String, samples: FloatArray): ByteArray?
    external fun systemInfo(): String
}

// Il modello Cohere Transcribe caricato in memoria. Non si può usare da due thread insieme:
// chi chiama deve passare da un thread solo alla volta (transcribe è synchronized).
class CohereModel private constructor(private var model: Long) {

    // Il testo di un vocale già decodificato in campioni mono a 16 kHz, valori da -1 a 1.
    // language: "auto" per riconoscerla da solo, oppure un codice come "it". Null se fallisce.
    @Synchronized
    fun transcribe(samples: FloatArray, language: String): String? {
        check(model != 0L) { "Modello chiuso" }
        val bytes = CohereNative.transcribe(model, language, samples) ?: return null
        return String(bytes, Charsets.UTF_8).trim()
    }

    @Synchronized
    fun close() {
        if (model != 0L) {
            CohereNative.free(model)
            model = 0L
        }
    }

    companion object {
        // Carica le due parti del modello (testo e audio); null se un file non è valido.
        fun load(text: File, audio: File, threads: Int): CohereModel? {
            val model = CohereNative.init(text.absolutePath, audio.absolutePath, threads)
            return if (model == 0L) null else CohereModel(model)
        }

        // Le funzioni del processore usate dal motore, per il registro.
        fun systemInfo(): String = CohereNative.systemInfo()
    }
}
