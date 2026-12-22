package com.liam.takeout.app.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.liam.takeout.app.ui.theme.P

/** created=false: no live export yet, offer the create action. The tool picks format/part-size itself — never ask the user. */
@Composable
fun PreparationScreen(created: Boolean, onCreate: () -> Unit) =
    if (!created) CreatePrompt(onCreate) else Preparing()

@Composable
private fun CreatePrompt(onCreate: () -> Unit) = Screen {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        IconTile(P.IndigoTint, size = 72.dp, corner = 20.dp) { ExportArrowIcon(36.dp, P.Indigo) }
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.state_create), style = MaterialTheme.typography.headlineSmall, color = P.Ink, textAlign = TextAlign.Center)
    }
    PrimaryButton(stringResource(R.string.state_create), onCreate)
}

@Composable
private fun Preparing() = Screen {
    Text(stringResource(R.string.state_creating), style = MaterialTheme.typography.headlineSmall, color = P.Ink)

    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        ProgressRing(120.dp, fraction = null, stroke = 10.dp) { ExportArrowIcon(40.dp, P.Indigo) }
        Spacer(Modifier.height(22.dp))
        Text(stringResource(R.string.prep_heading), fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = P.Ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.state_preparing), style = MaterialTheme.typography.bodyMedium,
            color = P.Muted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 290.dp),
        )
    }

    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            StepRow(State.DONE, stringResource(R.string.prep_step_created))
            StepRow(State.CURRENT, stringResource(R.string.prep_step_preparing))
            StepRow(State.TODO, stringResource(R.string.prep_step_ready))
        }
    }
    Spacer(Modifier.height(16.dp))

    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = P.IndigoTint) {
        Row(Modifier.padding(horizontal = 15.dp, vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            BellIcon(20.dp, P.Indigo)
            Text(stringResource(R.string.prep_notif), fontSize = 13.sp, color = P.BtnInk)
        }
    }
}

private enum class State { DONE, CURRENT, TODO }

@Composable
private fun StepRow(state: State, label: String) = Row(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
    when (state) {
        State.DONE -> FilledCheckIcon(24.dp, P.Green)
        State.CURRENT -> CircularProgressIndicator(Modifier.size(24.dp), color = P.Indigo, strokeWidth = 3.dp, trackColor = P.Track)
        State.TODO -> Box(Modifier.size(24.dp).border(2.dp, P.Fainter.copy(alpha = 0.55f), CircleShape))
    }
    Text(
        label, fontSize = 14.5.sp,
        fontWeight = if (state == State.CURRENT) FontWeight.SemiBold else if (state == State.DONE) FontWeight.Medium else FontWeight.Normal,
        color = when (state) { State.CURRENT -> P.Indigo; State.TODO -> P.Fainter; else -> P.Ink },
    )
}
