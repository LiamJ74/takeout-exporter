package com.liam.takeout.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.liam.takeout.app.settings.NetworkPolicy
import com.liam.takeout.app.settings.Prefs
import com.liam.takeout.app.settings.ThemeMode

/**
 * Compose-observable mirror of [Prefs]: the UI reads these (so changes recompose live, including the
 * whole theme) and every setter writes through to disk. Held once by Graph.
 */
class AppSettings(private val prefs: Prefs) {
    var theme by mutableStateOf(prefs.theme); private set
    var themeId by mutableStateOf(prefs.themeId); private set
    var network by mutableStateOf(prefs.network); private set
    var blockRoaming by mutableStateOf(prefs.blockRoaming); private set

    fun chooseTheme(v: ThemeMode) { theme = v; prefs.theme = v }
    fun chooseThemeId(v: String) { themeId = v; prefs.themeId = v }
    fun chooseNetwork(v: NetworkPolicy) { network = v; prefs.network = v }
    fun chooseBlockRoaming(v: Boolean) { blockRoaming = v; prefs.blockRoaming = v }
}
