package it.ntngram.app

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import it.ntngram.app.tdlib.Diag
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val TRANSFORMATION = "AES/GCM/NoPadding"

private fun encrypt(key: SecretKey, data: ByteArray): String {
    val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
    val encrypted = cipher.doFinal(data)
    return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP)
}

private fun decrypt(key: SecretKey, stored: String): ByteArray {
    val (iv, data) = stored.split(':', limit = 2).map { Base64.decode(it, Base64.NO_WRAP) }
    return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }.doFinal(data)
}

// Una chiave dell'Android Keystore: non esce dal telefono e serve a chiudere le altre chiavi dell'app.
class KeystoreKey(private val alias: String) {
    fun wrap(data: ByteArray): String = encrypt(secretKey(), data)

    fun unwrap(stored: String): ByteArray = decrypt(secretKey(), stored)

    fun delete() {
        runCatching { KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(alias) }
    }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }
}

// Cifra i testi che l'app tiene sul telefono: trascrizioni e bozze. La chiave dei testi sta in memoria mentre
// l'app gira; sul disco c'è solo chiusa con una chiave del Keystore. Se si perde, quei testi non si leggono più:
// le bozze spariscono e le trascrizioni si rifanno dal vocale.
class LocalCipher(context: Context) {
    private val prefs = context.getSharedPreferences("testi", Context.MODE_PRIVATE)
    private val keystore = KeystoreKey("ntngram_testi")

    private val key: SecretKey by lazy {
        val saved = prefs.getString(KEY, null)?.let { stored ->
            runCatching { keystore.unwrap(stored) }
                .onFailure { Diag.log("Testi: chiave non leggibile (${it.javaClass.simpleName}), ne creo un'altra") }
                .getOrNull()
        }
        val bytes = saved ?: ByteArray(32).also {
            SecureRandom().nextBytes(it)
            prefs.edit().putString(KEY, keystore.wrap(it)).commit()
        }
        SecretKeySpec(bytes, "AES")
    }

    fun seal(text: String): String = encrypt(key, text.toByteArray())

    // null se il testo non si può leggere.
    fun open(stored: String): String? = runCatching { String(decrypt(key, stored)) }.getOrNull()

    // Una volta sola: cifra i testi scritti in chiaro dalle prime versioni.
    fun convert(target: SharedPreferences, isText: (String) -> Boolean) {
        if (target.getBoolean(SEALED, false)) return
        val edit = target.edit()
        target.all.forEach { (name, value) -> if (value is String && isText(name)) edit.putString(name, seal(value)) }
        edit.putBoolean(SEALED, true).commit()
    }

    companion object {
        private const val KEY = "chiave"
        // Dice che i testi di quelle preferenze sono già cifrati.
        const val SEALED = "cifrati"
    }
}
