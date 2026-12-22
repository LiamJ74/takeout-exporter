package com.liam.takeout.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb

/** All themeable color roles. Built by [paletteFor] from one accent + a dark flag. */
data class Palette(
    val Bg: Color, val Card: Color, val Border: Color, val Divider: Color,
    val Ink: Color, val Muted: Color, val Faint: Color, val Fainter: Color,
    val Indigo: Color, val IndigoTint: Color, val CheckTint: Color,
    val Green: Color, val GreenTint: Color, val GreenInk: Color,
    val Orange: Color, val OrangeTint: Color,
    val Track: Color, val BtnBorder: Color, val BtnInk: Color, val Dashed: Color,
    /** Signature-gradient stops (accent → hue-shifted accent) and a faint background wash, all derived from the accent. */
    val Grad1: Color, val Grad2: Color, val Wash: Color,
    val dark: Boolean,
)

/** Rotate a colour's hue by [deg] (keeps saturation/value) — gives an analogous second gradient stop. */
private fun hueShift(c: Color, deg: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    hsv[0] = ((hsv[0] + deg) % 360f + 360f) % 360f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * Global active palette behind the [P] facade. One window = one theme, so a single swappable
 * instance lets every `P.X` read (composable, Canvas, drawBehind) see the current theme with no
 * per-call migration. [TakeoutTheme] sets it; a theme change recomposes the tree and re-reads it.
 * ponytail: process-global, fine for a single-Activity app; revisit if multi-window theming matters.
 */
object P {
    @Volatile var active: Palette = paletteFor(Color(0xFF5B5BD6), dark = false)
    val Bg get() = active.Bg
    val Card get() = active.Card
    val Border get() = active.Border
    val Divider get() = active.Divider
    val Ink get() = active.Ink
    val Muted get() = active.Muted
    val Faint get() = active.Faint
    val Fainter get() = active.Fainter
    val Indigo get() = active.Indigo
    val IndigoTint get() = active.IndigoTint
    val CheckTint get() = active.CheckTint
    val Green get() = active.Green
    val GreenTint get() = active.GreenTint
    val GreenInk get() = active.GreenInk
    val Orange get() = active.Orange
    val OrangeTint get() = active.OrangeTint
    val Track get() = active.Track
    val BtnBorder get() = active.BtnBorder
    val BtnInk get() = active.BtnInk
    val Dashed get() = active.Dashed
    val Grad1 get() = active.Grad1
    val Grad2 get() = active.Grad2
    val Wash get() = active.Wash
}

/** Builds a full palette from a single accent color. Neutrals and status colors are fixed per mode;
 *  every accent tint is derived so adding a theme is just picking one color. */
fun paletteFor(accent: Color, dark: Boolean): Palette = if (dark) {
    val bg = Color(0xFF131319); val card = Color(0xFF1C1C24)
    Palette(
        Bg = bg, Card = card, Border = Color(0xFF2B2B37), Divider = Color(0xFF24242F),
        Ink = Color(0xFFECECF4), Muted = Color(0xFFABABBF), Faint = Color(0xFF8C8C9E), Fainter = Color(0xFF6E6E80),
        Indigo = lighten(accent, 0.12f), IndigoTint = lerp(accent, card, 0.80f), CheckTint = lerp(accent, card, 0.74f),
        Green = Color(0xFF2FB68A), GreenTint = lerp(Color(0xFF2FB68A), card, 0.80f), GreenInk = Color(0xFF8FE3C4),
        Orange = Color(0xFFF4813C), OrangeTint = lerp(Color(0xFFF4813C), card, 0.80f),
        Track = Color(0xFF2E2E3B), BtnBorder = Color(0xFF3A3A4A), BtnInk = Color(0xFFC6C6D6), Dashed = Color(0xFF3C3C4C),
        Grad1 = lighten(accent, 0.12f), Grad2 = hueShift(lighten(accent, 0.12f), 34f), Wash = lerp(accent, bg, 0.88f),
        dark = true,
    )
} else {
    val bg = Color(0xFFFBFAF8); val card = Color(0xFFFFFFFF)
    Palette(
        Bg = bg, Card = card, Border = Color(0xFFECECF2), Divider = Color(0xFFEFEFF4),
        Ink = Color(0xFF1A1A2E), Muted = Color(0xFF6E6E82), Faint = Color(0xFF8A8A9C), Fainter = Color(0xFF9A9AAC),
        Indigo = accent, IndigoTint = lerp(accent, bg, 0.90f), CheckTint = lerp(accent, bg, 0.85f),
        Green = Color(0xFF0E9F6E), GreenTint = Color(0xFFE8F7F0), GreenInk = Color(0xFF0A6B4A),
        Orange = Color(0xFFC2410C), OrangeTint = Color(0xFFFFF1E8),
        Track = lerp(accent, bg, 0.88f), BtnBorder = Color(0xFFD8D8E6), BtnInk = Color(0xFF4B4B63), Dashed = Color(0xFFCFCFE0),
        Grad1 = accent, Grad2 = hueShift(accent, 34f), Wash = lerp(accent, bg, 0.93f),
        dark = false,
    )
}

private fun lighten(c: Color, amount: Float) = lerp(c, Color.White, amount)
