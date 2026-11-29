package com.sonder.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Owns the SQLCipher passphrase.
 *
 * The passphrase itself is 32 random bytes generated once. It is wrapped with
 * an AES-256-GCM key that never leaves the Android Keystore, so the wrapped
 * blob in SharedPreferences is useless without this device. The vault database
 * is therefore encrypted at rest even if the app-private file is extracted.
 *
 * If the Keystore entry is lost (factory reset, keystore reset, restore to a
 * different device), the wrapped passphrase cannot be recovered. That is
 * deliberate: the `.sonder` backup is the portable copy of the vault.
 */
object VaultKeyManager {

    private const val PREFS = "sonder_secure"
    private const val KEY_WRAPPED = "db_key_wrapped"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "sonder_db_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    @Volatile
    private var cached: ByteArray? = null

    fun getOrCreatePassphrase(context: Context): ByteArray {
        cached?.let { return it }
        // Defensive: a widget/provider entry point may run before the
        // Application class has had a chance to load SQLCipher.
        runCatching { System.loadLibrary("sqlcipher") }
        synchronized(this) {
            cached?.let { return it }
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val wrapped = prefs.getString(KEY_WRAPPED, null)
            val passphrase = if (wrapped != null) {
                decrypt(wrapped)
            } else {
                ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }.also {
                    prefs.edit().putString(KEY_WRAPPED, encrypt(it)).apply()
                }
            }
            cached = passphrase
            return passphrase
        }
    }

    private fun keystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        val payload = cipher.iv + cipher.doFinal(plain)
        return Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): ByteArray {
        val payload = Base64.decode(encoded, Base64.NO_WRAP)
        require(payload.size > 12) { "Wrapped vault key is malformed" }
        val iv = payload.copyOfRange(0, 12)
        val body = payload.copyOfRange(12, payload.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(body)
    }
}
