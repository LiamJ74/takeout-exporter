package com.liam.takeout.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.liam.takeout.app.Graph
import com.liam.takeout.app.R
import com.liam.takeout.app.settings.NetworkPolicy

/** Human label for the active network policy, e.g. "Wi-Fi uniquement" or "Données mobiles (hors itinérance)". */
@Composable
fun networkLabel(): String {
    val s = Graph.settings
    val base = stringResource(if (s.network == NetworkPolicy.WIFI_ONLY) R.string.network_wifi_only else R.string.network_mobile)
    return if (s.network == NetworkPolicy.ALLOW_MOBILE && s.blockRoaming)
        "$base ${stringResource(R.string.net_label_not_roaming)}" else base
}
