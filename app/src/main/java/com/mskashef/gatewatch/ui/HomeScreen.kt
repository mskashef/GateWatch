package com.mskashef.gatewatch.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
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
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.core.Formatters
import com.mskashef.gatewatch.data.AppSettings
import com.mskashef.gatewatch.data.ProxyMode
import com.mskashef.gatewatch.data.TotalsSummary
import com.mskashef.gatewatch.ui.components.IconBadge
import com.mskashef.gatewatch.ui.components.SectionCard
import com.mskashef.gatewatch.ui.components.SectionRowDivider
import com.mskashef.gatewatch.ui.components.SettingActionRow
import com.mskashef.gatewatch.ui.components.StatTile
import com.mskashef.gatewatch.vpn.VpnRuntimeState

@Composable
fun HomeScreen(
    settings: AppSettings,
    vpnState: VpnRuntimeState,
    totals: TotalsSummary,
    scrollState: ScrollState = rememberScrollState(),
    onStartStop: () -> Unit,
    onSelectProxyMode: (ProxyMode) -> Unit,
    onDisableTlsInspection: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenFirewall: () -> Unit,
    onOpenSettings: () -> Unit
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
            .verticalScroll(scrollState)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero monitoring card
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
                                text = when {
                                    active && vpnState.proxyMode == ProxyMode.BUILTIN_XRAY ->
                                        stringResource(
                                            R.string.home_status_xray,
                                            vpnState.activeProfileName ?: "Xray"
                                        )
                                    active && vpnState.upstreamProxyActive ->
                                        stringResource(R.string.home_status_upstream, settings.upstreamProxyHost, settings.upstreamProxyPort)
                                    active && settings.proxyMode == ProxyMode.EXTERNAL_SOCKS5 && !vpnState.upstreamProxyActive ->
                                        stringResource(R.string.home_proxy_needs_restart)
                                    active && settings.proxyMode == ProxyMode.BUILTIN_XRAY && settings.activeProfileId == 0L ->
                                        stringResource(R.string.home_xray_no_profile)
                                    active && settings.proxyMode == ProxyMode.BUILTIN_XRAY && vpnState.proxyMode != ProxyMode.BUILTIN_XRAY ->
                                        stringResource(R.string.home_proxy_needs_restart)
                                    active && vpnState.tlsInspectionActive ->
                                        stringResource(R.string.home_status_subtitle_inspect, vpnState.inspectedAppCount)
                                    settings.proxyMode == ProxyMode.BUILTIN_XRAY && settings.activeProfileId == 0L ->
                                        stringResource(R.string.home_xray_no_profile)
                                    else ->
                                        stringResource(R.string.home_local_badge)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (
                                    (active && settings.proxyMode == ProxyMode.EXTERNAL_SOCKS5 && !vpnState.upstreamProxyActive) ||
                                    (active && settings.proxyMode == ProxyMode.BUILTIN_XRAY && vpnState.proxyMode != ProxyMode.BUILTIN_XRAY)
                                ) {
                                    Color(0xFFFFD54F)
                                } else {
                                    Color.White.copy(alpha = 0.85f)
                                }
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

                    Button(
                        onClick = onStartStop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(15.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (active) Color.White else Color(0xFF26C6DA),
                            contentColor = if (active) Color(0xFF004D40) else Color(0xFF00252A)
                        )
                    ) {
                        Icon(
                            imageVector = if (active) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(if (active) R.string.action_stop else R.string.action_start),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    // 3-way routing mode selector: Direct | Built-in Xray | External SOCKS5
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val modes = listOf(
                            ProxyMode.DIRECT to R.string.home_mode_direct,
                            ProxyMode.BUILTIN_XRAY to R.string.home_mode_xray,
                            ProxyMode.EXTERNAL_SOCKS5 to R.string.home_mode_external
                        )
                        modes.forEach { (mode, labelRes) ->
                            val selected = settings.proxyMode == mode
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (mode == ProxyMode.BUILTIN_XRAY && settings.activeProfileId == 0L) {
                                            onOpenServers()
                                        } else {
                                            onSelectProxyMode(mode)
                                        }
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) Color(0xFF00BFA5) else Color.Black.copy(alpha = 0.22f),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (selected) Color(0xFFA7FFEB) else Color.White.copy(alpha = 0.25f)
                                )
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = stringResource(labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) Color(0xFF00251F) else Color.White.copy(alpha = 0.9f),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Prominent warning banner whenever Advanced HTTPS inspection is left enabled
        if (settings.tlsInspectionEnabled) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFFE65100).copy(alpha = 0.14f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconBadge(
                        icon = Icons.Rounded.Warning,
                        color = Color(0xFFE65100),
                        size = 36.dp,
                        iconSize = 20.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.home_tls_warning_title),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFF6D00)
                        )
                        Text(
                            text = stringResource(
                                if (vpnState.tlsInspectionActive) {
                                    R.string.home_tls_warning_body_active
                                } else {
                                    R.string.home_tls_warning_body_idle
                                },
                                settings.inspectionPackages.size
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onDisableTlsInspection) {
                        Text(
                            text = stringResource(R.string.home_tls_warning_turn_off),
                            color = Color(0xFFFF6D00),
                            fontWeight = FontWeight.Bold
                        )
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
                    label = stringResource(R.string.home_stat_blocked),
                    value = vpnState.blockedFlows.toString(),
                    icon = Icons.Rounded.Block,
                    tint = Color(0xFFD32F2F),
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

        // Quick status cards
        SectionCard(title = stringResource(R.string.home_features_title)) {
            SettingActionRow(
                icon = Icons.Rounded.GppBad,
                badgeColor = if (settings.firewallEnabled && (settings.blockTrackersEnabled || settings.blockedPackages.isNotEmpty() || settings.blockedDomains.isNotEmpty())) {
                    Color(0xFFD32F2F)
                } else {
                    Color(0xFF607D8B)
                },
                title = stringResource(R.string.nav_firewall),
                subtitle = stringResource(
                    R.string.home_fw_summary,
                    settings.blockedPackages.size,
                    settings.blockedDomains.size
                ),
                trailingText = if (settings.blockTrackersEnabled) stringResource(R.string.fw_trackers_on) else null,
                showChevron = true,
                onClick = onOpenFirewall
            )
            SectionRowDivider()
            SettingActionRow(
                icon = Icons.Rounded.Apps,
                badgeColor = Color(0xFF43A047),
                title = stringResource(R.string.nav_apps),
                subtitle = stringResource(R.string.home_view_apps),
                trailingText = totals.uniqueApps.toString(),
                showChevron = true,
                onClick = onOpenApps
            )
            SectionRowDivider()
            SettingActionRow(
                icon = Icons.Rounded.Router,
                badgeColor = when (settings.proxyMode) {
                    ProxyMode.BUILTIN_XRAY -> Color(0xFF00897B)
                    ProxyMode.EXTERNAL_SOCKS5 -> Color(0xFF1E88E5)
                    ProxyMode.DIRECT -> Color(0xFF546E7A)
                },
                title = stringResource(R.string.proxy_section_title),
                subtitle = when (settings.proxyMode) {
                    ProxyMode.BUILTIN_XRAY -> stringResource(
                        R.string.home_status_xray,
                        vpnState.activeProfileName ?: "Xray"
                    )
                    ProxyMode.EXTERNAL_SOCKS5 -> "SOCKS5 ${settings.upstreamProxyHost}:${settings.upstreamProxyPort}"
                    ProxyMode.DIRECT -> stringResource(R.string.proxy_off_summary)
                },
                showChevron = true,
                onClick = if (settings.proxyMode == ProxyMode.BUILTIN_XRAY) onOpenServers else onOpenSettings
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBadge(icon = Icons.Rounded.Public, color = Color(0xFF1E88E5), size = 32.dp, iconSize = 18.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.home_privacy_note_v4),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}
