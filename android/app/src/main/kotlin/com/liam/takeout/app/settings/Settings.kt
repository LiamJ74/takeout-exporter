package com.liam.takeout.app.settings

import android.content.Context

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** When may a transfer run on the current connection? */
enum class NetworkPolicy { WIFI_ONLY, ALLOW_MOBILE }

/**
 * Pure transfer gate. Roaming protection wins over everything: a huge export must never burn a
 * roaming plan unless the user turns the protection off. Otherwise WIFI_ONLY needs an unmetered
 * link; ALLOW_MOBILE runs on anything (that passed the roaming check).
 */
fun allowTransfer(policy: NetworkPolicy, blockRoaming: Boolean, unmetered: Boolean, roaming: Boolean): Boolean = when {
    blockRoaming && roaming -> false
    policy == NetworkPolicy.WIFI_ONLY -> unmetered
    else -> true
}

/** Non-secret user preferences (theme + network). Secrets stay in SecretStore. */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var theme: ThemeMode
        get() = runCatching { ThemeMode.valueOf(p.getString("theme", null) ?: "") }.getOrDefault(ThemeMode.SYSTEM)
        set(v) = p.edit().putString("theme", v.name).apply()

    /** Theme id (see THEMES) or DYNAMIC_ID for Material You. */
    var themeId: String
        get() = p.getString("theme_id", null) ?: "indigo"
        set(v) = p.edit().putString("theme_id", v).apply()

    var network: NetworkPolicy
        get() = runCatching { NetworkPolicy.valueOf(p.getString("network", null) ?: "") }.getOrDefault(NetworkPolicy.WIFI_ONLY)
        set(v) = p.edit().putString("network", v.name).apply()

    var blockRoaming: Boolean
        get() = p.getBoolean("block_roaming", true)
        set(v) = p.edit().putBoolean("block_roaming", v).apply()
}
