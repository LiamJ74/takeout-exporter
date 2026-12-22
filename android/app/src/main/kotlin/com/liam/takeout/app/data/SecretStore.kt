package com.liam.takeout.app.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Keystore-backed secret storage. Never log ids or values. */
class SecretStore(context: Context) : com.liam.takeout.app.dest.Secrets {
    private val prefs = EncryptedSharedPreferences.create(
        context,
        "takeout_secrets",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun put(id: String, secret: String) { prefs.edit().putString(id, secret).commit() }
    override fun get(id: String): String? = prefs.getString(id, null)
    fun remove(id: String) { prefs.edit().remove(id).commit() }
}
