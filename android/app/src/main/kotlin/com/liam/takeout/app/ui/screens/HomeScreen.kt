package com.liam.takeout.app.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liam.takeout.app.R
import com.liam.takeout.app.dest.DestConfig
import com.liam.takeout.app.ui.*
import com.liam.takeout.app.ui.theme.Grotesk
import com.liam.takeout.app.ui.theme.P

/**
 * Permanent home hub: the first screen after sign-in, whatever the state. It summarises the export,
 * the destinations, the last transfer and the space saved, and its primary button adapts to [ui]
 * (connect / create / transfer / open the live detail). The flow screens are reached from here.
 */
@Composable
fun HomeScreen(
    ui: UiState,
    bytes: Long, parts: Int, dests: List<DestConfig>,
    lastAt: Long, lastPhotos: Int, spaceSaved: Long,
    onSettings: () -> Unit, onDestinations: () -> Unit, onPrimary: () -> Unit,
) {
    Screen {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.home_title), style = MaterialTheme.typography.titleLarge, color = P.Ink)
            Spacer(Modifier.weight(1f))
            IconButton(onSettings) { GearIcon(22.dp, P.Faint) }
        }

        Spacer(Modifier.height(10.dp))
        if (ui is UiState.Ready && bytes > 0) ExportHero(bytes, parts) else StatusHero(ui)

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val last = if (lastAt > 0) DateUtils.getRelativeTimeSpanString(lastAt).toString() else stringResource(R.string.home_never)
            StatTile(Modifier.weight(1f), stringResource(R.string.home_last_transfer), last)
            val saved = if (spaceSaved > 0) sizeText(spaceSaved) else "—"
            StatTile(Modifier.weight(1f), stringResource(R.string.home_space_saved), saved)
        }

        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(stringResource(R.string.ready_section))
            TextButton(onDestinations) { Text(stringResource(R.string.home_manage), color = P.Indigo, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        }
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            dests.forEach { DestRow(it.label, it.kind, it.endpoint) }
        }

        Spacer(Modifier.weight(1f))
        if (ui is UiState.Ready) {
            InfoNote(stringResource(R.string.ready_wifi_note, networkLabel()))
            Spacer(Modifier.height(14.dp))
        }
        PrimaryButton(stringResource(primaryLabel(ui)), onPrimary)
        if (ui is UiState.Ready) {
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.google_disclaimer), color = P.Fainter, fontSize = 10.5.sp, lineHeight = 14.sp,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** The ready-export card: Google Photos source logo + total size (gradient) + file count. */
@Composable
private fun ExportHero(bytes: Long, parts: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledCheckIcon(24.dp, P.Green)
        Text(stringResource(R.string.ready_title), style = MaterialTheme.typography.titleMedium, color = P.Ink)
    }
    Spacer(Modifier.height(10.dp))
    AppCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(15.dp)), Alignment.Center) {
                Image(painterResource(R.drawable.logo_google_photos), contentDescription = null, modifier = Modifier.fillMaxSize().padding(9.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(sizeText(bytes), style = TextStyle(brush = accentBrush, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 26.sp))
                if (parts > 0) Text(stringResource(R.string.ready_stat_files, parts), color = P.Muted, fontSize = 13.sp)
            }
        }
    }
}

/** Status card for every non-ready state: a tinted glyph + title + one-line detail. */
@Composable
private fun StatusHero(ui: UiState) {
    val (title, sub, tint, icon) = heroOf(ui)
    AppCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(tint, size = 48.dp, corner = 14.dp) { icon() }
            Column(Modifier.weight(1f)) {
                Text(title, fontFamily = Grotesk, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = P.Ink)
                Text(sub, color = P.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
    }
}

private data class Hero(val title: String, val sub: String, val tint: Color, val icon: @Composable () -> Unit)

@Composable
private fun heroOf(ui: UiState): Hero = when (ui) {
    UiState.SignedOut -> Hero(stringResource(R.string.connexion_title), stringResource(R.string.home_connect_sub), P.IndigoTint) { CloudIcon(26.dp, P.Indigo) }
    UiState.NeedDestinations -> Hero(stringResource(R.string.destinations_title), stringResource(R.string.destinations_empty), P.IndigoTint) { ServerIcon(24.dp, P.Indigo) }
    is UiState.Preparing -> Hero(stringResource(R.string.prep_heading), stringResource(R.string.prep_step_preparing), P.IndigoTint) { ExportArrowIcon(24.dp, P.Indigo) }
    is UiState.Ready -> Hero(stringResource(R.string.ready_title), stringResource(R.string.home_status_ready), P.GreenTint) { FilledCheckIcon(26.dp, P.Green) }
    is UiState.Transferring -> Hero(stringResource(R.string.transfer_title), stringResource(R.string.transfer_progress, ui.sent), P.IndigoTint) { ExportArrowIcon(24.dp, P.Indigo) }
    UiState.PausedWifi -> Hero(stringResource(R.string.transfer_title), stringResource(R.string.transfer_paused_wifi), P.IndigoTint) { WifiIcon(22.dp, P.Indigo) }
    UiState.Expired -> Hero(stringResource(R.string.state_expired), stringResource(R.string.transfer_paused_auth), P.IndigoTint) { LockIcon(22.dp, P.Indigo) }
    is UiState.NeedsAttention -> Hero(stringResource(R.string.attention_title), ui.destinations.joinToString(", "), P.IndigoTint) { BellIcon(22.dp, P.Indigo) }
    is UiState.Failed -> Hero(stringResource(R.string.transfer_title), str(ui.msg.key), P.IndigoTint) { BellIcon(22.dp, P.Indigo) }
    is UiState.Finished -> Hero(stringResource(R.string.done_title), stringResource(R.string.done_summary, ui.sent, ui.destinations), P.GreenTint) { FilledCheckIcon(26.dp, P.Green) }
}

/** Primary-button label for the current state: an action for resting states, "see detail" for in-flight ones. */
private fun primaryLabel(ui: UiState): Int = when (ui) {
    UiState.SignedOut -> R.string.connexion_cta
    UiState.NeedDestinations -> R.string.destinations_add
    is UiState.Preparing -> if (ui.created) R.string.home_see else R.string.state_create
    is UiState.Ready -> R.string.ready_cta
    else -> R.string.home_see
}

/** A labelled stat card ("Dernier transfert", "Espace économisé"). */
@Composable
private fun StatTile(modifier: Modifier, label: String, value: String) = AppCard(modifier) {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        SectionLabel(label)
        Text(value, fontFamily = Grotesk, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = P.Ink)
    }
}
