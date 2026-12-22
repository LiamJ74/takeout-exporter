package com.liam.takeout.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.os.LocaleListCompat
import com.liam.takeout.app.R
import com.liam.takeout.app.settings.NetworkPolicy
import com.liam.takeout.app.settings.ThemeMode
import com.liam.takeout.app.ui.*
import com.liam.takeout.app.ui.theme.DYNAMIC_ID
import com.liam.takeout.app.ui.theme.P
import com.liam.takeout.app.ui.theme.THEMES

@Composable
fun SettingsScreen(settings: AppSettings, onBack: () -> Unit, onDestinations: () -> Unit) {
    Column(Modifier.fillMaxSize().background(P.Bg)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { BackIcon(22.dp, P.Ink) }
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall, color = P.Ink)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Spacer(Modifier.height(4.dp))

            Section(stringResource(R.string.settings_appearance)) {
                SectionLabel(stringResource(R.string.settings_theme))
                ThemeSwatches(settings)
                Spacer(Modifier.height(14.dp))
                SectionLabel(stringResource(R.string.settings_mode))
                Segmented(
                    listOf(
                        stringResource(R.string.mode_system) to ThemeMode.SYSTEM,
                        stringResource(R.string.mode_light) to ThemeMode.LIGHT,
                        stringResource(R.string.mode_dark) to ThemeMode.DARK,
                    ),
                    settings.theme, settings::chooseTheme,
                )
            }

            Section(stringResource(R.string.settings_language)) { LanguageRow() }

            Section(stringResource(R.string.settings_network)) {
                Segmented(
                    listOf(
                        stringResource(R.string.network_wifi_only) to NetworkPolicy.WIFI_ONLY,
                        stringResource(R.string.network_mobile) to NetworkPolicy.ALLOW_MOBILE,
                    ),
                    settings.network, settings::chooseNetwork,
                )
                Spacer(Modifier.height(12.dp))
                ToggleRow(
                    stringResource(R.string.network_roaming_guard), stringResource(R.string.network_roaming_desc),
                    settings.blockRoaming, settings::chooseBlockRoaming,
                )
            }

            Section(stringResource(R.string.settings_data)) {
                LinkRow(stringResource(R.string.destinations_title), stringResource(R.string.settings_destinations_desc), onDestinations)
            }

            InfoNote(stringResource(R.string.done_shield), Modifier.padding(vertical = 8.dp), leading = { ShieldCheckIcon(16.dp, P.Green) })
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** A language and its endonym (own-language name), shown in the picker. tag = BCP47 for setApplicationLocales. */
private data class Lang(val tag: String, val native: String)

private val LANGUAGES = listOf(
    Lang("fr", "Français"), Lang("en", "English"), Lang("es", "Español"),
    Lang("pt", "Português"), Lang("pt-BR", "Português (Brasil)"), Lang("de", "Deutsch"),
    Lang("it", "Italiano"), Lang("nl", "Nederlands"), Lang("ru", "Русский"),
    Lang("uk", "Українська"), Lang("pl", "Polski"), Lang("cs", "Čeština"),
    Lang("ro", "Română"), Lang("hu", "Magyar"), Lang("el", "Ελληνικά"),
    Lang("tr", "Türkçe"), Lang("sv", "Svenska"), Lang("da", "Dansk"),
    Lang("nb", "Norsk"), Lang("fi", "Suomi"), Lang("ar", "العربية"),
    Lang("he", "עברית"), Lang("hi", "हिन्दी"), Lang("th", "ไทย"),
    Lang("vi", "Tiếng Việt"), Lang("id", "Bahasa Indonesia"), Lang("ja", "日本語"),
    Lang("ko", "한국어"), Lang("zh-CN", "简体中文"), Lang("zh-TW", "繁體中文"),
)

/** Per-app language: AppCompat applies and persists it (framework LocaleManager on API 33+). */
@Composable
private fun LanguageRow() {
    var open by remember { mutableStateOf(false) }
    val locales = AppCompatDelegate.getApplicationLocales()
    val tag = if (locales.isEmpty) "" else locales.toLanguageTags().substringBefore(',')
    val label = if (tag.isEmpty()) stringResource(R.string.language_system)
    else LANGUAGES.firstOrNull { it.tag.equals(tag, ignoreCase = true) }?.native ?: tag
    LinkRow(stringResource(R.string.settings_language), label) { open = true }
    if (open) Dialog(onDismissRequest = { open = false }) {
        Surface(shape = RoundedCornerShape(18.dp), color = P.Card, border = androidx.compose.foundation.BorderStroke(1.dp, P.Border)) {
            Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                val pick = { t: String ->
                    AppCompatDelegate.setApplicationLocales(if (t.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(t))
                    open = false
                }
                LangRow(stringResource(R.string.language_system), tag.isEmpty()) { pick("") }
                LANGUAGES.forEach { l -> LangRow(l.native, l.tag.equals(tag, ignoreCase = true)) { pick(l.tag) } }
            }
        }
    }
}

@Composable
private fun LangRow(name: String, selected: Boolean, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f), color = if (selected) P.Indigo else P.Ink, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
        if (selected) CheckLineIcon(18.dp, P.Indigo)
    }

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = AppCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = P.Ink)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun ThemeSwatches(settings: AppSettings) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        THEMES.forEach { Swatch(it.accent, settings.themeId == it.id) { settings.chooseThemeId(it.id) } }
        // Material You: wallpaper-tinted, shown with the app's accent as a hint.
        Swatch(P.Indigo, settings.themeId == DYNAMIC_ID, dynamic = true) { settings.chooseThemeId(DYNAMIC_ID) }
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, dynamic: Boolean = false, onClick: () -> Unit) = Box(
    Modifier.size(38.dp).clip(CircleShape).background(color)
        .then(if (selected) Modifier.border(3.dp, P.Ink, CircleShape) else Modifier.border(1.dp, P.Border, CircleShape))
        .clickable(onClick = onClick),
    Alignment.Center,
) { if (dynamic) Text("✦", color = Color.White, fontSize = 15.sp) else if (selected) CheckLineIcon(18.dp, Color.White) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Segmented(options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) =
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (label, value) ->
            SegmentedButton(
                selected = selected == value, onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                colors = SegmentedButtonDefaults.colors(activeContainerColor = P.IndigoTint, activeContentColor = P.Indigo, inactiveContainerColor = P.Card),
            ) { Text(label, fontSize = 13.sp) }
        }
    }

@Composable
private fun ToggleRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.5.sp, color = P.Ink, fontWeight = FontWeight.Medium)
            Text(desc, fontSize = 12.5.sp, color = P.Faint, lineHeight = 16.sp)
        }
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = P.Indigo, checkedThumbColor = P.Card))
    }

@Composable
private fun LinkRow(title: String, desc: String, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.5.sp, color = P.Ink, fontWeight = FontWeight.Medium)
            Text(desc, fontSize = 12.5.sp, color = P.Faint)
        }
        BackIcon(18.dp, P.Faint, flip = true)
    }
