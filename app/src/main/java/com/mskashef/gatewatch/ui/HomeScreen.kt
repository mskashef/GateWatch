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
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.mskashef.gatewatch.data.ProxyMode
import com.mskashef.gatewatch.data.TotalsSummary
import com.mskashef.gatewatch.data.VpnProfileEntity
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
    activeProfile: VpnProfileEntity?,
    totals: TotalsSummary,
    scrollState: ScrollState = rememberScrollState(),
    onStartStop: () -> Unit,
    onStopServiceCompletely: () -> Unit,
    onSelectProxyMode: (ProxyMode) -> Unit,
    onDisableTlsInspection: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenRouting: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenFirewall: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val active = vpnState.isRunning
    var showStopServiceDialog by remember { mutableStateOf(false) }
    val proxiedActive = active && vpnState.proxyMode != ProxyMode.DIRECT
    val directFirewallActive = active && settings.alwaysOnFirewallMode && vpnState.proxyMode == ProxyMode.DIRECT
    val transitioning = vpnState.isConnecting || vpnState.isDisconnecting
    val heroColors = when {
        vpnState.isConnecting -> listOf(Color(0xFF155E75), Color(0xFF0E7490))
        vpnState.isDisconnecting -> listOf(Color(0xFF374151), Color(0xFF475569))
        proxiedActive -> listOf(Color(0xFF00695C), Color(0xFF00838F))
        directFirewallActive -> listOf(Color(0xFF283593), Color(0xFF3949AB))
        active -> listOf(Color(0xFF00695C), Color(0xFF00838F))
        else -> listOf(Color(0xFF1F2937), Color(0xFF334155))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // First-class VPN Client hero card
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
                                .size(52.dp)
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
                                    when {
                                        vpnState.isConnecting -> R.string.home_vpn_connecting
                                        vpnState.isDisconnecting -> R.string.home_vpn_disconnecting
                                        directFirewallActive -> R.string.home_firewall_active_direct
                                        active -> R.string.home_vpn_connected
                                        else -> R.string.home_vpn_disconnected
                                    }
                                ),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = when {
                                    active && vpnState.proxyMode == ProxyMode.BUILTIN_XRAY ->
                                        vpnState.activeProfileName ?: activeProfile?.name ?: "Xray"
                                    active && vpnState.upstreamProxyActive ->
                                        "SOCKS5 ${settings.upstreamProxyHost}:${settings.upstreamProxyPort}"
                                    active && settings.proxyMode == ProxyMode.BUILTIN_XRAY && settings.activeProfileId == 0L ->
                                        stringResource(R.string.home_xray_no_profile)
                                    active && settings.proxyMode != vpnState.proxyMode ->
                                        stringResource(R.string.home_proxy_needs_restart)
                                    settings.proxyMode == ProxyMode.BUILTIN_XRAY && activeProfile != null ->
                                        "${activeProfile.name} · ${activeProfile.protocol}"
                                    settings.proxyMode == ProxyMode.BUILTIN_XRAY ->
                                        stringResource(R.string.home_xray_no_profile)
                                    settings.proxyMode == ProxyMode.EXTERNAL_SOCKS5 ->
                                        "SOCKS5 ${settings.upstreamProxyHost}:${settings.upstreamProxyPort}"
                                    else ->
                                        stringResource(R.string.home_mode_direct_desc)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (active && settings.proxyMode != vpnState.proxyMode && settings.activeProfileId > 0L) {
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
                        enabled = !transitioning,
                        onClick = {
                            val wantsVpn = !active || directFirewallActive
                            if (wantsVpn && settings.proxyMode == ProxyMode.BUILTIN_XRAY && activeProfile == null && !settings.alwaysOnFirewallMode) {
                                onOpenServers()
                            } else {
                                onStartStop()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (proxiedActive || (active && !settings.alwaysOnFirewallMode)) Color.White else Color(0xFF38BDF8),
                            contentColor = if (proxiedActive || (active && !settings.alwaysOnFirewallMode)) Color(0xFF004D40) else Color(0xFF00242B),
                            disabledContainerColor = Color.White.copy(alpha = 0.28f),
                            disabledContentColor = Color.White
                        )
                    ) {
                        if (transitioning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.PowerSettingsNew,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                when {
                                    vpnState.isConnecting -> R.string.home_vpn_connecting
                                    vpnState.isDisconnecting -> R.string.home_vpn_disconnecting
                                    directFirewallActive -> R.string.home_action_connect
                                    active -> R.string.home_action_disconnect
                                    else -> R.string.home_action_connect
                                }
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    // Clean 3-way routing mode selector
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val modes = listOf(
                            ProxyMode.BUILTIN_XRAY to R.string.home_mode_xray,
                            ProxyMode.DIRECT to R.string.home_mode_direct,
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
                                        if (mode == ProxyMode.BUILTIN_XRAY && activeProfile == null) {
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

        // Sleek destructive-tinted pill below hero card to fully stop service when Always-on Firewall is active
        if (active && settings.alwaysOnFirewallMode) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = !transitioning) { showStopServiceDialog = true },
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFFEF4444).copy(alpha = 0.10f),
                border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.28f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconBadge(
                        icon = Icons.Rounded.PowerSettingsNew,
                        color = Color(0xFFEF4444),
                        size = 34.dp,
                        iconSize = 18.dp
                    )
                    Text(
                        text = stringResource(R.string.home_stop_service_completely),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFEF4444),
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFEF4444).copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = stringResource(R.string.action_stop_short),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFEF4444),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Warning banner only when Developer HTTPS inspection is left ON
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

        // Current session traffic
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

        // Quick VPN client controls
        SectionCard(title = stringResource(R.string.home_features_title)) {
            SettingActionRow(
                icon = Icons.Rounded.Public,
                badgeColor = Color(0xFF00897B),
                title = stringResource(R.string.nav_servers),
                subtitle = activeProfile?.let { "${it.name} · ${it.protocol}" }
                    ?: stringResource(R.string.home_xray_no_profile),
                showChevron = true,
                onClick = onOpenServers
            )
            SectionRowDivider()
            val bypassSummary = buildList {
                if (settings.bypassLan) add("LAN")
                if (settings.bypassIran) add("IR")
                if (settings.fragmentEnabled) add("Fragment")
                if (settings.fakeDnsEnabled) add("FakeDNS")
            }.joinToString(" · ").ifEmpty { stringResource(R.string.routing_all_proxy) }
            SettingActionRow(
                icon = Icons.AutoMirrored.Rounded.AltRoute,
                badgeColor = Color(0xFF1E88E5),
                title = stringResource(R.string.routing_title),
                subtitle = bypassSummary,
                showChevron = true,
                onClick = onOpenRouting
            )
            SectionRowDivider()
            SettingActionRow(
                icon = Icons.Rounded.GppBad,
                badgeColor = if (settings.firewallEnabled && (settings.blockedCategories.isNotEmpty() || settings.blockedPackages.isNotEmpty() || settings.blockedDomains.isNotEmpty())) {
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
                trailingText = if (totals.uniqueApps > 0) totals.uniqueApps.toString() else null,
                showChevron = true,
                onClick = onOpenApps
            )
            SectionRowDivider()
            SettingActionRow(
                icon = Icons.Rounded.SwapVert,
                badgeColor = if (settings.trafficLoggingEnabled) Color(0xFF5C6BC0) else Color(0xFF607D8B),
                title = stringResource(R.string.settings_traffic_logging),
                subtitle = stringResource(
                    if (settings.trafficLoggingEnabled) R.string.home_logging_on else R.string.home_logging_off
                ),
                trailingText = if (settings.trafficLoggingEnabled) stringResource(R.string.home_proxy_on) else stringResource(R.string.home_proxy_off),
                showChevron = true,
                onClick = onOpenSettings
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
    }

    if (showStopServiceDialog) {
        AlertDialog(
            onDismissRequest = { showStopServiceDialog = false },
            title = { Text(stringResource(R.string.home_stop_confirm_title)) },
            text = { Text(stringResource(R.string.home_stop_confirm_desc)) },
            dismissButton = {
                TextButton(onClick = { showStopServiceDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showStopServiceDialog = false
                        onStopServiceCompletely()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_stop_short),
                        color = Color(0xFFEF4444),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }
}
