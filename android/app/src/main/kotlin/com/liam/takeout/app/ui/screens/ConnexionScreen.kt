package com.liam.takeout.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liam.takeout.app.R
import com.liam.takeout.app.ui.*
import com.liam.takeout.app.ui.theme.Grotesk
import com.liam.takeout.app.ui.theme.P

@Composable
fun ConnexionScreen(onSignIn: () -> Unit) = Screen(PaddingValues(start = 28.dp, end = 28.dp, top = 40.dp, bottom = 32.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconTile(P.Indigo, size = 46.dp, corner = 14.dp) { AppLogoIcon(26.dp, P.Card) }
        Text(stringResource(R.string.app_name), fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 19.sp, letterSpacing = (-0.2).sp, color = P.Ink)
    }

    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
        Text(stringResource(R.string.connexion_headline), style = MaterialTheme.typography.headlineLarge, color = P.Ink)
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.connexion_pitch), style = MaterialTheme.typography.bodyLarge, color = P.Muted)
        Spacer(Modifier.height(28.dp))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Bullet(stringResource(R.string.connexion_point1))
            Bullet(stringResource(R.string.connexion_point2))
            Bullet(stringResource(R.string.connexion_point3))
        }
    }

    PrimaryButton(stringResource(R.string.connexion_cta), onSignIn)
    Spacer(Modifier.height(14.dp))
    InfoNote(stringResource(R.string.connexion_subtitle))
}

@Composable
private fun Bullet(text: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
    FeatureCheckIcon(22.dp)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = P.Ink)
}
