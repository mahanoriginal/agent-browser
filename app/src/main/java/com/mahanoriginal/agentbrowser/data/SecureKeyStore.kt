package com.mahanoriginal.agentbrowser.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File

class SecureKeyStore(private val context: Context) {

    private val prefs: SharedPreferences by lazy { createEncryptedPrefs() }

    private fun createEncryptedPrefs(): SharedPreferences {
        return try {
            buildEncryptedPrefs()
        } catch (_: Exception) {
            try {
                context.deleteSharedPreferences(PREFS_NAME)
                val file = File(context.filesDir.parentFile, "shared_prefs/$PREFS_NAME.xml")
                if (file.exists()) file.delete()
            } catch (_: Exception) {
            }
            buildEncryptedPrefs()
        }
    }

    private fun buildEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun getApiKey(): String {
        return try {
            prefs.getString(KEY_GEMINI_API, "")?.trim().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    fun saveApiKey(key: String) {
        prefs.edit().putString(KEY_GEMINI_API, key.trim()).apply()
    }

    fun hasApiKey(): Boolean = getApiKey().isNotEmpty()

    companion object {
        private const val PREFS_NAME = "agent_browser_keystore_prefs"
        private const val KEY_GEMINI_API = "gemini_api_key"
    }
}
