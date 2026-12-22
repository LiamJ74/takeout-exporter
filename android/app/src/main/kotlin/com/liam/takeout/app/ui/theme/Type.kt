package com.liam.takeout.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/*
 * ponytail: system sans for now (Grotesk/Inter are aliases). The mockups call for
 * Inter (body) + Space Grotesk (display); swap these two families for the real fonts
 * via downloadable Google Fonts or bundled TTFs once the provider is wired — every
 * screen already references Grotesk/Inter, so only this file changes.
 */
val Inter = FontFamily.SansSerif
val Grotesk = FontFamily.SansSerif

/** Negative tracking on the big display headings matches the mockup. */
val Type = Typography().run {
    val display = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Bold)
    copy(
        headlineLarge = display.copy(fontSize = 33.sp, lineHeight = 37.sp, letterSpacing = (-0.6).sp),
        headlineMedium = display.copy(fontSize = 28.sp, letterSpacing = (-0.4).sp),
        headlineSmall = display.copy(fontSize = 22.sp, letterSpacing = (-0.3).sp),
        titleLarge = display.copy(fontSize = 21.sp, letterSpacing = (-0.3).sp),
        titleMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp),
        bodyLarge = TextStyle(fontFamily = Inter, fontSize = 15.5.sp, lineHeight = 23.sp),
        bodyMedium = TextStyle(fontFamily = Inter, fontSize = 14.5.sp, lineHeight = 21.sp),
        labelLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
        labelMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 13.sp),
    )
}
