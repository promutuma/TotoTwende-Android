package com.eelam.tototwende.core.auth

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Small key-value store for secrets (device token, parent refresh token, database
 * passphrase, card UID hash key). Values are encrypted with AES-256-GCM under a key that
 * lives in the Android Keystore and never leaves it (notes 07 §1.1 `core/auth`, §3.2).
 *
 * Plain [SharedPreferences] hold only ciphertext. App backup is off, and even a copied
 * file is useless without this device's Keystore. If the key is lost (rare: a Keystore
 * reset), reads return null, which the callers treat as "signed out".
 */
class SecureStore internal constructor(context: Context, private val name: String) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("secure_$name", Context.MODE_PRIVATE)
    private val alias = "tototwende.$name"

    fun getString(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return runCatching { decrypt(stored) }.getOrNull()
    }

    fun putString(key: String, value: String) {
        prefs.edit(commit = true) { putString(key, encrypt(value)) }
    }

    fun remove(vararg keys: String) {
        prefs.edit(commit = true) { keys.forEach { remove(it) } }
    }

    fun contains(key: String): Boolean = prefs.contains(key)

    /** Removes every value and the Keystore key itself (mode switch, wipe). */
    fun destroy() {
        prefs.edit(commit = true) { clear() }
        runCatching { keyStore().deleteEntry(alias) }
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val sealed = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(byteArrayOf(iv.size.toByte()) + iv + sealed, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val ivSize = bytes[0].toInt()
        val iv = bytes.copyOfRange(1, 1 + ivSize)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, existingKey() ?: error("no key"), GCMParameterSpec(TAG_BITS, iv))
        return String(cipher.doFinal(bytes, 1 + ivSize, bytes.size - 1 - ivSize), Charsets.UTF_8)
    }

    private fun existingKey(): SecretKey? = (keyStore().getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey

    @Synchronized
    private fun key(): SecretKey = existingKey() ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
        init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generateKey()
    }

    private fun keyStore() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
    }
}
