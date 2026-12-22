package com.liam.takeout.app.dest

import android.content.Context
import com.liam.takeout.app.data.SecretStore
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Destination list (secret-free JSON) + pinned SSH host keys (public fingerprints). Secrets live in [SecretStore].
 * Host keys are TOFU: first learned fingerprint is pinned and never overwritten; load() reloads it into DestConfig.hostKey.
 */
class DestRepo(context: Context, private val secrets: SecretStore) {
    private val prefs = context.getSharedPreferences("dests", Context.MODE_PRIVATE)
    private val hostKeys = context.getSharedPreferences("hostkeys", Context.MODE_PRIVATE)
    private val ser = ListSerializer(DestConfig.serializer())

    fun load(): List<DestConfig> =
        prefs.getString("list", null)?.let { Json.decodeFromString(ser, it) }.orEmpty()
            .map { it.copy(hostKey = hostKeys.getString(it.id, null)) }

    private fun save(l: List<DestConfig>) =
        prefs.edit().putString("list", Json.encodeToString(ser, l.map { it.copy(hostKey = null) })).apply()

    fun add(cfg: DestConfig, secret: String) {
        if (secret.isNotBlank()) secrets.put(cfg.id, secret)
        save(load() + cfg)
    }

    fun remove(id: String) {
        secrets.remove(id); hostKeys.edit().remove(id).apply(); save(load().filterNot { it.id == id })
    }

    fun learnHostKey(id: String, fingerprint: String) {
        if (!hostKeys.contains(id)) hostKeys.edit().putString(id, fingerprint).apply()
    }
}

/** The repo's current copy (with the freshly pinned hostKey); a stale UI copy would build the backend with hostKey=null = accept-any. */
fun freshConfig(current: List<DestConfig>, cfg: DestConfig): DestConfig = current.find { it.id == cfg.id } ?: cfg
