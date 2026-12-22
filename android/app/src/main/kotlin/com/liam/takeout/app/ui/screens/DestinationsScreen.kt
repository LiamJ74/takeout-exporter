package com.liam.takeout.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liam.takeout.app.R
import com.liam.takeout.app.dest.DestConfig
import com.liam.takeout.app.dest.DestKind
import com.liam.takeout.app.dest.TestResult
import com.liam.takeout.app.ui.*
import com.liam.takeout.app.ui.theme.P
import java.util.UUID

private fun kindLabel(k: DestKind) = when (k) {
    DestKind.S3 -> R.string.dest_kind_s3
    DestKind.WEBDAV -> R.string.dest_kind_webdav
    DestKind.FTP -> R.string.dest_kind_ftp
    DestKind.SFTP -> R.string.dest_kind_sftp
    DestKind.SCP -> R.string.dest_kind_scp
    DestKind.KDRIVE -> R.string.dest_kind_kdrive
    DestKind.LOCAL -> R.string.dest_kind_local
}

private fun fieldLabel(f: String) = when (f) {
    "endpoint" -> R.string.field_endpoint; "region" -> R.string.field_region; "bucket" -> R.string.field_bucket
    "accessKey" -> R.string.field_access_key; "url" -> R.string.field_url; "host" -> R.string.field_host
    "port" -> R.string.field_port; "user" -> R.string.field_user; "driveId" -> R.string.field_drive_id
    else -> R.string.field_label
}

private fun helpOf(k: DestKind) = when (k) {
    DestKind.S3 -> R.string.help_s3
    DestKind.WEBDAV -> R.string.help_webdav
    DestKind.FTP -> R.string.help_ftp
    DestKind.SFTP, DestKind.SCP -> R.string.help_sftp
    DestKind.KDRIVE -> R.string.help_kdrive
    DestKind.LOCAL -> R.string.help_local
}

private fun fieldsOf(k: DestKind) = when (k) {
    DestKind.S3 -> listOf("endpoint", "region", "bucket", "accessKey")
    DestKind.WEBDAV -> listOf("url", "user")
    DestKind.FTP, DestKind.SFTP, DestKind.SCP -> listOf("host", "port", "user")
    DestKind.KDRIVE -> listOf("driveId")
    DestKind.LOCAL -> emptyList()
}

private fun build(kind: DestKind, v: Map<String, String>, treeUri: String) = DestConfig(
    id = UUID.randomUUID().toString(), kind = kind, label = v["label"].orEmpty().ifBlank { kind.name },
    endpoint = v["endpoint"].orEmpty(), region = v["region"].orEmpty().ifBlank { "us-east-1" }, bucket = v["bucket"].orEmpty(),
    accessKey = v["accessKey"].orEmpty(), url = v["url"].orEmpty(), host = v["host"].orEmpty(),
    port = v["port"]?.toIntOrNull() ?: 0, user = v["user"].orEmpty(), driveId = v["driveId"].orEmpty(), treeUri = treeUri,
)

@Composable
fun DestinationsScreen(
    dests: List<DestConfig>,
    results: Map<String, TestResult>,
    pickedTree: String?,
    onPickFolder: () -> Unit,
    onAdd: (DestConfig, String) -> Unit,
    onTest: (DestConfig) -> Unit,
    onDelete: (DestConfig) -> Unit,
    onContinue: (() -> Unit)?,
) {
    var adding by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(P.Bg)) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp)) {
            Text(stringResource(R.string.destinations_title), style = MaterialTheme.typography.headlineSmall, color = P.Ink)
            Text(stringResource(R.string.destinations_subtitle), fontSize = 13.sp, color = P.Faint, modifier = Modifier.padding(top = 2.dp))
        }

        LazyColumn(Modifier.weight(1f).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            if (dests.isEmpty() && !adding) item {
                Text(stringResource(R.string.destinations_empty), color = P.Muted, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
            }
            items(dests, key = { it.id }) { d -> DestCard(d, results[d.id], onTest, onDelete) }
            item {
                if (adding) AddForm(pickedTree, onPickFolder) { cfg, secret -> onAdd(cfg, secret); adding = false }
                else DashedAddButton { adding = true }
            }
            if (!adding) item {
                Text(stringResource(R.string.destinations_more), color = P.Fainter, fontSize = 12.5.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }

        if (onContinue != null) Column(Modifier.fillMaxWidth().drawBehind {
            drawLine(P.Divider, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(size.width, 0f), 1.dp.toPx())
        }.padding(horizontal = 20.dp, vertical = 16.dp)) {
            PrimaryButton(stringResource(R.string.destinations_continue), onContinue, enabled = dests.isNotEmpty())
        }
    }
}

@Composable
private fun DestCard(d: DestConfig, result: TestResult?, onTest: (DestConfig) -> Unit, onDelete: (DestConfig) -> Unit) = AppCard(Modifier.fillMaxWidth()) {
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        kindIcon(d.kind, d.endpoint, tile = 44.dp, corner = 12.dp, glyph = 24.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(d.label, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp, color = P.Ink)
            when {
                result == null -> Text(stringResource(kindLabel(d.kind)), fontSize = 13.sp, color = P.Faint)
                result.ok -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    CheckLineIcon(14.dp, P.Green); Text(stringResource(R.string.destinations_test_ok), fontSize = 13.sp, color = P.Green, fontWeight = FontWeight.Medium)
                }
                else -> Text(stringResource(R.string.destinations_test_fail, str(result.reasonKey)), fontSize = 13.sp, color = P.Orange)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (d.kind != DestKind.LOCAL) OutlinedButton(
                { onTest(d) }, Modifier.heightIn(min = 36.dp), shape = RoundedCornerShape(11.dp),
                border = BorderStroke(1.dp, P.BtnBorder), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = P.Card, contentColor = P.BtnInk),
            ) { Text(stringResource(R.string.destinations_test), fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
            TextButton({ onDelete(d) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                Text(stringResource(R.string.destinations_delete), fontSize = 12.sp, color = P.Faint)
            }
        }
    }
}

@Composable
private fun DashedAddButton(onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .drawBehind {
            drawRoundRect(P.Dashed, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(11f, 9f))), cornerRadius = CornerRadius(16.dp.toPx()))
        }
        .clickable(onClick = onClick).padding(15.dp),
    Alignment.Center,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        PlusIcon(20.dp, P.Indigo)
        Text(stringResource(R.string.destinations_add), fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, color = P.Indigo)
    }
}

@Composable
private fun AddForm(pickedTree: String?, onPickFolder: () -> Unit, onSave: (DestConfig, String) -> Unit) {
    var kind by remember { mutableStateOf(DestKind.S3) }
    val v: SnapshotStateMap<String, String> = remember { mutableStateMapOf() }
    var secret by remember { mutableStateOf("") }
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DestKind.entries.forEach { k -> FilterChip(kind == k, { kind = k }, { Text(stringResource(kindLabel(k))) }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ⓘ", color = P.Indigo, fontSize = 13.sp)
                Text(stringResource(helpOf(kind)), color = P.Muted, fontSize = 12.5.sp, lineHeight = 17.sp)
            }
            (listOf("label") + fieldsOf(kind)).forEach { f ->
                OutlinedTextField(v[f].orEmpty(), { v[f] = it }, label = { Text(stringResource(fieldLabel(f))) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            if (kind == DestKind.LOCAL) SecondaryButton(stringResource(R.string.destinations_pick_folder), onPickFolder, Modifier.fillMaxWidth())
            else OutlinedTextField(secret, { secret = it }, label = { Text(stringResource(R.string.field_secret)) }, singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            PrimaryButton(stringResource(R.string.destinations_save), { onSave(build(kind, v, pickedTree.orEmpty()), secret) }, enabled = kind != DestKind.LOCAL || pickedTree != null)
        }
    }
}
