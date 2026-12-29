package com.mskashef.gatewatch.ui

import android.os.Build
import androidx.compose.foundation.ScrollState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Http
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mskashef.gatewatch.BuildConfig
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.core.AppLanguage
import com.mskashef.gatewatch.core.CalendarType
import com.mskashef.gatewatch.data.AppSettings
import com.mskashef.gatewatch.data.ExportFormat
import com.mskashef.gatewatch.data.ThemeMode
import com.mskashef.gatewatch.inspect.CaInfo
import com.mskashef.gatewatch.ui.components.SectionCard
import com.mskashef.gatewatch.ui.components.SectionRowDivider
import com.mskashef.gatewatch.ui.components.SettingActionRow
import com.mskashef.gatewatch.ui.components.SettingInfoRow
import com.mskashef.gatewatch.ui.components.SettingSwitchRow
import com.mskashef.gatewatch.vpn.Socks5Probe
import com.mskashef.gatewatch.vpn.Socks5ProbeResult
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: AppSettings,
    flowCount: Int,
    dnsCount: Int,
    httpCount: Int,
    caInfo: CaInfo,
    isCaInstalled: Boolean,
    scrollState: ScrollState = rememberScrollState(),
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onCalendarChange: (CalendarType) -> Unit,
    onRetentionChange: (Int) -> Unit,
    onTrafficLoggingChange: (Boolean) -> Unit,
    onOpenRouting: () -> Unit,
    onMaskSensitiveHeadersChange: (Boolean) -> Unit,
    onSaveUpstreamProxy: (Boolean, String, Int, String, String, String?) -> Unit,
    onOpenProxyAppPicker: () -> Unit,
    onToggleTlsInspection: (Boolean) -> Unit,
    onOpenInspectAppsPicker: () -> Unit,
    onExportCa: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onOpenHttpInspector: () -> Unit,
    onClearLogs: () -> Unit,
    onExport: (ExportFormat) -> Unit
) {
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showCalendarDialog by remember { mutableStateOf(false) }
    var showRetentionDialog by remember { mutableStateOf(false) }
    var showProxyDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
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

        // Routing & DNS (Xray)
        SectionCard(title = stringResource(R.string.routing_title)) {
            SettingActionRow(
                icon = Icons.AutoMirrored.Rounded.AltRoute,
                badgeColor = Color(0xFF1E88E5),
                title = stringResource(R.string.routing_title),
                subtitle = stringResource(R.string.routing_settings_desc),
                showChevron = true,
                onClick = onOpenRouting
            )
        }

        // Upstream SOCKS5 proxy chaining (e.g. v2rayNG / NekoBox / Clash)
        SectionCard(title = stringResource(R.string.proxy_section_title)) {
            SettingActionRow(
                icon = Icons.Rounded.Router,
                badgeColor = if (settings.upstreamProxyEnabled) Color(0xFF00897B) else Color(0xFF546E7A),
                title = stringResource(R.string.proxy_config_title),
                subtitle = if (settings.upstreamProxyEnabled) {
                    "SOCKS5 ${settings.upstreamProxyHost}:${settings.upstreamProxyPort}"
                } else {
                    stringResource(R.string.proxy_config_desc)
                },
                trailingText = if (settings.upstreamProxyEnabled) "ON" else "OFF",
                showChevron = true,
                onClick = { showProxyDialog = true }
            )
            SectionRowDivider()
            SettingActionRow(
                icon = Icons.Rounded.FilterAlt,
                badgeColor = Color(0xFF3949AB),
                title = stringResource(R.string.proxy_exclude_app_title),
                subtitle = settings.upstreamProxyAppPackage ?: stringResource(R.string.proxy_exclude_app_desc),
                showChevron = true,
                onClick = onOpenProxyAppPicker
            )
        }

        // Advanced / Dev: Optional HTTPS inspection (kept tucked here & off by default)
        SectionCard(title = stringResource(R.string.tls_section_advanced)) {
            SettingSwitchRow(
                icon = Icons.Rounded.LockOpen,
                badgeColor = Color(0xFFE65100),
                title = stringResource(R.string.tls_toggle_title),
                subtitle = stringResource(R.string.tls_toggle_desc_adv),
                checked = settings.tlsInspectionEnabled,
                onCheckedChange = onToggleTlsInspection
            )
            SectionRowDivider()
            SettingActionRow(
                icon = Icons.Rounded.Http,
                badgeColor = Color(0xFF1E88E5),
                title = stringResource(R.string.tls_open_http_logs),
                trailingText = httpCount.toString(),
                showChevron = true,
                onClick = onOpenHttpInspector
            )
            if (settings.tlsInspectionEnabled) {
                SectionRowDivider()
                SettingActionRow(
                    icon = Icons.Rounded.FilterAlt,
                    badgeColor = Color(0xFF8E24AA),
                    title = stringResource(R.string.tls_selected_apps_title, settings.inspectionPackages.size),
                    showChevron = true,
                    onClick = onOpenInspectAppsPicker
                )
                SectionRowDivider()
                SettingActionRow(
                    icon = Icons.Rounded.UploadFile,
                    badgeColor = Color(0xFF00897B),
                    title = stringResource(R.string.tls_export_ca),
                    subtitle = stringResource(
                        if (isCaInstalled) R.string.tls_ca_installed else R.string.tls_ca_not_installed
                    ),
                    showChevron = true,
                    onClick = onExportCa
                )
                SectionRowDivider()
                SettingActionRow(
                    icon = Icons.Rounded.Security,
                    badgeColor = Color(0xFF546E7A),
                    title = stringResource(R.string.tls_open_settings),
                    subtitle = if (caInfo.exists) caInfo.sha256Fingerprint.take(20) + "…" else null,
                    showChevron = true,
                    onClick = onOpenSecuritySettings
                )
            }
        }

        // Traffic logging & storage (decoupled from VPN & Firewall)
        SectionCard(title = stringResource(R.string.settings_section_capture)) {
            SettingSwitchRow(
                icon = Icons.Rounded.SwapVert,
                badgeColor = Color(0xFF5C6BC0),
                title = stringResource(R.string.settings_traffic_logging),
                subtitle = stringResource(R.string.settings_traffic_logging_desc),
                checked = settings.trafficLoggingEnabled,
                onCheckedChange = onTrafficLoggingChange
            )
            SectionRowDivider()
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
                value = "${stringResource(R.string.settings_engine_value)} · ${remember { com.mskashef.gatewatch.proxy.XrayCoreManager.coreVersion().take(18) }}"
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

    if (showProxyDialog) {
        UpstreamProxyDialog(
            settings = settings,
            onSave = { enabled, host, port, user, pass ->
                onSaveUpstreamProxy(enabled, host, port, user, pass, settings.upstreamProxyAppPackage)
                showProxyDialog = false
            },
            onDismiss = { showProxyDialog = false }
        )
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

@Composable
private fun UpstreamProxyDialog(
    settings: AppSettings,
    onSave: (Boolean, String, Int, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var enabled by remember { mutableStateOf(settings.upstreamProxyEnabled) }
    var host by remember { mutableStateOf(settings.upstreamProxyHost) }
    var port by remember { mutableStateOf(settings.upstreamProxyPort.toString()) }
    var user by remember { mutableStateOf(settings.upstreamProxyUser) }
    var pass by remember { mutableStateOf(settings.upstreamProxyPass) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Socks5ProbeResult?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.proxy_config_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(stringResource(R.string.proxy_enable_label))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                OutlinedTextField(
                    value = host,
                    onValueChange = {
                        host = it
                        testResult = null
                    },
                    label = { Text("Host (IP)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = {
                        port = it.filter { ch -> ch.isDigit() }
                        testResult = null
                    },
                    label = { Text("SOCKS5 Port (e.g. 10808)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it },
                    label = { Text("Username (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("Password (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    enabled = !testing,
                    onClick = {
                        val p = port.toIntOrNull()?.coerceIn(1, 65535) ?: 10808
                        testing = true
                        testResult = null
                        scope.launch {
                            testResult = Socks5Probe.test(
                                host = host.ifBlank { "127.0.0.1" },
                                port = p,
                                username = user,
                                password = pass
                            )
                            testing = false
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(if (testing) R.string.proxy_testing else R.string.proxy_test_button))
                }
                val res = testResult
                if (res != null) {
                    val (msg, color) = when (res) {
                        Socks5ProbeResult.OkNoAuth ->
                            stringResource(R.string.proxy_test_ok) to Color(0xFF2E7D32)
                        Socks5ProbeResult.OkAuthAccepted ->
                            stringResource(R.string.proxy_test_ok_auth) to Color(0xFF2E7D32)
                        Socks5ProbeResult.AuthRequired ->
                            stringResource(R.string.proxy_test_auth_required) to Color(0xFFE65100)
                        Socks5ProbeResult.AuthFailed ->
                            stringResource(R.string.proxy_test_auth_failed) to Color(0xFFC62828)
                        is Socks5ProbeResult.NotSocks5 ->
                            stringResource(R.string.proxy_test_not_socks5) to Color(0xFFE65100)
                        is Socks5ProbeResult.Failed ->
                            stringResource(R.string.proxy_test_failed, res.reason) to Color(0xFFC62828)
                    }
                    Text(
                        text = msg,
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = color
                    )
                }
                if (enabled && settings.upstreamProxyAppPackage.isNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.proxy_exclude_app_warning),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = Color(0xFFE65100)
                    )
                }
                Text(
                    text = stringResource(R.string.proxy_restart_hint),
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val p = port.toIntOrNull()?.coerceIn(1, 65535) ?: 10808
                    onSave(enabled, host.ifBlank { "127.0.0.1" }, p, user, pass)
                }
            ) {
                Text(stringResource(R.string.action_done))
            }
        }
    )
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
