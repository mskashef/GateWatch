package com.mskashef.gatewatch.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.core.DateDisplay
import com.mskashef.gatewatch.core.Formatters
import com.mskashef.gatewatch.data.AppSettings
import com.mskashef.gatewatch.data.DomainSource
import com.mskashef.gatewatch.data.FlowEntity
import com.mskashef.gatewatch.ui.components.AppIconImage
import com.mskashef.gatewatch.ui.components.MiniPill
import com.mskashef.gatewatch.vpn.UidResolver

@Composable
fun ConnectionsScreen(
    flows: List<FlowEntity>,
    searchQuery: String,
    protocolFilter: ConnectionFilter,
    appFilterLabel: String?,
    settings: AppSettings,
    uidResolver: UidResolver,
    onSearchChange: (String) -> Unit,
    onFilterChange: (ConnectionFilter) -> Unit,
    onClearAppFilter: () -> Unit,
    onSelectFlow: (FlowEntity) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = null)
                        }
                    }
                },
                placeholder = { Text(stringResource(R.string.search_connections_hint)) }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (appFilterLabel != null) {
                    InputChip(
                        selected = true,
                        onClick = onClearAppFilter,
                        label = { Text(appFilterLabel, maxLines = 1) },
                        trailingIcon = {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                }
                ConnectionFilter.entries.forEach { filter ->
                    val label = when (filter) {
                        ConnectionFilter.ALL -> stringResource(R.string.filter_all)
                        ConnectionFilter.TCP -> "TCP"
                        ConnectionFilter.UDP -> "UDP"
                        ConnectionFilter.DNS -> "DNS"
                        ConnectionFilter.TLS -> "TLS"
                        ConnectionFilter.HTTP -> "HTTP"
                    }
                    FilterChip(
                        selected = protocolFilter == filter,
                        onClick = { onFilterChange(filter) },
                        label = { Text(label) }
                    )
                }
            }
        }

        if (flows.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                val emptyText = if (searchQuery.isNotBlank() || protocolFilter != ConnectionFilter.ALL || appFilterLabel != null) {
                    stringResource(R.string.empty_filtered)
                } else {
                    stringResource(R.string.empty_connections)
                }
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(flows, key = { it.id }) { flow ->
                    ConnectionRow(
                        flow = flow,
                        settings = settings,
                        uidResolver = uidResolver,
                        onClick = { onSelectFlow(flow) }
                    )
                }
                item { Spacer(modifier = Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun ConnectionRow(
    flow: FlowEntity,
    settings: AppSettings,
    uidResolver: UidResolver,
    onClick: () -> Unit
) {
    val protoColor = when (flow.protocol) {
        Formatters.PROTO_TCP -> Color(0xFF1E88E5)
        Formatters.PROTO_UDP -> Color(0xFF8E24AA)
        else -> Color(0xFF546E7A)
    }

    val title = flow.domain ?: "${flow.dstIp}:${flow.dstPort}"
    val subtitleEndpoint = if (flow.domain != null) "${flow.dstIp}:${flow.dstPort}" else stringResource(R.string.domain_unknown)
    val timeLabel = DateDisplay.formatTime(
        epochMs = flow.startedAt,
        language = settings.language,
        calendar = settings.calendarType,
        includeSeconds = true
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconImage(
                packageName = flow.packageName,
                uidResolver = uidResolver,
                size = 38.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${flow.appName} · $subtitleEndpoint",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MiniPill(
                        text = Formatters.protocolName(flow.protocol),
                        containerColor = protoColor.copy(alpha = 0.14f),
                        contentColor = protoColor
                    )
                    if (flow.domainSource != DomainSource.UNKNOWN) {
                        val srcColor = when (flow.domainSource) {
                            DomainSource.TLS_SNI -> Color(0xFF00897B)
                            DomainSource.DNS -> Color(0xFF00ACC1)
                            else -> Color(0xFFF57C00)
                        }
                        MiniPill(
                            text = flow.domainSource,
                            containerColor = srcColor.copy(alpha = 0.14f),
                            contentColor = srcColor
                        )
                    }
                    if (flow.endedAt == null) {
                        MiniPill(
                            text = stringResource(R.string.active_now),
                            containerColor = Color(0xFF43A047).copy(alpha = 0.16f),
                            contentColor = Color(0xFF2E7D32)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = null,
                        tint = Color(0xFFF57C00),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = Formatters.formatBytes(flow.txBytes),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = null,
                        tint = Color(0xFF00897B),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = Formatters.formatBytes(flow.rxBytes),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}
