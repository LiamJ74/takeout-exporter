package com.liam.takeout.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liam.takeout.app.R
import com.liam.takeout.app.dest.DestConfig
import com.liam.takeout.app.ui.*
import com.liam.takeout.app.ui.theme.P

@Composable
fun TermineScreen(sent: Int, destinations: Int, dests: List<DestConfig>, onDone: () -> Unit) {
    Screen {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            SuccessBadge()
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.done_title), style = MaterialTheme.typography.headlineMedium, color = P.Ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.done_summary, sent, destinations), style = MaterialTheme.typography.bodyLarge,
                color = P.Muted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 300.dp),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            dests.forEach { DestRow(it.label, it.kind, it.endpoint, trailing = { Text("$sent ✓", color = P.Green, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }) }
        }
        Spacer(Modifier.height(16.dp))

        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = P.GreenTint) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                ShieldCheckIcon(20.dp, P.Green)
                Text(stringResource(R.string.done_shield), fontSize = 13.5.sp, lineHeight = 19.sp, color = P.GreenInk)
            }
        }
        Spacer(Modifier.height(20.dp))
        PrimaryButton(stringResource(R.string.done_cta), onDone)
    }
}

/** Tinted halo + solid green disc + white check. */
@Composable
private fun SuccessBadge() = Box(Modifier.size(92.dp).clip(CircleShape).background(P.GreenTint), Alignment.Center) {
    Box(Modifier.size(64.dp).clip(CircleShape).background(P.Green), Alignment.Center) {
        CheckLineIcon(36.dp, P.Card, w = 2.4f)
    }
}
