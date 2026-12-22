package com.liam.takeout.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liam.takeout.app.R
import com.liam.takeout.app.ui.*
import com.liam.takeout.app.ui.theme.Grotesk
import com.liam.takeout.app.ui.theme.P

/**
 * Every in-flight / interrupted transfer state. Expired and NeedsAttention are resumable; Failed offers a retry.
 * The engine reports only a running count (no total), so the ring is indeterminate with the live count at its centre.
 */
@Composable
fun TransfertScreen(s: UiState, onSignIn: () -> Unit, onRecreate: () -> Unit, onResume: () -> Unit, onRetry: () -> Unit) {
    when (s) {
        is UiState.Transferring -> Screen(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(P.IndigoTint, size = 40.dp, corner = 12.dp) { ExportArrowIcon(22.dp, P.Indigo) }
                Text(stringResource(R.string.transfer_title), style = MaterialTheme.typography.headlineSmall, color = P.Ink)
            }
            Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                ProgressRing(168.dp, fraction = null, stroke = 13.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${s.sent}", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 38.sp, color = P.Ink)
                        Text(stringResource(R.string.unit_photos), fontSize = 12.5.sp, color = P.Faint)
                    }
                }
            }
            InfoNote(stringResource(R.string.transfer_wifi_note, networkLabel()))
        }

        UiState.PausedWifi -> Status(
            icon = { IconTile(P.IndigoTint, size = 72.dp, corner = 20.dp) { WifiIcon(34.dp, P.Indigo) } },
            title = stringResource(R.string.transfer_title), body = stringResource(R.string.transfer_paused_wifi),
        )

        UiState.Expired -> Status(
            title = stringResource(R.string.state_expired), body = stringResource(R.string.transfer_paused_auth),
            primary = stringResource(R.string.connexion_cta) to onSignIn,
            secondary = stringResource(R.string.state_recreate) to onRecreate,
        )

        is UiState.NeedsAttention -> Status(
            title = stringResource(R.string.attention_title), body = s.destinations.joinToString(", "),
            primary = stringResource(R.string.attention_resume) to onResume,
        )

        is UiState.Failed -> Status(
            title = stringResource(R.string.transfer_title), body = str(s.msg.key),
            primary = stringResource(R.string.attention_resume) to onRetry,
        )

        else -> Unit
    }
}

@Composable
private fun Status(
    title: String,
    body: String,
    icon: (@Composable () -> Unit)? = null,
    primary: Pair<String, () -> Unit>? = null,
    secondary: Pair<String, () -> Unit>? = null,
) = Screen(horizontalAlignment = Alignment.CenterHorizontally) {
    Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (icon != null) { icon(); Spacer(Modifier.height(20.dp)) }
        Text(title, style = MaterialTheme.typography.headlineSmall, color = P.Ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = P.Muted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 300.dp))
    }
    if (primary != null) PrimaryButton(primary.first, primary.second)
    if (secondary != null) {
        Spacer(Modifier.height(12.dp))
        SecondaryButton(secondary.first, secondary.second, Modifier.fillMaxWidth())
    }
}
