package com.mskashef.gatewatch.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AppBlocking
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.data.AppSettings
import com.mskashef.gatewatch.data.TotalsSummary
import com.mskashef.gatewatch.ui.components.AppIconImage
import com.mskashef.gatewatch.ui.components.IconBadge
import com.mskashef.gatewatch.ui.components.SectionCard
import com.mskashef.gatewatch.ui.components.SectionRowDivider
import com.mskashef.gatewatch.ui.components.SettingSwitchRow
import com.mskashef.gatewatch.vpn.UidResolver
import com.mskashef.gatewatch.vpn.VpnRuntimeState

@Composable
fun FirewallScreen(
    settings: AppSettings,
    vpnState: VpnRuntimeState,
    totals: TotalsSummary,
    scrollState: ScrollState = rememberScrollState(),
    uidResolver: UidResolver,
    onToggleFirewall: (Boolean) -> Unit,
    onToggleAlwaysOnFirewall: (Boolean) -> Unit,
    onToggleBlockTrackers: (Boolean) -> Unit,
    onToggleCategory: (String, Boolean) -> Unit,
    onOpenBlockedAppsPicker: () -> Unit,
    onAddBlockedDomain: (String) -> Unit,
    onRemoveBlockedDomain: (String) -> Unit
) {
    var domainInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Blocked summary banner
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = if (settings.firewallEnabled) {
                Color(0xFFC62828).copy(alpha = 0.12f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBadge(
                    icon = Icons.Rounded.Shield,
                    color = if (settings.firewallEnabled) Color(0xFFD32F2F) else Color(0xFF607D8B),
                    size = 42.dp,
                    iconSize = 22.dp
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            R.string.fw_blocked_total,
                            totals.blockedCount,
                            vpnState.blockedFlows
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.fw_instant_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Core toggles
        SectionCard(title = stringResource(R.string.fw_section_rules)) {
            SettingSwitchRow(
                icon = Icons.Rounded.Shield,
                badgeColor = Color(0xFFD32F2F),
                title = stringResource(R.string.fw_enable_title),
                subtitle = stringResource(R.string.fw_enable_desc),
                checked = settings.firewallEnabled,
                onCheckedChange = onToggleFirewall
            )
            SectionRowDivider()
            SettingSwitchRow(
                icon = Icons.Rounded.Lock,
                badgeColor = Color(0xFF3949AB),
                title = stringResource(R.string.fw_always_on_title),
                subtitle = stringResource(R.string.fw_always_on_desc),
                checked = settings.alwaysOnFirewallMode,
                onCheckedChange = onToggleAlwaysOnFirewall
            )
            SectionRowDivider()
            SettingSwitchRow(
                icon = Icons.Rounded.GppBad,
                badgeColor = Color(0xFFE65100),
                title = stringResource(R.string.fw_block_trackers_title),
                subtitle = stringResource(R.string.fw_block_trackers_desc),
                checked = settings.blockTrackersEnabled,
                onCheckedChange = onToggleBlockTrackers
            )
        }

        // Global category rules (user picks exact endpoint categories to block globally)
        SectionCard(title = stringResource(R.string.fw_section_categories)) {
            SettingSwitchRow(
                icon = Icons.Rounded.Campaign,
                badgeColor = Color(0xFFD32F2F),
                title = stringResource(R.string.fw_cat_ads),
                subtitle = stringResource(R.string.fw_cat_ads_desc),
                checked = "ADS" in settings.blockedCategories,
                onCheckedChange = { onToggleCategory("ADS", it) }
            )
            SectionRowDivider()
            SettingSwitchRow(
                icon = Icons.Rounded.TrackChanges,
                badgeColor = Color(0xFFE65100),
                title = stringResource(R.string.fw_cat_tracker),
                subtitle = stringResource(R.string.fw_cat_tracker_desc),
                checked = "TRACKER" in settings.blockedCategories,
                onCheckedChange = { onToggleCategory("TRACKER", it) }
            )
            SectionRowDivider()
            SettingSwitchRow(
                icon = Icons.Rounded.Analytics,
                badgeColor = Color(0xFFF57C00),
                title = stringResource(R.string.fw_cat_telemetry),
                subtitle = stringResource(R.string.fw_cat_telemetry_desc),
                checked = "TELEMETRY" in settings.blockedCategories,
                onCheckedChange = { onToggleCategory("TELEMETRY", it) }
            )
            SectionRowDivider()
            SettingSwitchRow(
                icon = Icons.Rounded.NotificationsOff,
                badgeColor = Color(0xFF7B1FA2),
                title = stringResource(R.string.fw_cat_push),
                subtitle = stringResource(R.string.fw_cat_push_desc),
                checked = "PUSH" in settings.blockedCategories,
                onCheckedChange = { onToggleCategory("PUSH", it) }
            )
            SectionRowDivider()
            SettingSwitchRow(
                icon = Icons.Rounded.Cloud,
                badgeColor = Color(0xFF455A64),
                title = stringResource(R.string.fw_cat_cdn),
                subtitle = stringResource(R.string.fw_cat_cdn_desc),
                checked = "CDN" in settings.blockedCategories,
                onCheckedChange = { onToggleCategory("CDN", it) }
            )
            SectionRowDivider()
            SettingSwitchRow(
                icon = Icons.Rounded.Lock,
                badgeColor = Color(0xFF00796B),
                title = stringResource(R.string.fw_cat_auth),
                subtitle = stringResource(R.string.fw_cat_auth_desc),
                checked = "AUTH" in settings.blockedCategories,
                onCheckedChange = { onToggleCategory("AUTH", it) }
            )
            SectionRowDivider()
            SettingSwitchRow(
                icon = Icons.Rounded.Public,
                badgeColor = Color(0xFF1976D2),
                title = stringResource(R.string.fw_cat_api),
                subtitle = stringResource(R.string.fw_cat_api_desc),
                checked = "API" in settings.blockedCategories,
                onCheckedChange = { onToggleCategory("API", it) }
            )
        }

        // Blocked apps card
        SectionCard(title = stringResource(R.string.fw_section_apps)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenBlockedAppsPicker)
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBadge(
                    icon = Icons.Rounded.AppBlocking,
                    color = Color(0xFF8E24AA)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.fw_blocked_apps_title, settings.blockedPackages.size),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = stringResource(R.string.fw_blocked_apps_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(R.string.action_select),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (settings.blockedPackages.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 50.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    settings.blockedPackages.forEach { pkg ->
                        AppIconImage(
                            packageName = pkg,
                            uidResolver = uidResolver,
                            size = 32.dp
                        )
                    }
                }
            }
        }

        // Blocked domains card
        SectionCard(title = stringResource(R.string.fw_section_domains)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = domainInput,
                    onValueChange = { domainInput = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = { Text(stringResource(R.string.fw_domain_hint)) }
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        val trimmed = domainInput.trim()
                        if (trimmed.isNotEmpty()) {
                            onAddBlockedDomain(trimmed)
                            domainInput = ""
                        }
                    }
                ) {
                    IconBadge(
                        icon = Icons.Rounded.Add,
                        color = Color(0xFF00897B),
                        size = 40.dp,
                        iconSize = 22.dp
                    )
                }
            }

            if (settings.blockedDomains.isEmpty()) {
                Text(
                    text = stringResource(R.string.fw_domains_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp, top = 4.dp)
                )
            } else {
                val sorted = remember(settings.blockedDomains) { settings.blockedDomains.sorted() }
                sorted.forEachIndexed { idx, domain ->
                    if (idx > 0) SectionRowDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconBadge(
                            icon = Icons.Rounded.Block,
                            color = Color(0xFFD32F2F),
                            size = 30.dp,
                            iconSize = 16.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = domain,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRemoveBlockedDomain(domain) }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.action_clear),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}
