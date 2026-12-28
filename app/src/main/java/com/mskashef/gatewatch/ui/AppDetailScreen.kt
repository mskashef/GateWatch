package com.mskashef.gatewatch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AppBlocking
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.core.Formatters
import com.mskashef.gatewatch.data.AppDomainSummary
import com.mskashef.gatewatch.data.AppSettings
import com.mskashef.gatewatch.data.AppUsageSummary
import com.mskashef.gatewatch.inspect.DomainCategory
import com.mskashef.gatewatch.inspect.DomainClassifier
import com.mskashef.gatewatch.ui.components.AppIconImage
import com.mskashef.gatewatch.ui.components.IconBadge
import com.mskashef.gatewatch.ui.components.MiniPill
import com.mskashef.gatewatch.ui.components.SectionCard
import com.mskashef.gatewatch.ui.components.SectionRowDivider
import com.mskashef.gatewatch.ui.components.StatTile
import com.mskashef.gatewatch.vpn.UidResolver

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailScreen(
    summary: AppUsageSummary,
    domains: List<AppDomainSummary>,
    settings: AppSettings,
    uidResolver: UidResolver,
    onToggleBlockApp: (String) -> Unit,
    onToggleBlockDomain: (String) -> Unit,
    onViewConnections: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val pkg = summary.packageName
    val isAppBlocked = pkg != null && pkg in settings.blockedPackages
    val totalBytes = (summary.totalTxBytes + summary.totalRxBytes).coerceAtLeast(1L)
    val txRatio = (summary.totalTxBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    val trackerCount = remember(domains) {
        domains.count { DomainClassifier.isSuspiciousOrTracking(DomainClassifier.classify(it.domain)) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(summary.appName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
            // App header + block toggle
            SectionCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIconImage(packageName = pkg, uidResolver = uidResolver, size = 48.dp)
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(summary.appName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${pkg ?: "UID ${summary.uid}"} · UID ${summary.uid}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (pkg != null) {
                    SectionRowDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconBadge(
                            icon = Icons.Rounded.AppBlocking,
                            color = if (isAppBlocked) Color(0xFFD32F2F) else Color(0xFF607D8B)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.app_detail_block_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = stringResource(R.string.app_detail_block_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isAppBlocked,
                            onCheckedChange = { onToggleBlockApp(pkg) }
                        )
                    }
                }
            }

            // Stats tiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatTile(
                    label = stringResource(R.string.home_stat_connections),
                    value = summary.connectionCount.toString(),
                    icon = Icons.Rounded.SwapVert,
                    tint = Color(0xFF1E88E5),
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = stringResource(R.string.home_stat_domains),
                    value = summary.uniqueDomains.toString(),
                    icon = Icons.Rounded.Dns,
                    tint = Color(0xFF00ACC1),
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = stringResource(R.string.filter_trackers),
                    value = trackerCount.toString(),
                    icon = Icons.Rounded.GppBad,
                    tint = Color(0xFFE65100),
                    modifier = Modifier.weight(1f)
                )
            }

            // Upload vs Download ratio
            SectionCard(title = stringResource(R.string.detail_section_traffic)) {
                Column(modifier = Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = null, tint = Color(0xFFF57C00))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                "${Formatters.formatBytes(summary.totalTxBytes)} (${(txRatio * 100).toInt()}%)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = Color(0xFF00897B))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                "${Formatters.formatBytes(summary.totalRxBytes)} (${100 - (txRatio * 100).toInt()}%)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { txRatio.coerceIn(0.02f, 0.98f) },
                        color = Color(0xFFF57C00),
                        trackColor = Color(0xFF00897B).copy(alpha = 0.35f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }

            Button(
                onClick = onViewConnections,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(stringResource(R.string.app_detail_view_connections))
            }

            // Ranked domains contacted by this app
            SectionCard(title = stringResource(R.string.app_detail_top_domains)) {
                if (domains.isEmpty()) {
                    Text(
                        text = stringResource(R.string.domain_unknown),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    domains.forEachIndexed { idx, d ->
                        if (idx > 0) SectionRowDivider()
                        val cat = DomainClassifier.classify(d.domain)
                        val isDomainBlocked = d.domain.lowercase() in settings.blockedDomains
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = d.domain,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${d.connectionCount} · ${Formatters.formatBytes(d.totalTxBytes + d.totalRxBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (cat != DomainCategory.GENERAL) {
                                        MiniPill(
                                            text = cat.label,
                                            containerColor = Color(0xFFE65100).copy(alpha = 0.14f),
                                            contentColor = Color(0xFFE65100)
                                        )
                                    }
                                    if (isDomainBlocked) {
                                        MiniPill(
                                            text = "BLOCKED",
                                            containerColor = Color(0xFFD32F2F).copy(alpha = 0.16f),
                                            contentColor = Color(0xFFC62828)
                                        )
                                    }
                                }
                            }
                            IconButton(onClick = { onToggleBlockDomain(d.domain) }) {
                                Icon(
                                    imageVector = if (isDomainBlocked) Icons.Rounded.CheckCircle else Icons.Rounded.Block,
                                    contentDescription = null,
                                    tint = if (isDomainBlocked) Color(0xFF2E7D32) else Color(0xFFD32F2F)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
