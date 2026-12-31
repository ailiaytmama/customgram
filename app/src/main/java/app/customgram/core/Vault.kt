package app.customgram.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Small encrypted key-value store: AES-GCM with a key that never leaves the Android Keystore. */
class Vault(ctx: Context) {
    private val sp = ctx.getSharedPreferences("vault", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    fun put(name: String, value: ByteArray) {
        val c = Cipher.getInstance(T).apply { init(Cipher.ENCRYPT_MODE, key()) }
        sp.edit().putString(name, Base64.encodeToString(c.iv + c.doFinal(value), Base64.NO_WRAP)).apply()
    }

    fun get(name: String): ByteArray? = sp.getString(name, null)?.let {
        val raw = Base64.decode(it, Base64.NO_WRAP)
        runCatching {
            Cipher.getInstance(T).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12)) }.doFinal(raw, 12, raw.size - 12)
        }.getOrNull()
    }

    fun remove(name: String) = sp.edit().remove(name).apply()

    /** Random key of the local TDLib database. */
    fun dbKey(): ByteArray = get("db") ?: ByteArray(32).also { SecureRandom().nextBytes(it); put("db", it) }

    private companion object { const val ALIAS = "customgram"; const val T = "AES/GCM/NoPadding" }
}
