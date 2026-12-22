package com.liam.takeout.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.liam.takeout.app.settings.ThemeMode
import com.liam.takeout.app.ui.AppSettings

private val Shape = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(18.dp),
)

private fun scheme(p: Palette) = (if (p.dark) darkColorScheme() else lightColorScheme()).copy(
    primary = p.Indigo, onPrimary = p.Card, secondary = p.Indigo,
    background = p.Bg, onBackground = p.Ink, surface = p.Card, onSurface = p.Ink,
    surfaceVariant = p.IndigoTint, outline = p.Border, error = p.Orange,
)

/** Theme from [AppSettings]: named/dynamic accent × light/dark/system. Drives the global [P] facade. */
@Composable
fun TakeoutTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.theme) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = resolvePalette(LocalContext.current, settings.themeId, dark)
    P.active = palette // read synchronously by Canvas/drawBehind during this composition's draw
    MaterialTheme(colorScheme = scheme(palette), typography = Type, shapes = Shape, content = content)
}
