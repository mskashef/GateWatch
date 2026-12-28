package com.mskashef.gatewatch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AppBlocking
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.core.DateDisplay
import com.mskashef.gatewatch.core.Formatters
import com.mskashef.gatewatch.data.AppSettings
import com.mskashef.gatewatch.data.FlowEntity
import com.mskashef.gatewatch.inspect.DomainClassifier
import com.mskashef.gatewatch.ui.components.AppIconImage
import com.mskashef.gatewatch.ui.components.SectionCard
import com.mskashef.gatewatch.ui.components.SectionRowDivider
import com.mskashef.gatewatch.ui.components.SettingActionRow
import com.mskashef.gatewatch.ui.components.SettingInfoRow
import com.mskashef.gatewatch.vpn.UidResolver

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionDetailScreen(
    flow: FlowEntity,
    settings: AppSettings,
    uidResolver: UidResolver,
    onToggleBlockApp: (String) -> Unit,
    onToggleBlockDomain: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.detail_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val pkg = flow.packageName
            val dom = flow.domain
            if (pkg != null || dom != null) {
                SectionCard(title = stringResource(R.string.fw_quick_actions)) {
                    if (pkg != null) {
                        val appBlocked = pkg in settings.blockedPackages
                        SettingActionRow(
                            icon = Icons.Rounded.AppBlocking,
                            badgeColor = if (appBlocked) Color(0xFF2E7D32) else Color(0xFFD32F2F),
                            title = stringResource(
                                if (appBlocked) R.string.fw_unblock_app else R.string.fw_block_app
                            ),
                            subtitle = flow.appName,
                            onClick = { onToggleBlockApp(pkg) }
                        )
                    }
                    if (pkg != null && dom != null) {
                        SectionRowDivider()
                    }
                    if (dom != null) {
                        val domBlocked = dom.lowercase() in settings.blockedDomains
                        SettingActionRow(
                            icon = Icons.Rounded.Block,
                            badgeColor = if (domBlocked) Color(0xFF2E7D32) else Color(0xFFE65100),
                            title = stringResource(
                                if (domBlocked) R.string.fw_unblock_domain else R.string.fw_block_domain
                            ),
                            subtitle = dom,
                            onClick = { onToggleBlockDomain(dom) }
                        )
                    }
                }
            }

            SectionCard(title = stringResource(R.string.detail_section_app)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIconImage(
                        packageName = flow.packageName,
                        uidResolver = uidResolver,
                        size = 44.dp
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = flow.appName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = flow.packageName ?: "UID ${flow.uid}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.Numbers,
                    badgeColor = Color(0xFF5C6BC0),
                    label = stringResource(R.string.detail_uid),
                    value = flow.uid.toString()
                )
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.Shield,
                    badgeColor = Color(0xFF8E24AA),
                    label = stringResource(R.string.detail_mode),
                    value = stringResource(
                        if (flow.isSingleAppMode) R.string.home_mode_single_app else R.string.home_mode_all_apps
                    )
                )
            }

            SectionCard(title = stringResource(R.string.detail_section_endpoint)) {
                SettingInfoRow(
                    icon = Icons.Rounded.Language,
                    badgeColor = Color(0xFF00897B),
                    label = stringResource(R.string.detail_domain),
                    value = flow.domain ?: stringResource(R.string.domain_unknown)
                )
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.Dns,
                    badgeColor = Color(0xFF00ACC1),
                    label = stringResource(R.string.detail_domain_source),
                    value = flow.domainSource
                )
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.Info,
                    badgeColor = Color(0xFFE65100),
                    label = stringResource(R.string.detail_domain_category),
                    value = DomainClassifier.classify(flow.domain).label
                )
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.Tag,
                    badgeColor = Color(0xFF1E88E5),
                    label = stringResource(R.string.detail_protocol),
                    value = "${Formatters.protocolName(flow.protocol)} (IPv${flow.ipVersion})"
                )
                Formatters.serviceHint(flow.protocol, flow.dstPort)?.let { hint ->
                    SectionRowDivider()
                    SettingInfoRow(
                        icon = Icons.Rounded.Public,
                        badgeColor = Color(0xFF43A047),
                        label = stringResource(R.string.detail_service),
                        value = hint
                    )
                }
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.Link,
                    badgeColor = Color(0xFF546E7A),
                    label = stringResource(R.string.detail_source),
                    value = "${flow.srcIp}:${flow.srcPort}"
                )
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.Link,
                    badgeColor = Color(0xFF3949AB),
                    label = stringResource(R.string.detail_destination),
                    value = "${flow.dstIp}:${flow.dstPort}"
                )
            }

            SectionCard(title = stringResource(R.string.detail_section_traffic)) {
                val pktLabel = stringResource(R.string.detail_packets)
                SettingInfoRow(
                    icon = Icons.Rounded.ArrowUpward,
                    badgeColor = Color(0xFFF57C00),
                    label = stringResource(R.string.detail_tx),
                    value = "${Formatters.formatBytes(flow.txBytes)} (${flow.txPackets} $pktLabel)"
                )
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.ArrowDownward,
                    badgeColor = Color(0xFF00897B),
                    label = stringResource(R.string.detail_rx),
                    value = "${Formatters.formatBytes(flow.rxBytes)} (${flow.rxPackets} $pktLabel)"
                )
            }

            SectionCard(title = stringResource(R.string.detail_section_timing)) {
                SettingInfoRow(
                    icon = Icons.Rounded.Info,
                    badgeColor = Color(0xFF6D4C41),
                    label = stringResource(R.string.detail_status),
                    value = Formatters.connectionStatusLabel(flow.status)
                )
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.Schedule,
                    badgeColor = Color(0xFF00ACC1),
                    label = stringResource(R.string.detail_started),
                    value = DateDisplay.formatDateTime(flow.startedAt, settings.language, settings.calendarType)
                )
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.Schedule,
                    badgeColor = Color(0xFF1E88E5),
                    label = stringResource(R.string.detail_last_seen),
                    value = DateDisplay.formatDateTime(flow.lastSeenAt, settings.language, settings.calendarType)
                )
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.Timer,
                    badgeColor = Color(0xFF8E24AA),
                    label = stringResource(R.string.detail_duration),
                    value = Formatters.formatDuration((flow.endedAt ?: flow.lastSeenAt) - flow.startedAt)
                )
            }
        }
    }
}
