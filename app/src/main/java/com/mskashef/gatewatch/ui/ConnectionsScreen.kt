package com.mskashef.gatewatch.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.mskashef.gatewatch.data.DnsEntity
import com.mskashef.gatewatch.data.DomainSource
import com.mskashef.gatewatch.data.FlowEntity
import com.mskashef.gatewatch.inspect.DomainCategory
import com.mskashef.gatewatch.inspect.DomainClassifier
import com.mskashef.gatewatch.ui.components.AppIconImage
import com.mskashef.gatewatch.ui.components.MiniPill
import com.mskashef.gatewatch.vpn.UidResolver
import kotlinx.coroutines.launch

private const val MAX_INITIAL_GROUP_CHILDREN = 20

private sealed interface FlowListEntry {
    val itemKey: String

    data class Header(
        override val itemKey: String,
        val bucketKey: String
    ) : FlowListEntry

    data class RawFlow(
        val flow: FlowEntity
    ) : FlowListEntry {
        override val itemKey: String = "flow:${flow.id}"
    }

    data class GroupedFlow(
        val group: FlowGroup
    ) : FlowListEntry {
        override val itemKey: String = "grp:${group.key}"
    }
}

private data class FilteredStats(
    val count: Int,
    val blockedCount: Int,
    val totalBytes: Long
)

@Composable
fun ConnectionsScreen(
    flows: List<FlowEntity>,
    dnsEvents: List<DnsEntity>,
    searchQuery: String,
    protocolFilter: ConnectionFilter,
    timeRangeFilter: TimeRangeFilter,
    appFilterLabel: String?,
    settings: AppSettings,
    uidResolver: UidResolver,
    flowsListState: LazyListState = rememberLazyListState(),
    dnsListState: LazyListState = rememberLazyListState(),
    onSearchChange: (String) -> Unit,
    onFilterChange: (ConnectionFilter) -> Unit,
    onTimeRangeChange: (TimeRangeFilter) -> Unit,
    onClearAppFilter: () -> Unit,
    onToggleAutoScroll: (Boolean) -> Unit,
    onToggleGrouping: (Boolean) -> Unit,
    onSelectFlow: (FlowEntity) -> Unit
) {
    var showDns by remember { mutableStateOf(false) }
    val autoScroll = settings.autoScrollConnections
    val groupConnections = settings.groupConnections
    val scope = rememberCoroutineScope()

    var expandedGroupKeys by remember { mutableStateOf(emptySet<String>()) }
    var fullyExpandedGroupKeys by remember { mutableStateOf(emptySet<String>()) }

    // Track unseen newest items for Telegram-style "↑ N new" pill
    val isFlowsAtTop by remember {
        derivedStateOf {
            flowsListState.firstVisibleItemIndex == 0 && flowsListState.firstVisibleItemScrollOffset < 48
        }
    }
    var seenTopFlowId by remember { mutableLongStateOf(flows.firstOrNull()?.id ?: 0L) }
    val newestFlowId = flows.firstOrNull()?.id ?: 0L

    LaunchedEffect(newestFlowId, isFlowsAtTop, autoScroll) {
        if (autoScroll && newestFlowId > 0L) {
            smoothJumpToTop(flowsListState)
            seenTopFlowId = newestFlowId
        } else if (isFlowsAtTop) {
            if (newestFlowId > 0L) {
                flowsListState.scrollToItem(0)
            }
            seenTopFlowId = newestFlowId
        }
    }

    val unseenFlowsCount = remember(flows, seenTopFlowId, isFlowsAtTop, autoScroll) {
        if (autoScroll || isFlowsAtTop || seenTopFlowId == 0L) 0
        else flows.count { it.id > seenTopFlowId }
    }

    val isDnsAtTop by remember {
        derivedStateOf {
            dnsListState.firstVisibleItemIndex == 0 && dnsListState.firstVisibleItemScrollOffset < 48
        }
    }
    var seenTopDnsId by remember { mutableLongStateOf(dnsEvents.firstOrNull()?.id ?: 0L) }
    val newestDnsId = dnsEvents.firstOrNull()?.id ?: 0L

    LaunchedEffect(newestDnsId, isDnsAtTop, autoScroll) {
        if (autoScroll && newestDnsId > 0L) {
            smoothJumpToTop(dnsListState)
            seenTopDnsId = newestDnsId
        } else if (isDnsAtTop) {
            if (newestDnsId > 0L) {
                dnsListState.scrollToItem(0)
            }
            seenTopDnsId = newestDnsId
        }
    }

    val unseenDnsCount = remember(dnsEvents, seenTopDnsId, isDnsAtTop, autoScroll) {
        if (autoScroll || isDnsAtTop || seenTopDnsId == 0L) 0
        else dnsEvents.count { it.id > seenTopDnsId }
    }

    // Memoize summary stats, grouping, and time section headers per flow snapshot
    val summaryStats = remember(flows) {
        var blocked = 0
        var bytes = 0L
        for (f in flows) {
            if (f.isBlocked) blocked++
            bytes += f.txBytes + f.rxBytes
        }
        FilteredStats(count = flows.size, blockedCount = blocked, totalBytes = bytes)
    }

    val flowGroups = remember(flows, groupConnections) {
        if (groupConnections) ConnectionsGrouping.groupFlows(flows) else emptyList()
    }

    val flowEntries = remember(flows, flowGroups, groupConnections) {
        if (flows.isEmpty()) return@remember emptyList<FlowListEntry>()
        val nowMs = System.currentTimeMillis()
        val result = ArrayList<FlowListEntry>(
            if (groupConnections) flowGroups.size + 4 else flows.size + 4
        )
        var lastBucket: String? = null
        val bucketCounts = HashMap<String, Int>()
        if (groupConnections) {
            for (g in flowGroups) {
                val bucket = ConnectionsGrouping.timeBucketKey(g.latestAt, nowMs)
                if (bucket != lastBucket) {
                    val occ = bucketCounts.getOrDefault(bucket, 0)
                    bucketCounts[bucket] = occ + 1
                    result.add(FlowListEntry.Header(itemKey = "hdr:$bucket:$occ", bucketKey = bucket))
                    lastBucket = bucket
                }
                result.add(FlowListEntry.GroupedFlow(g))
            }
        } else {
            for (f in flows) {
                val bucket = ConnectionsGrouping.timeBucketKey(f.startedAt, nowMs)
                if (bucket != lastBucket) {
                    val occ = bucketCounts.getOrDefault(bucket, 0)
                    bucketCounts[bucket] = occ + 1
                    result.add(FlowListEntry.Header(itemKey = "hdr:$bucket:$occ", bucketKey = bucket))
                    lastBucket = bucket
                }
                result.add(FlowListEntry.RawFlow(f))
            }
        }
        result
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                    SegmentedButton(
                        selected = !showDns,
                        onClick = { showDns = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    ) {
                        Text(stringResource(R.string.tab_flows))
                    }
                    SegmentedButton(
                        selected = showDns,
                        onClick = { showDns = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    ) {
                        Text(stringResource(R.string.tab_dns))
                    }
                }

                FilterChip(
                    selected = autoScroll,
                    onClick = { onToggleAutoScroll(!autoScroll) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.VerticalAlignTop,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(stringResource(R.string.connections_auto_scroll), maxLines = 1) }
                )
            }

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

            if (!showDns) {
                // Time range + Grouped toggle strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = groupConnections,
                        onClick = { onToggleGrouping(!groupConnections) },
                        modifier = Modifier.height(32.dp),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Layers,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.connections_grouped),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    TimeRangeFilter.entries.forEach { range ->
                        val label = when (range) {
                            TimeRangeFilter.ALL -> stringResource(R.string.connections_time_all)
                            TimeRangeFilter.LAST_5M -> stringResource(R.string.connections_time_5m)
                            TimeRangeFilter.LAST_1H -> stringResource(R.string.connections_time_1h)
                            TimeRangeFilter.TODAY -> stringResource(R.string.connections_time_today)
                        }
                        FilterChip(
                            selected = timeRangeFilter == range,
                            onClick = { onTimeRangeChange(range) },
                            modifier = Modifier.height(32.dp),
                            label = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                        )
                    }
                }

                // Protocol / category filter strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (appFilterLabel != null) {
                        InputChip(
                            selected = true,
                            onClick = onClearAppFilter,
                            modifier = Modifier.height(32.dp),
                            label = {
                                Text(
                                    text = appFilterLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        )
                    }
                    ConnectionFilter.entries.forEach { filter ->
                        val label = when (filter) {
                            ConnectionFilter.ALL -> stringResource(R.string.filter_all)
                            ConnectionFilter.BLOCKED -> stringResource(R.string.filter_blocked)
                            ConnectionFilter.TRACKERS -> stringResource(R.string.filter_trackers)
                            ConnectionFilter.TCP -> "TCP"
                            ConnectionFilter.UDP -> "UDP"
                            ConnectionFilter.DNS -> "DNS"
                            ConnectionFilter.TLS -> "TLS"
                            ConnectionFilter.QUIC -> "QUIC"
                            ConnectionFilter.HTTP -> "HTTP"
                        }
                        FilterChip(
                            selected = protocolFilter == filter,
                            onClick = { onFilterChange(filter) },
                            modifier = Modifier.height(32.dp),
                            label = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                        )
                    }
                }

                // Compact 1-line filtered summary strip
                if (summaryStats.count > 0) {
                    val bytesText = remember(summaryStats.totalBytes) {
                        Formatters.formatBytes(summaryStats.totalBytes)
                    }
                    val summaryText = if (groupConnections) {
                        stringResource(
                            R.string.connections_summary_grouped,
                            summaryStats.count,
                            flowGroups.size,
                            summaryStats.blockedCount,
                            bytesText
                        )
                    } else {
                        stringResource(
                            R.string.connections_summary_raw,
                            summaryStats.count,
                            summaryStats.blockedCount,
                            bytesText
                        )
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ) {
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            if (showDns) {
                val q = searchQuery.trim().lowercase()
                val filteredDns = remember(dnsEvents, q) {
                    if (q.isEmpty()) dnsEvents else dnsEvents.filter { d ->
                        d.domain.lowercase().contains(q) ||
                            d.resolvedIps.lowercase().contains(q) ||
                            d.appName.lowercase().contains(q)
                    }
                }
                if (filteredDns.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.dns_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        state = dnsListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredDns, key = { it.id }) { dns ->
                            DnsRow(
                                dns = dns,
                                settings = settings,
                                modifier = Modifier.animateItem(
                                    fadeInSpec = tween(160),
                                    fadeOutSpec = tween(100)
                                )
                            )
                        }
                        item { Spacer(modifier = Modifier.height(12.dp)) }
                    }
                }
            } else {
                if (flowEntries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val isFiltered = searchQuery.isNotBlank() ||
                            protocolFilter != ConnectionFilter.ALL ||
                            timeRangeFilter != TimeRangeFilter.ALL ||
                            appFilterLabel != null
                        val emptyText = if (isFiltered) {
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
                        state = flowsListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(flowEntries, key = { it.itemKey }) { entry ->
                            when (entry) {
                                is FlowListEntry.Header -> {
                                    TimeSectionHeader(
                                        bucketKey = entry.bucketKey,
                                        settings = settings
                                    )
                                }

                                is FlowListEntry.RawFlow -> {
                                    ConnectionRow(
                                        flow = entry.flow,
                                        settings = settings,
                                        uidResolver = uidResolver,
                                        modifier = Modifier.animateItem(
                                            fadeInSpec = tween(160),
                                            fadeOutSpec = tween(100)
                                        ),
                                        onClick = { onSelectFlow(entry.flow) }
                                    )
                                }

                                is FlowListEntry.GroupedFlow -> {
                                    val group = entry.group
                                    if (group.count == 1) {
                                        ConnectionRow(
                                            flow = group.representative,
                                            settings = settings,
                                            uidResolver = uidResolver,
                                            modifier = Modifier.animateItem(
                                                fadeInSpec = tween(160),
                                                fadeOutSpec = tween(100)
                                            ),
                                            onClick = { onSelectFlow(group.representative) }
                                        )
                                    } else {
                                        val isExpanded = group.key in expandedGroupKeys
                                        val showAll = group.key in fullyExpandedGroupKeys
                                        FlowGroupRow(
                                            group = group,
                                            expanded = isExpanded,
                                            showAllChildren = showAll,
                                            settings = settings,
                                            uidResolver = uidResolver,
                                            modifier = Modifier.animateItem(
                                                fadeInSpec = tween(160),
                                                fadeOutSpec = tween(100)
                                            ),
                                            onToggleExpand = {
                                                expandedGroupKeys = if (isExpanded) {
                                                    expandedGroupKeys - group.key
                                                } else {
                                                    expandedGroupKeys + group.key
                                                }
                                            },
                                            onShowAllChildren = {
                                                fullyExpandedGroupKeys = fullyExpandedGroupKeys + group.key
                                            },
                                            onSelectChild = onSelectFlow
                                        )
                                    }
                                }
                            }
                        }
                        item { Spacer(modifier = Modifier.height(12.dp)) }
                    }
                }
            }

            // Telegram-style floating "↑ N new" pill when scrolled away from top
            val activeUnseen = if (showDns) unseenDnsCount else unseenFlowsCount
            androidx.compose.animation.AnimatedVisibility(
                visible = activeUnseen > 0,
                enter = fadeIn() + slideInVertically { -it },
                exit = fadeOut() + slideOutVertically { -it },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shadowElevation = 6.dp,
                    modifier = Modifier.clickable {
                        scope.launch {
                            if (showDns) {
                                smoothJumpToTop(dnsListState)
                                seenTopDnsId = newestDnsId
                            } else {
                                smoothJumpToTop(flowsListState)
                                seenTopFlowId = newestFlowId
                            }
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.connections_new_count, activeUnseen),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeSectionHeader(
    bucketKey: String,
    settings: AppSettings
) {
    val label = when {
        bucketKey == ConnectionsGrouping.BUCKET_RECENT -> stringResource(R.string.connections_section_recent)
        bucketKey == ConnectionsGrouping.BUCKET_TODAY -> stringResource(R.string.connections_section_today)
        bucketKey == ConnectionsGrouping.BUCKET_YESTERDAY -> stringResource(R.string.connections_section_yesterday)
        bucketKey.startsWith(ConnectionsGrouping.BUCKET_DAY_PREFIX) -> {
            remember(bucketKey, settings.language, settings.calendarType) {
                val epochMs = bucketKey.removePrefix(ConnectionsGrouping.BUCKET_DAY_PREFIX).toLongOrNull() ?: 0L
                DateDisplay.formatDate(epochMs, settings.language, settings.calendarType)
            }
        }
        else -> bucketKey
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp, start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
    }
}

@Composable
private fun FlowGroupRow(
    group: FlowGroup,
    expanded: Boolean,
    showAllChildren: Boolean,
    settings: AppSettings,
    uidResolver: UidResolver,
    modifier: Modifier = Modifier,
    onToggleExpand: () -> Unit,
    onShowAllChildren: () -> Unit,
    onSelectChild: (FlowEntity) -> Unit
) {
    val rep = group.representative
    val protoColor = when (rep.protocol) {
        Formatters.PROTO_TCP -> Color(0xFF1E88E5)
        Formatters.PROTO_UDP -> Color(0xFF8E24AA)
        else -> Color(0xFF546E7A)
    }
    val category = remember(rep.domain) { DomainClassifier.classify(rep.domain) }
    val title = rep.domain ?: "${rep.dstIp}:${rep.dstPort}"
    val subtitleEndpoint = if (rep.domain != null) "${rep.dstIp}:${rep.dstPort}" else stringResource(R.string.domain_unknown)
    val timeLabel = remember(group.latestAt, settings.language, settings.calendarType) {
        DateDisplay.formatTime(
            epochMs = group.latestAt,
            language = settings.language,
            calendar = settings.calendarType,
            includeSeconds = true
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = if (expanded) 2.dp else 1.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIconImage(
                    packageName = rep.packageName,
                    uidResolver = uidResolver,
                    size = 38.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        MiniPill(
                            text = "×${group.count}",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = "${rep.appName} · $subtitleEndpoint",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        MiniPill(
                            text = Formatters.protocolName(rep.protocol),
                            containerColor = protoColor.copy(alpha = 0.14f),
                            contentColor = protoColor
                        )
                        if (rep.domainSource != DomainSource.UNKNOWN) {
                            val srcColor = when (rep.domainSource) {
                                DomainSource.TLS_SNI -> Color(0xFF00897B)
                                DomainSource.QUIC_SNI -> Color(0xFF6A1B9A)
                                DomainSource.DNS -> Color(0xFF00ACC1)
                                else -> Color(0xFFF57C00)
                            }
                            MiniPill(
                                text = rep.domainSource,
                                containerColor = srcColor.copy(alpha = 0.14f),
                                contentColor = srcColor
                            )
                        }
                        if (category != DomainCategory.GENERAL) {
                            CategoryPill(category)
                        }
                        if (rep.isBlocked) {
                            MiniPill(
                                text = "BLOCKED",
                                containerColor = Color(0xFFD32F2F).copy(alpha = 0.16f),
                                contentColor = Color(0xFFC62828)
                            )
                        } else if (group.anyActive) {
                            MiniPill(
                                text = stringResource(R.string.active_now),
                                containerColor = Color(0xFF43A047).copy(alpha = 0.16f),
                                contentColor = Color(0xFF2E7D32)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = null,
                            tint = Color(0xFFF57C00),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = Formatters.formatBytes(group.totalTxBytes),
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
                            text = Formatters.formatBytes(group.totalRxBytes),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            if (expanded) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                val visibleFlows = if (showAllChildren || group.flows.size <= MAX_INITIAL_GROUP_CHILDREN) {
                    group.flows
                } else {
                    group.flows.take(MAX_INITIAL_GROUP_CHILDREN)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    visibleFlows.forEach { child ->
                        FlowGroupChildRow(
                            flow = child,
                            settings = settings,
                            onClick = { onSelectChild(child) }
                        )
                    }
                    val remaining = group.flows.size - visibleFlows.size
                    if (remaining > 0) {
                        Text(
                            text = stringResource(R.string.connections_group_show_more, remaining),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onShowAllChildren)
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FlowGroupChildRow(
    flow: FlowEntity,
    settings: AppSettings,
    onClick: () -> Unit
) {
    val timeLabel = remember(flow.startedAt, settings.language, settings.calendarType) {
        DateDisplay.formatTime(
            epochMs = flow.startedAt,
            language = settings.language,
            calendar = settings.calendarType,
            includeSeconds = true
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 24.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = timeLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "${flow.dstIp}:${flow.dstPort}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (flow.isBlocked) {
            MiniPill(
                text = "BLOCKED",
                containerColor = Color(0xFFD32F2F).copy(alpha = 0.14f),
                contentColor = Color(0xFFC62828)
            )
        } else if (flow.endedAt == null) {
            MiniPill(
                text = stringResource(R.string.active_now),
                containerColor = Color(0xFF43A047).copy(alpha = 0.14f),
                contentColor = Color(0xFF2E7D32)
            )
        }
        Text(
            text = "↑${Formatters.formatBytes(flow.txBytes)} ↓${Formatters.formatBytes(flow.rxBytes)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DnsRow(
    dns: DnsEntity,
    settings: AppSettings,
    modifier: Modifier = Modifier
) {
    val category = DomainClassifier.classify(dns.domain)
    val qTypeName = when (dns.queryType) {
        1 -> "A"
        28 -> "AAAA"
        5 -> "CNAME"
        65 -> "HTTPS"
        16 -> "TXT"
        else -> "T${dns.queryType}"
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dns.domain,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = DateDisplay.formatTime(dns.timestamp, settings.language, settings.calendarType),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (dns.resolvedIps.isNotBlank()) {
                Text(
                    text = "→ ${dns.resolvedIps}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MiniPill(
                    text = qTypeName,
                    containerColor = Color(0xFF00ACC1).copy(alpha = 0.14f),
                    contentColor = Color(0xFF00838F)
                )
                MiniPill(
                    text = if (dns.isResponse) "RESP" else "QUERY",
                    containerColor = Color(0xFF5C6BC0).copy(alpha = 0.14f),
                    contentColor = Color(0xFF3949AB)
                )
                if (category != DomainCategory.GENERAL) {
                    CategoryPill(category)
                }
                Text(
                    text = dns.appName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CategoryPill(category: DomainCategory) {
    val color = when (category) {
        DomainCategory.ADS -> Color(0xFFD32F2F)
        DomainCategory.TRACKER -> Color(0xFFE65100)
        DomainCategory.TELEMETRY -> Color(0xFFF57C00)
        DomainCategory.PUSH -> Color(0xFF7B1FA2)
        DomainCategory.AUTH -> Color(0xFF00796B)
        DomainCategory.CDN -> Color(0xFF455A64)
        DomainCategory.API -> Color(0xFF1976D2)
        DomainCategory.GENERAL -> Color(0xFF607D8B)
    }
    MiniPill(
        text = category.label,
        containerColor = color.copy(alpha = 0.14f),
        contentColor = color
    )
}

@Composable
private fun ConnectionRow(
    flow: FlowEntity,
    settings: AppSettings,
    uidResolver: UidResolver,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val protoColor = when (flow.protocol) {
        Formatters.PROTO_TCP -> Color(0xFF1E88E5)
        Formatters.PROTO_UDP -> Color(0xFF8E24AA)
        else -> Color(0xFF546E7A)
    }

    val category = remember(flow.domain) { DomainClassifier.classify(flow.domain) }
    val title = flow.domain ?: "${flow.dstIp}:${flow.dstPort}"
    val subtitleEndpoint = if (flow.domain != null) "${flow.dstIp}:${flow.dstPort}" else stringResource(R.string.domain_unknown)
    val timeLabel = remember(flow.startedAt, settings.language, settings.calendarType) {
        DateDisplay.formatTime(
            epochMs = flow.startedAt,
            language = settings.language,
            calendar = settings.calendarType,
            includeSeconds = true
        )
    }

    Surface(
        modifier = modifier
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
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    MiniPill(
                        text = Formatters.protocolName(flow.protocol),
                        containerColor = protoColor.copy(alpha = 0.14f),
                        contentColor = protoColor
                    )
                    if (flow.domainSource != DomainSource.UNKNOWN) {
                        val srcColor = when (flow.domainSource) {
                            DomainSource.TLS_SNI -> Color(0xFF00897B)
                            DomainSource.QUIC_SNI -> Color(0xFF6A1B9A)
                            DomainSource.DNS -> Color(0xFF00ACC1)
                            else -> Color(0xFFF57C00)
                        }
                        MiniPill(
                            text = flow.domainSource,
                            containerColor = srcColor.copy(alpha = 0.14f),
                            contentColor = srcColor
                        )
                    }
                    if (category != DomainCategory.GENERAL) {
                        CategoryPill(category)
                    }
                    if (flow.isBlocked) {
                        MiniPill(
                            text = "BLOCKED",
                            containerColor = Color(0xFFD32F2F).copy(alpha = 0.16f),
                            contentColor = Color(0xFFC62828)
                        )
                    } else if (flow.endedAt == null) {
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

/**
 * Telegram-style smooth jump: if far down the list, snap close to the top first
 * so Compose doesn't measure and animate through hundreds of off-screen rows.
 */
private suspend fun smoothJumpToTop(listState: LazyListState) {
    if (listState.firstVisibleItemIndex > 10) {
        listState.scrollToItem(6)
    }
    listState.animateScrollToItem(0)
}
