package com.liam.takeout.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liam.takeout.app.R
import com.liam.takeout.app.dest.DestKind
import com.liam.takeout.app.ui.theme.P

/** Each destination service's brand colour (fixed, theme-independent) — tints the glyph/wash for kinds without a real logo. */
fun brandColor(kind: DestKind): Color = when (kind) {
    DestKind.KDRIVE -> Color(0xFF1A7DF0) // Infomaniak kDrive blue
    DestKind.S3 -> Color(0xFF2F9E44)     // object-storage green (S3 / Backblaze B2 bucket)
    DestKind.WEBDAV -> Color(0xFF4C6EF5)
    DestKind.FTP -> Color(0xFF7048E8)
    DestKind.SFTP -> Color(0xFF0CA678)
    DestKind.SCP -> Color(0xFF5C6370)
    DestKind.LOCAL -> Color(0xFFF76707)
}

/** A real, bundled provider logo (official asset). [bleed]=true means it carries its own background (no wash/padding). */
private data class Logo(val res: Int, val wash: Color, val bleed: Boolean)

/**
 * The real provider logo for this destination, or null when the kind is a bare protocol (WebDAV/FTP/SFTP/SCP/local).
 * S3 is protocol-level, so the provider is read from the endpoint (Backblaze B2 vs AWS S3).
 */
private fun logoFor(kind: DestKind, endpoint: String): Logo? = when (kind) {
    DestKind.KDRIVE -> Logo(R.drawable.logo_kdrive, Color(0xFFEDF2FF), bleed = false)
    DestKind.S3 -> if (endpoint.contains("backblaze", ignoreCase = true))
        Logo(R.drawable.logo_backblaze, Color(0xFFFCEFEF), bleed = false)
    else Logo(R.drawable.logo_s3, Color.Transparent, bleed = true) // AWS S3 icon has its own green tile
    else -> null
}

/** Brand-ish vector mark for the protocol kinds that have no real logo, drawn in the brand colour. */
@Composable
fun kindGlyph(kind: DestKind, size: Dp) {
    val c = brandColor(kind)
    when (kind) {
        DestKind.WEBDAV -> GlobeIcon(size, c)
        DestKind.FTP -> TransferArrowsIcon(size, c)
        DestKind.SFTP, DestKind.SCP -> LockIcon(size, c)
        DestKind.LOCAL -> DeviceIcon(size, c)
        else -> ServerIcon(size, c) // unreachable for logo'd kinds; safe fallback
    }
}

/** Destination icon: the real provider logo when we have one, else a tinted brand glyph. */
@Composable
fun kindIcon(kind: DestKind, endpoint: String = "", tile: Dp = 34.dp, corner: Dp = 10.dp, glyph: Dp = 18.dp) {
    val logo = logoFor(kind, endpoint)
    if (logo != null) {
        Box(Modifier.size(tile).clip(RoundedCornerShape(corner)).background(logo.wash), Alignment.Center) {
            Image(
                painterResource(logo.res), contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().then(if (logo.bleed) Modifier else Modifier.padding(tile * 0.18f)),
            )
        }
    } else {
        IconTile(brandColor(kind).copy(alpha = 0.13f), size = tile, corner = corner) { kindGlyph(kind, glyph) }
    }
}

/** Compact destination row used on the Ready and Done screens. */
@Composable
fun DestRow(label: String, kind: DestKind, endpoint: String = "", trailing: @Composable (() -> Unit)? = null) =
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp), color = P.Card, border = BorderStroke(1.dp, P.Border)) {
        Row(Modifier.padding(horizontal = 15.dp, vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            kindIcon(kind, endpoint)
            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, color = P.Ink, modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
    }
