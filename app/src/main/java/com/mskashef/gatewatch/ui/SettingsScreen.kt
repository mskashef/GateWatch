package com.mskashef.gatewatch.ui

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mskashef.gatewatch.BuildConfig
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.core.AppLanguage
import com.mskashef.gatewatch.core.CalendarType
import com.mskashef.gatewatch.data.AppSettings
import com.mskashef.gatewatch.data.ExportFormat
import com.mskashef.gatewatch.data.ThemeMode
import com.mskashef.gatewatch.ui.components.SectionCard
import com.mskashef.gatewatch.ui.components.SectionRowDivider
import com.mskashef.gatewatch.ui.components.SettingActionRow
import com.mskashef.gatewatch.ui.components.SettingInfoRow
import com.mskashef.gatewatch.ui.components.SettingSwitchRow

@Composable
fun SettingsScreen(
    settings: AppSettings,
    flowCount: Int,
    dnsCount: Int,
    httpCount: Int,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onCalendarChange: (CalendarType) -> Unit,
    onRetentionChange: (Int) -> Unit,
    onMaskSensitiveHeadersChange: (Boolean) -> Unit,
    onClearLogs: () -> Unit,
    onExport: (ExportFormat) -> Unit
) {
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showCalendarDialog by remember { mutableStateOf(false) }
    var showRetentionDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Appearance & language (ytdl-inspired colored icon badges)
        SectionCard(title = stringResource(R.string.settings_section_appearance)) {
            SettingActionRow(
                icon = Icons.Rounded.Language,
                badgeColor = Color(0xFF1E88E5),
                title = stringResource(R.string.settings_language),
                trailingText = stringResource(
                    if (settings.language == AppLanguage.PERSIAN) R.string.settings_lang_fa else R.string.settings_lang_en
                ),
                showChevron = true,
                onClick = { showLanguageDialog = true }
            )
            SectionRowDivider()
            SettingActionRow(
                icon = Icons.Rounded.Palette,
                badgeColor = Color(0xFF8E24AA),
                title = stringResource(R.string.settings_theme),
                trailingText = stringResource(themeLabelRes(settings.themeMode)),
                showChevron = true,
                onClick = { showThemeDialog = true }
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SectionRowDivider()
                SettingSwitchRow(
                    icon = Icons.Rounded.Palette,
                    badgeColor = Color(0xFFD81B60),
                    title = stringResource(R.string.settings_dynamic_color),
                    subtitle = stringResource(R.string.settings_dynamic_color_desc),
                    checked = settings.dynamicColor,
                    onCheckedChange = onDynamicColorChange
                )
            }
            SectionRowDivider()
            SettingActionRow(
                icon = Icons.Rounded.CalendarMonth,
                badgeColor = Color(0xFF00897B),
                title = stringResource(R.string.settings_calendar),
                trailingText = stringResource(
                    if (settings.calendarType == CalendarType.SOLAR_HIJRI) {
                        R.string.settings_calendar_jalali
                    } else {
                        R.string.settings_calendar_gregorian
                    }
                ),
                showChevron = true,
                onClick = { showCalendarDialog = true }
            )
        }

        // Capture & storage
        SectionCard(title = stringResource(R.string.settings_section_capture)) {
            SettingActionRow(
                icon = Icons.Rounded.History,
                badgeColor = Color(0xFFF57C00),
                title = stringResource(R.string.settings_retention),
                trailingText = stringResource(R.string.settings_retention_days, settings.retentionDays),
                showChevron = true,
                onClick = { showRetentionDialog = true }
            )
            SectionRowDivider()
            SettingSwitchRow(
                icon = Icons.Rounded.PrivacyTip,
                badgeColor = Color(0xFF00798C),
                title = stringResource(R.string.settings_mask_headers),
                subtitle = stringResource(R.string.settings_mask_headers_desc),
                checked = settings.maskSensitiveHeaders,
                onCheckedChange = onMaskSensitiveHeadersChange
            )
            SectionRowDivider()
            SettingActionRow(
                icon = Icons.Rounded.DeleteOutline,
                badgeColor = Color(0xFFE53935),
                title = stringResource(R.string.settings_clear_logs),
                subtitle = stringResource(R.string.settings_clear_logs_desc),
                onClick = { showClearDialog = true }
            )
        }

        // Export
        SectionCard(title = stringResource(R.string.settings_section_export)) {
            SettingActionRow(
                icon = Icons.Rounded.Description,
                badgeColor = Color(0xFF43A047),
                title = stringResource(R.string.action_export_csv),
                subtitle = stringResource(R.string.settings_export_csv_desc),
                showChevron = true,
                onClick = { onExport(ExportFormat.CSV) }
            )
            SectionRowDivider()
            SettingActionRow(
                icon = Icons.Rounded.DataObject,
                badgeColor = Color(0xFF00ACC1),
                title = stringResource(R.string.action_export_json),
                subtitle = stringResource(R.string.settings_export_json_desc),
                showChevron = true,
                onClick = { onExport(ExportFormat.JSON) }
            )
        }

        // About
        SectionCard(title = stringResource(R.string.settings_section_about)) {
            SettingInfoRow(
                icon = Icons.Rounded.Speed,
                badgeColor = Color(0xFF3949AB),
                label = stringResource(R.string.settings_engine),
                value = stringResource(R.string.settings_engine_value)
            )
            SectionRowDivider()
            SettingInfoRow(
                icon = Icons.Rounded.VerifiedUser,
                badgeColor = Color(0xFF00796B),
                label = stringResource(R.string.settings_privacy),
                value = stringResource(R.string.settings_privacy_value)
            )
            SectionRowDivider()
            SettingInfoRow(
                icon = Icons.Rounded.Code,
                badgeColor = Color(0xFF5C6BC0),
                label = stringResource(R.string.settings_license),
                value = stringResource(R.string.settings_license_value)
            )
            SectionRowDivider()
            SettingInfoRow(
                icon = Icons.Rounded.Info,
                badgeColor = Color(0xFF6D4C41),
                label = stringResource(R.string.settings_version),
                value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
    }

    if (showLanguageDialog) {
        OptionPickerDialog(
            title = stringResource(R.string.settings_language),
            options = listOf(
                AppLanguage.PERSIAN to stringResource(R.string.settings_lang_fa),
                AppLanguage.ENGLISH to stringResource(R.string.settings_lang_en)
            ),
            selected = settings.language,
            onSelect = {
                onLanguageChange(it)
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showThemeDialog) {
        OptionPickerDialog(
            title = stringResource(R.string.settings_theme),
            options = ThemeMode.entries.map { it to stringResource(themeLabelRes(it)) },
            selected = settings.themeMode,
            onSelect = {
                onThemeChange(it)
                showThemeDialog = false
            },
            onDismiss = { showThemeDialog = false }
        )
    }

    if (showCalendarDialog) {
        OptionPickerDialog(
            title = stringResource(R.string.settings_calendar),
            options = listOf(
                CalendarType.SOLAR_HIJRI to stringResource(R.string.settings_calendar_jalali),
                CalendarType.GREGORIAN to stringResource(R.string.settings_calendar_gregorian)
            ),
            selected = settings.calendarType,
            onSelect = {
                onCalendarChange(it)
                showCalendarDialog = false
            },
            onDismiss = { showCalendarDialog = false }
        )
    }

    if (showRetentionDialog) {
        OptionPickerDialog(
            title = stringResource(R.string.settings_retention),
            options = listOf(3, 7, 14, 30, 90).map { it to stringResource(R.string.settings_retention_days, it) },
            selected = settings.retentionDays,
            onSelect = {
                onRetentionChange(it)
                showRetentionDialog = false
            },
            onDismiss = { showRetentionDialog = false }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.settings_clear_confirm_title)) },
            text = { Text(stringResource(R.string.settings_clear_confirm_body, flowCount, dnsCount, httpCount)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearLogs()
                    }
                ) {
                    Text(stringResource(R.string.action_clear), color = Color(0xFFE53935))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

private fun themeLabelRes(mode: ThemeMode): Int = when (mode) {
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
    ThemeMode.AMOLED -> R.string.settings_theme_amoled
}

@Composable
private fun <T> OptionPickerDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(value) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = value == selected, onClick = { onSelect(value) })
                        Text(text = label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
