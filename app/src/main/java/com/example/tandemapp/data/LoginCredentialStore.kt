package com.example.tandemapp.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/** One authenticated record; the key never leaves Android Keystore. */
internal class LoginCredentialStore(context: Context) {
    private val prefs = context.getSharedPreferences("login_prefs", Context.MODE_PRIVATE)

    // Deliberately not a data class: avoid accidental credential logging via toString().
    class Credentials(val email: String, val password: String)

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(ALIAS, null) as? SecretKey
        if (existing != null) return existing
        check(create) { "Credential key unavailable" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build())
        }.generateKey()
    }

    private fun encrypt(credentials: Credentials): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        cipher.updateAAD(AAD)
        val plain = JSONObject().put("email", credentials.email).put("password", credentials.password)
            .toString().toByteArray(Charsets.UTF_8)
        return try {
            val encrypted = cipher.doFinal(plain)
            Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
        } finally { plain.fill(0) }
    }

    private fun decrypt(record: String): Credentials {
        val bytes = Base64.decode(record, Base64.NO_WRAP)
        require(bytes.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        cipher.updateAAD(AAD)
        val plain = cipher.doFinal(bytes, 12, bytes.size - 12)
        return try {
            val obj = JSONObject(String(plain, Charsets.UTF_8))
            Credentials(obj.getString("email"), obj.getString("password"))
        } finally { plain.fill(0) }
    }

    @Synchronized fun read(): Credentials? {
        if (!prefs.getBoolean("remember_me", false)) return null
        return try {
            val record = prefs.getString(RECORD, null)
            if (record != null) {
                val credentials = decrypt(record)
                check(prefs.edit().remove("email").remove("password").commit())
                credentials
            } else {
                val email = prefs.getString("email", null) ?: return null
                val password = prefs.getString("password", null) ?: return null
                if (save(email, password)) Credentials(email, password) else null
            }
        } catch (_: Exception) { null }
    }

    @Synchronized fun save(email: String, password: String): Boolean = try {
        val credentials = Credentials(email, password)
        val record = try {
            encrypt(credentials)
        } catch (_: android.security.keystore.KeyPermanentlyInvalidatedException) {
            // Explicit save only: replace an unusable credential key, never application data.
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(ALIAS) }
            encrypt(credentials)
        }
        val verified = decrypt(record)
        check(verified.email == email && verified.password == password)
        prefs.edit().putString(RECORD, record).putBoolean("remember_me", true)
            .remove("email").remove("password").commit()
    } catch (_: Exception) { false }

    @Synchronized fun clear(): Boolean =
        prefs.edit().remove(RECORD).remove("email").remove("password")
            .putBoolean("remember_me", false).commit()

    private companion object {
        const val ALIAS = "pumpitapp.login.aes.v1"
        const val RECORD = "encrypted_login_v1"
        val AAD = "pumpitapp.login.v1".toByteArray(Charsets.UTF_8)
    }
}
