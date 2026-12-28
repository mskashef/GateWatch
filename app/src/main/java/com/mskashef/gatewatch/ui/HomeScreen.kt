package com.mskashef.gatewatch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.core.Formatters
import com.mskashef.gatewatch.data.AppSettings
import com.mskashef.gatewatch.data.CaptureMode
import com.mskashef.gatewatch.data.TotalsSummary
import com.mskashef.gatewatch.inspect.CaInfo
import com.mskashef.gatewatch.ui.components.AppIconImage
import com.mskashef.gatewatch.ui.components.IconBadge
import com.mskashef.gatewatch.ui.components.SectionCard
import com.mskashef.gatewatch.ui.components.SectionRowDivider
import com.mskashef.gatewatch.ui.components.StatTile
import com.mskashef.gatewatch.vpn.UidResolver
import com.mskashef.gatewatch.vpn.VpnRuntimeState

@Composable
fun HomeScreen(
    settings: AppSettings,
    vpnState: VpnRuntimeState,
    totals: TotalsSummary,
    caInfo: CaInfo,
    isCaInstalled: Boolean,
    uidResolver: UidResolver,
    onStartStop: () -> Unit,
    onSelectMode: (CaptureMode) -> Unit,
    onOpenAppPicker: () -> Unit,
    onToggleTlsInspection: (Boolean) -> Unit,
    onExportCa: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onRegenerateCa: () -> Unit
) {
    val active = vpnState.isRunning
    val heroColors = if (active) {
        listOf(Color(0xFF00695C), Color(0xFF00838F))
    } else {
        listOf(Color(0xFF263238), Color(0xFF37474F))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = Color.Transparent
        ) {
            Box(
                modifier = Modifier
                    .background(Brush.linearGradient(heroColors))
                    .padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = if (active) Color(0xFF80FFE8) else Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(
                                    if (active) R.string.home_status_active else R.string.home_status_inactive
                                ),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = stringResource(R.string.home_local_badge),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }

                    if (!vpnState.lastError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFFF5252).copy(alpha = 0.25f)
                        ) {
                            Text(
                                text = vpnState.lastError,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    val canStart = active ||
                        settings.captureMode == CaptureMode.ALL_APPS ||
                        !settings.targetPackage.isNullOrBlank()

                    Button(
                        onClick = {
                            if (!canStart) {
                                onOpenAppPicker()
                            } else {
                                onStartStop()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (active) Color.White else Color(0xFF26C6DA),
                            contentColor = if (active) Color(0xFF004D40) else Color(0xFF00252A)
                        )
                    ) {
                        Icon(
                            imageVector = if (active) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                when {
                                    active -> R.string.action_stop
                                    !canStart -> R.string.action_choose_app
                                    else -> R.string.action_start
                                }
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Capture mode section
        SectionCard(title = stringResource(R.string.home_mode_title)) {
            ModeRow(
                icon = Icons.Rounded.Public,
                badgeColor = Color(0xFF1E88E5),
                title = stringResource(R.string.home_mode_all_apps),
                subtitle = stringResource(R.string.home_mode_all_desc),
                selected = settings.captureMode == CaptureMode.ALL_APPS,
                enabled = !active,
                onClick = { onSelectMode(CaptureMode.ALL_APPS) }
            )
            SectionRowDivider()
            ModeRow(
                icon = Icons.Rounded.FilterAlt,
                badgeColor = Color(0xFF8E24AA),
                title = stringResource(R.string.home_mode_single_app),
                subtitle = stringResource(R.string.home_mode_single_desc),
                selected = settings.captureMode == CaptureMode.SINGLE_APP,
                enabled = !active,
                onClick = { onSelectMode(CaptureMode.SINGLE_APP) }
            )
            if (settings.captureMode == CaptureMode.SINGLE_APP) {
                SectionRowDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !active, onClick = onOpenAppPicker)
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIconImage(
                        packageName = settings.targetPackage,
                        uidResolver = uidResolver,
                        size = 38.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.home_selected_app),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = settings.targetAppName ?: stringResource(R.string.home_no_app_selected),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!active) {
                        Text(
                            text = stringResource(R.string.action_select),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            if (active) {
                Text(
                    text = stringResource(R.string.home_stop_to_change_mode),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
                )
            }
        }

        // Temporary Single-App HTTPS Inspection section
        if (settings.captureMode == CaptureMode.SINGLE_APP) {
            SectionCard(title = stringResource(R.string.tls_section_title)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !active) { onToggleTlsInspection(!settings.tlsInspectionEnabled) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconBadge(
                        icon = if (settings.tlsInspectionEnabled) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                        color = if (settings.tlsInspectionEnabled) Color(0xFFE65100) else Color(0xFF546E7A)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.tls_toggle_title),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(R.string.tls_toggle_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.tlsInspectionEnabled,
                        onCheckedChange = onToggleTlsInspection,
                        enabled = !active
                    )
                }

                if (settings.tlsInspectionEnabled) {
                    SectionRowDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = Color(0xFFE65100),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.tls_limitation_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SectionRowDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                if (isCaInstalled) R.string.tls_ca_installed else R.string.tls_ca_not_installed
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isCaInstalled) Color(0xFF2E7D32) else Color(0xFFC62828)
                        )
                        if (caInfo.exists) {
                            Text(
                                text = caInfo.sha256Fingerprint.take(14) + "…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onExportCa,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.tls_export_ca), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenSecuritySettings,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.tls_open_settings), maxLines = 1)
                        }
                    }
                    if (caInfo.exists && !active) {
                        OutlinedButton(
                            onClick = onRegenerateCa,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.tls_regenerate_ca))
                        }
                    }
                }
            }
        }

        // Current session stats
        if (active) {
            Text(
                text = stringResource(R.string.home_session_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatTile(
                    label = stringResource(R.string.home_stat_upload),
                    value = Formatters.formatBytes(vpnState.sessionTxBytes),
                    icon = Icons.Rounded.ArrowUpward,
                    tint = Color(0xFFF57C00),
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = stringResource(R.string.home_stat_download),
                    value = Formatters.formatBytes(vpnState.sessionRxBytes),
                    icon = Icons.Rounded.ArrowDownward,
                    tint = Color(0xFF00897B),
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = stringResource(R.string.home_stat_active),
                    value = vpnState.activeFlows.toString(),
                    icon = Icons.Rounded.SwapVert,
                    tint = Color(0xFF1E88E5),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Stored history stats
        Text(
            text = stringResource(R.string.home_stored_title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatTile(
                label = stringResource(R.string.home_stat_connections),
                value = totals.connectionCount.toString(),
                icon = Icons.Rounded.SwapVert,
                tint = Color(0xFF5C6BC0),
                modifier = Modifier.weight(1f)
            )
            StatTile(
                label = stringResource(R.string.home_stat_apps),
                value = totals.uniqueApps.toString(),
                icon = Icons.Rounded.Apps,
                tint = Color(0xFF43A047),
                modifier = Modifier.weight(1f)
            )
            StatTile(
                label = stringResource(R.string.home_stat_domains),
                value = totals.uniqueDomains.toString(),
                icon = Icons.Rounded.Dns,
                tint = Color(0xFF00ACC1),
                modifier = Modifier.weight(1f)
            )
        }

        // Privacy note
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBadge(icon = Icons.Rounded.Lock, color = Color(0xFF00798C), size = 32.dp, iconSize = 18.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.home_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun ModeRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    badgeColor: Color,
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBadge(icon = icon, color = if (enabled) badgeColor else badgeColor.copy(alpha = 0.45f))
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
    }
}
