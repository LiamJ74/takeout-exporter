package com.liam.takeout.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liam.takeout.app.R
import com.liam.takeout.app.ui.theme.Inter
import com.liam.takeout.app.ui.theme.P

/** Export size the way Google Takeout shows it (Go/Mo, base 1000). */
@Composable
fun sizeText(bytes: Long): String {
    val gb = bytes / 1_000_000_000.0
    return if (gb >= 1) stringResource(R.string.export_size_gb, Math.round(gb).toInt())
    else stringResource(R.string.export_size_mb, Math.round(bytes / 1_000_000.0).toInt())
}

/** Resolves a string-resource key (Txt / TestResult.reasonKey) to its text. Unknown key -> generic error. */
@Composable
fun str(key: String?): String {
    val c = LocalContext.current
    val id = key?.let { c.resources.getIdentifier(it, "string", c.packageName) } ?: 0
    return c.getString(if (id != 0) id else R.string.error_generic)
}

/** Page scaffold: warm background + a column with the standard gutter. */
@Composable
fun Screen(
    padding: PaddingValues = PaddingValues(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 28.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) = Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to P.Wash, 0.42f to P.Bg))) {
    Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = horizontalAlignment, content = content)
}

/** The signature accent gradient, derived from the active theme's accent. Reused on CTAs and hero numbers. */
val accentBrush: Brush @Composable get() = Brush.horizontalGradient(listOf(P.Grad1, P.Grad2))

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val fill = if (enabled) accentBrush else SolidColor(P.Dashed)
    Button(
        onClick, modifier.fillMaxWidth().height(54.dp), enabled = enabled,
        shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(),
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = P.Card, disabledContainerColor = Color.Transparent, disabledContentColor = P.Fainter),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp, pressedElevation = 2.dp),
    ) {
        Box(Modifier.fillMaxSize().background(fill), contentAlignment = Alignment.Center) {
            Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        }
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    OutlinedButton(
        onClick, modifier.height(52.dp), shape = RoundedCornerShape(15.dp),
        border = BorderStroke(1.dp, P.BtnBorder),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = P.Card, contentColor = P.BtnInk),
    ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }

/** Tonal (indigo-tint) action — "Voir la fin", notification banner. */
@Composable
fun TonalButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    Button(
        onClick, modifier.height(52.dp), shape = RoundedCornerShape(15.dp),
        colors = ButtonDefaults.buttonColors(containerColor = P.IndigoTint, contentColor = P.Indigo),
        elevation = null,
    ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }

/** White rounded card with the hairline border. Caller supplies its own inner padding/layout. */
@Composable
fun AppCard(modifier: Modifier = Modifier, radius: Dp = 18.dp, content: @Composable () -> Unit) =
    Surface(modifier, shape = RoundedCornerShape(radius), color = P.Card, border = BorderStroke(1.dp, P.Border), content = content)

/** Tinted rounded-square icon holder. */
@Composable
fun IconTile(bg: Color, modifier: Modifier = Modifier, size: Dp = 44.dp, corner: Dp = 12.dp, icon: @Composable () -> Unit) =
    Box(modifier.size(size).clip(RoundedCornerShape(corner)).background(bg), Alignment.Center) { icon() }

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) =
    Text(text.uppercase(), modifier, color = P.Faint, fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 0.4.sp)

/** Centered caption, optionally with a leading glyph — the reassurance footers. */
@Composable
fun InfoNote(text: String, modifier: Modifier = Modifier, leading: @Composable (() -> Unit)? = null) =
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) { leading(); Spacer(Modifier.width(7.dp)) }
        Text(text, color = P.Faint, fontSize = 12.5.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
    }

/**
 * Circular progress. [fraction] null = indeterminate (a rotating arc); otherwise a determinate sweep.
 * Honors reduced-motion: the indeterminate arc holds still when the user disabled animations.
 */
@Composable
fun ProgressRing(size: Dp, fraction: Float?, stroke: Dp = 13.dp, modifier: Modifier = Modifier, center: @Composable BoxScope.() -> Unit = {}) {
    val rot by rememberInfiniteTransition("ring").animateFloat(
        0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "rot",
    )
    val sweep = Brush.sweepGradient(listOf(P.Grad1, P.Grad2, P.Grad1))
    Box(modifier.size(size), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = stroke.toPx()
            val d = this.size.minDimension - sw
            val tl = Offset(sw / 2, sw / 2); val sz = Size(d, d)
            drawArc(P.Track, 0f, 360f, false, tl, sz, style = Stroke(sw))
            if (fraction != null) drawArc(sweep, -90f, fraction.coerceIn(0f, 1f) * 360f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
            else drawArc(sweep, -90f + rot, 90f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        }
        center()
    }
}

@Composable
fun CenterNote(text: String) = Box(Modifier.fillMaxSize().background(P.Bg).padding(24.dp), Alignment.Center) {
    Text(text, color = P.Muted, textAlign = TextAlign.Center)
}
