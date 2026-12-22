package com.liam.takeout.app.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color

/** A selectable theme = an id, a display name, and its accent color (the rest is derived). */
data class ThemeDef(val id: String, val label: String, val accent: Color)

/** "Material You" — accent taken from the device wallpaper (API 31+). */
const val DYNAMIC_ID = "dynamic"

/** The built-in accents (plus Material You, handled separately). At least ten, default first. */
val THEMES: List<ThemeDef> = listOf(
    ThemeDef("indigo", "Indigo", Color(0xFF5B5BD6)),
    ThemeDef("ocean", "Océan", Color(0xFF0EA5E9)),
    ThemeDef("emerald", "Émeraude", Color(0xFF059669)),
    ThemeDef("forest", "Forêt", Color(0xFF15803D)),
    ThemeDef("violet", "Violet", Color(0xFF7C3AED)),
    ThemeDef("fuchsia", "Fuchsia", Color(0xFFC026D3)),
    ThemeDef("rose", "Rose", Color(0xFFE11D73)),
    ThemeDef("coral", "Corail", Color(0xFFF43F5E)),
    ThemeDef("amber", "Ambre", Color(0xFFD97706)),
    ThemeDef("teal", "Cyan", Color(0xFF0891B2)),
    ThemeDef("slate", "Ardoise", Color(0xFF475569)),
)

fun themeById(id: String?): ThemeDef = THEMES.firstOrNull { it.id == id } ?: THEMES.first()

/** Accent from the system dynamic scheme, or null below API 31 (where Material You is unavailable). */
fun dynamicAccent(context: Context, dark: Boolean): Color? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    return scheme.primary
}

/** Resolves the palette for a stored theme id (Material You included) and a dark flag. */
fun resolvePalette(context: Context, themeId: String?, dark: Boolean): Palette {
    val accent = if (themeId == DYNAMIC_ID) dynamicAccent(context, dark) ?: themeById("indigo").accent
                 else themeById(themeId).accent
    return paletteFor(accent, dark)
}
