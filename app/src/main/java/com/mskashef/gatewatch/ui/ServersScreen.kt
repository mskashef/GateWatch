package com.mskashef.gatewatch.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.core.DateDisplay
import com.mskashef.gatewatch.core.Formatters
import com.mskashef.gatewatch.data.AppSettings
import com.mskashef.gatewatch.data.SubscriptionEntity
import com.mskashef.gatewatch.data.VpnProfileEntity
import com.mskashef.gatewatch.proxy.QrCodeGenerator

private enum class ServerSortMode {
    DEFAULT,
    PING,
    NAME
}

private const val GROUP_ALL = -1L
private const val GROUP_MANUAL = 0L

private val AccentCyan = Color(0xFF38BDF8)
private val AccentTeal = Color(0xFF00BFA5)
private val PingGreen = Color(0xFF10B981)
private val PingAmber = Color(0xFFF59E0B)
private val PingRed = Color(0xFFEF4444)

@Composable
fun ServersScreen(
    profiles: List<VpnProfileEntity>,
    subscriptions: List<SubscriptionEntity>,
    activeProfileId: Long,
    selectedGroupId: Long,
    onSelectGroup: (Long) -> Unit,
    onReorderSubscriptions: (List<Long>) -> Unit,
    isVpnRunning: Boolean,
    isVpnTransitioning: Boolean,
    testingProfileIds: Set<Long>,
    batchTestProgress: Pair<Int, Int>?,
    updatingSubIds: Set<Long>,
    settings: AppSettings,
    onStartStop: () -> Unit,
    onSelectProfile: (VpnProfileEntity) -> Unit,
    onImportRaw: (String) -> Unit,
    onScanQr: () -> Unit,
    onTestOneDelay: (VpnProfileEntity) -> Unit,
    onTestAllDelay: () -> Unit,
    onTestSubDelay: (Long) -> Unit,
    onRemoveFailed: () -> Unit,
    onSelectFastest: (groupId: Long, onSelected: (Long) -> Unit) -> Unit,
    onCreateManual: () -> Unit,
    onEditConfig: (VpnProfileEntity) -> Unit,
    onDeleteProfile: (VpnProfileEntity) -> Unit,
    onCopyMessage: () -> Unit,
    onSaveSubscription: (SubscriptionEntity?, String, String, String) -> Unit,
    onUpdateSubscription: (SubscriptionEntity) -> Unit,
    onUpdateAllSubscriptions: () -> Unit,
    onDeleteSubscription: (SubscriptionEntity) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var sortMode by remember { mutableStateOf(ServerSortMode.PING) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var addMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var qrTarget by remember { mutableStateOf<VpnProfileEntity?>(null) }
    var showSubDialog by remember { mutableStateOf(false) }
    var showReorderSubsDialog by remember { mutableStateOf(false) }
    var editSubTarget by remember { mutableStateOf<SubscriptionEntity?>(null) }
    var infoSubTarget by remember { mutableStateOf<SubscriptionEntity?>(null) }
    var pendingScrollProfileId by remember { mutableStateOf<Long?>(null) }
    val listState = rememberLazyListState()

    val hasManualProfiles = remember(profiles) {
        profiles.any { it.subscriptionId == null }
    }

    // If saved group was deleted or no longer exists, fall back cleanly to All
    val effectiveGroupId = when {
        selectedGroupId == GROUP_ALL -> GROUP_ALL
        selectedGroupId == GROUP_MANUAL -> if (hasManualProfiles) GROUP_MANUAL else GROUP_ALL
        subscriptions.any { it.id == selectedGroupId } -> selectedGroupId
        else -> GROUP_ALL
    }

    fun sortList(list: List<VpnProfileEntity>): List<VpnProfileEntity> = when (sortMode) {
        ServerSortMode.DEFAULT -> list
        ServerSortMode.NAME -> list.sortedBy { it.name.lowercase() }
        ServerSortMode.PING -> list.sortedWith(
            compareBy(
                {
                    val d = it.lastDelayMs
                    when {
                        d != null && d > 0 -> 0
                        d == null -> 1
                        else -> 2
                    }
                },
                { it.lastDelayMs?.takeIf { ms -> ms > 0 } ?: Int.MAX_VALUE }
            )
        )
    }

    val manualProfiles = remember(profiles, sortMode) {
        sortList(profiles.filter { it.subscriptionId == null })
    }
    val allProfilesSorted = remember(profiles, sortMode) {
        sortList(profiles)
    }
    val subNamesMap = remember(subscriptions) {
        subscriptions.associate { it.id to it.name }
    }
    val subProfilesMap = remember(profiles, subscriptions, sortMode) {
        subscriptions.associate { sub ->
            sub.id to sortList(profiles.filter { it.subscriptionId == sub.id })
        }
    }
    val subsToShow = when (effectiveGroupId) {
        GROUP_ALL -> subscriptions
        GROUP_MANUAL -> emptyList()
        else -> subscriptions.filter { it.id == effectiveGroupId }
    }

    LaunchedEffect(pendingScrollProfileId, effectiveGroupId, allProfilesSorted, manualProfiles, subsToShow) {
        val targetId = pendingScrollProfileId ?: return@LaunchedEffect
        var idx = 0
        var found = -1
        when (effectiveGroupId) {
            GROUP_ALL -> {
                if (subscriptions.isNotEmpty()) idx++ // AllSubscriptionsSummaryCard
                val pos = allProfilesSorted.indexOfFirst { it.id == targetId }
                if (pos >= 0) found = idx + pos
            }

            GROUP_MANUAL -> {
                val pos = manualProfiles.indexOfFirst { it.id == targetId }
                if (pos >= 0) found = pos
            }

            else -> {
                for (sub in subsToShow) {
                    idx++ // SubscriptionBannerCard
                    val nodes = subProfilesMap[sub.id].orEmpty()
                    val pos = nodes.indexOfFirst { it.id == targetId }
                    if (pos >= 0) {
                        found = idx + pos
                        break
                    }
                    idx += nodes.size
                }
            }
        }
        if (found >= 0) {
            listState.animateScrollToItem(found)
        }
        pendingScrollProfileId = null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Sleek top toolbar: Sort dropdown | Ping All | QR Scan | + Add | ⋮ More
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { sortMenuOpen = true }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        val sortLabel = when (sortMode) {
                            ServerSortMode.DEFAULT -> stringResource(R.string.servers_sort_default)
                            ServerSortMode.PING -> stringResource(R.string.servers_sort_label) + ": Ping"
                            ServerSortMode.NAME -> stringResource(R.string.servers_sort_name)
                        }
                        Text(
                            text = sortLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Ping") },
                            onClick = { sortMode = ServerSortMode.PING; sortMenuOpen = false }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.servers_sort_name)) },
                            onClick = { sortMode = ServerSortMode.NAME; sortMenuOpen = false }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.servers_sort_default)) },
                            onClick = { sortMode = ServerSortMode.DEFAULT; sortMenuOpen = false }
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                // Ping All action
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = profiles.isNotEmpty() && batchTestProgress == null) {
                            if (effectiveGroupId > 0L) onTestSubDelay(effectiveGroupId)
                            else onTestAllDelay()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (batchTestProgress != null) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = AccentCyan
                        )
                        Text(
                            text = "${batchTestProgress.first}/${batchTestProgress.second}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = AccentCyan
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.servers_ping_all),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = AccentCyan
                        )
                    }
                }

                IconButton(onClick = onScanQr, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = stringResource(R.string.servers_scan_qr),
                        tint = AccentCyan,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Box {
                    IconButton(onClick = { addMenuOpen = true }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.servers_add_manual),
                            tint = AccentCyan,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    DropdownMenu(expanded = addMenuOpen, onDismissRequest = { addMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.servers_create_form)) },
                            leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                            onClick = {
                                addMenuOpen = false
                                onCreateManual()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.servers_add_paste)) },
                            leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null) },
                            onClick = {
                                addMenuOpen = false
                                val clipText = clipboard.getText()?.text.orEmpty()
                                if (clipText.isNotBlank()) onImportRaw(clipText) else showAddDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.servers_add_link_json)) },
                            leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                            onClick = {
                                addMenuOpen = false
                                showAddDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.subs_add)) },
                            leadingIcon = { Icon(Icons.Rounded.RssFeed, contentDescription = null) },
                            onClick = {
                                addMenuOpen = false
                                editSubTarget = null
                                showSubDialog = true
                            }
                        )
                    }
                }

                Box {
                    IconButton(onClick = { moreMenuOpen = true }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.servers_select_fastest)) },
                            leadingIcon = { Icon(Icons.Rounded.Speed, contentDescription = null, tint = AccentCyan) },
                            onClick = {
                                moreMenuOpen = false
                                onSelectFastest(effectiveGroupId) { selectedId ->
                                    pendingScrollProfileId = selectedId
                                }
                            }
                        )
                        if (subscriptions.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.subs_update_all)) },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                onClick = {
                                    moreMenuOpen = false
                                    onUpdateAllSubscriptions()
                                }
                            )
                        }
                        if (subscriptions.size > 1) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.subs_reorder_title)) },
                                leadingIcon = { Icon(Icons.Rounded.Reorder, contentDescription = null) },
                                onClick = {
                                    moreMenuOpen = false
                                    showReorderSubsDialog = true
                                }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(R.string.servers_remove_failed),
                                    color = PingRed
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = PingRed)
                            },
                            onClick = {
                                moreMenuOpen = false
                                onRemoveFailed()
                            }
                        )
                    }
                }
            }

            // Group / Subscription pill filter strip (All | Manual | Sub1 | Sub2 ...)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GroupPillChip(
                    label = stringResource(R.string.servers_group_all),
                    selected = effectiveGroupId == GROUP_ALL,
                    onClick = { onSelectGroup(GROUP_ALL) }
                )
                if (hasManualProfiles) {
                    GroupPillChip(
                        label = stringResource(R.string.servers_group_manual),
                        selected = effectiveGroupId == GROUP_MANUAL,
                        onClick = { onSelectGroup(GROUP_MANUAL) }
                    )
                }
                subscriptions.forEach { sub ->
                    GroupPillChip(
                        label = sub.name,
                        selected = effectiveGroupId == sub.id,
                        onClick = { onSelectGroup(sub.id) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            val nothingToShow = when (effectiveGroupId) {
                GROUP_ALL -> profiles.isEmpty() && subscriptions.isEmpty()
                GROUP_MANUAL -> manualProfiles.isEmpty()
                else -> false
            }

            if (nothingToShow) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.size(52.dp)
                        )
                        Text(
                            text = stringResource(R.string.servers_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.servers_empty_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = 4.dp,
                        bottom = 92.dp // clearance for floating Power FAB
                    ),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    when (effectiveGroupId) {
                        GROUP_ALL -> {
                            // Single aggregated subscription summary card so all servers sort cleanly together (e.g. by Ping)
                            if (subscriptions.isNotEmpty()) {
                                item(key = "all_subs_summary") {
                                    AllSubscriptionsSummaryCard(
                                        subscriptions = subscriptions,
                                        totalServerCount = profiles.size,
                                        isUpdatingAny = updatingSubIds.isNotEmpty(),
                                        onUpdateAll = onUpdateAllSubscriptions,
                                        onPingAll = onTestAllDelay
                                    )
                                }
                            }
                            items(allProfilesSorted, key = { "p:${it.id}" }) { profile ->
                                SignatureServerCard(
                                    profile = profile,
                                    selected = profile.id == activeProfileId,
                                    isTesting = profile.id in testingProfileIds,
                                    sourceLabel = profile.subscriptionId?.let { subNamesMap[it] },
                                    onSelect = { onSelectProfile(profile) },
                                    onTestDelay = { onTestOneDelay(profile) },
                                    onEdit = { onEditConfig(profile) },
                                    onShareQr = { qrTarget = profile },
                                    onDelete = { onDeleteProfile(profile) }
                                )
                            }
                        }

                        GROUP_MANUAL -> {
                            items(manualProfiles, key = { "p:${it.id}" }) { profile ->
                                SignatureServerCard(
                                    profile = profile,
                                    selected = profile.id == activeProfileId,
                                    isTesting = profile.id in testingProfileIds,
                                    onSelect = { onSelectProfile(profile) },
                                    onTestDelay = { onTestOneDelay(profile) },
                                    onEdit = { onEditConfig(profile) },
                                    onShareQr = { qrTarget = profile },
                                    onDelete = { onDeleteProfile(profile) }
                                )
                            }
                        }

                        else -> {
                            subsToShow.forEach { sub ->
                                val nodes = subProfilesMap[sub.id].orEmpty()
                                item(key = "sub:${sub.id}") {
                                    SubscriptionBannerCard(
                                        sub = sub,
                                        actualCount = nodes.size,
                                        isUpdating = sub.id in updatingSubIds,
                                        onOpenInfo = { infoSubTarget = sub },
                                        onUpdate = { onUpdateSubscription(sub) },
                                        onPingGroup = { onTestSubDelay(sub.id) },
                                        onEdit = {
                                            editSubTarget = sub
                                            showSubDialog = true
                                        },
                                        onDelete = { onDeleteSubscription(sub) }
                                    )
                                }
                                items(nodes, key = { "p:${it.id}" }) { profile ->
                                    SignatureServerCard(
                                        profile = profile,
                                        selected = profile.id == activeProfileId,
                                        isTesting = profile.id in testingProfileIds,
                                        onSelect = { onSelectProfile(profile) },
                                        onTestDelay = { onTestOneDelay(profile) },
                                        onEdit = { onEditConfig(profile) },
                                        onShareQr = { qrTarget = profile },
                                        onDelete = { onDeleteProfile(profile) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Signature floating Power button in bottom-end corner
        FloatingActionButton(
            onClick = { if (!isVpnTransitioning) onStartStop() },
            shape = CircleShape,
            containerColor = if (isVpnRunning) AccentTeal else AccentCyan,
            contentColor = Color(0xFF00242B),
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .size(58.dp)
        ) {
            if (isVpnTransitioning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.8.dp,
                    color = Color(0xFF00242B)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = stringResource(if (isVpnRunning) R.string.action_stop else R.string.action_start),
                    modifier = Modifier.size(30.dp)
                )
            }
        }
    }

    if (showAddDialog) {
        AddProfileDialog(
            onImport = { text ->
                onImportRaw(text)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false }
        )
    }

    val qrProfile = qrTarget
    if (qrProfile != null) {
        QrShareDialog(
            profile = qrProfile,
            onCopy = {
                clipboard.setText(AnnotatedString(qrProfile.rawConfig))
                onCopyMessage()
            },
            onDismiss = { qrTarget = null }
        )
    }

    if (showSubDialog) {
        SubscriptionEditDialog(
            existing = editSubTarget,
            onSave = { name, url, ua ->
                onSaveSubscription(editSubTarget, name, url, ua)
                showSubDialog = false
                editSubTarget = null
            },
            onDismiss = {
                showSubDialog = false
                editSubTarget = null
            }
        )
    }

    val infoSub = infoSubTarget
    if (infoSub != null) {
        SubscriptionInfoDialog(
            sub = infoSub,
            settings = settings,
            onDismiss = { infoSubTarget = null }
        )
    }

    if (showReorderSubsDialog) {
        SubscriptionReorderDialog(
            subscriptions = subscriptions,
            onConfirm = { orderedIds ->
                onReorderSubscriptions(orderedIds)
                showReorderSubsDialog = false
            },
            onDismiss = { showReorderSubsDialog = false }
        )
    }
}

@Composable
private fun GroupPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = if (selected) AccentCyan.copy(alpha = 0.16f) else Color.Transparent,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) AccentCyan else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) AccentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun AllSubscriptionsSummaryCard(
    subscriptions: List<SubscriptionEntity>,
    totalServerCount: Int,
    isUpdatingAny: Boolean,
    onUpdateAll: () -> Unit,
    onPingAll: () -> Unit
) {
    val totalBytes = subscriptions.filter { it.totalBytes > 0L }.sumOf { it.totalBytes }
    val usedBytes = subscriptions.filter { it.totalBytes > 0L }
        .sumOf { (it.uploadBytes + it.downloadBytes).coerceAtLeast(0L) }
    val remainingBytes = (totalBytes - usedBytes).coerceAtLeast(0L)
    val progress = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val barColor = when {
        progress >= 0.90f -> PingRed
        progress >= 0.75f -> PingAmber
        else -> AccentCyan
    }
    val hasErrors = subscriptions.any { !it.lastError.isNullOrBlank() }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = onUpdateAll,
                    enabled = !isUpdatingAny,
                    modifier = Modifier.size(34.dp)
                ) {
                    if (isUpdatingAny) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = AccentCyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.subs_update_all),
                            tint = AccentCyan,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.subs_all_summary_title, subscriptions.size, totalServerCount),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (totalBytes > 0L) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${(progress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = barColor
                            )
                        }
                    }
                    if (totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { progress },
                            color = barColor,
                            trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                        )
                    }
                }

                IconButton(
                    onClick = onPingAll,
                    enabled = totalServerCount > 0,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = stringResource(R.string.servers_ping_all),
                        tint = AccentCyan,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            if (totalBytes > 0L || hasErrors) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (totalBytes > 0L) {
                        Text(
                            text = "${Formatters.formatBytes(usedBytes)} / ${Formatters.formatBytes(totalBytes)} · ${stringResource(R.string.subs_remaining, Formatters.formatBytes(remainingBytes))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (hasErrors) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.subs_all_some_errors),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = PingRed
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubscriptionBannerCard(
    sub: SubscriptionEntity,
    actualCount: Int,
    isUpdating: Boolean,
    onOpenInfo: () -> Unit,
    onUpdate: () -> Unit,
    onPingGroup: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val usedBytes = (sub.uploadBytes + sub.downloadBytes).coerceAtLeast(0L)
    val remainingBytes = (sub.totalBytes - usedBytes).coerceAtLeast(0L)
    val progress = if (sub.totalBytes > 0L) (usedBytes.toFloat() / sub.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val barColor = when {
        progress >= 0.90f -> PingRed
        progress >= 0.75f -> PingAmber
        else -> AccentCyan
    }
    val daysLeftText = if (sub.expireAtMs > 0L) {
        val diffDays = ((sub.expireAtMs - System.currentTimeMillis()) / 86_400_000L).toInt()
        if (diffDays <= 0) stringResource(R.string.servers_expired)
        else stringResource(R.string.servers_days_left, diffDays)
    } else null

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clickable(onClick = onOpenInfo),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = onUpdate,
                    enabled = !isUpdating,
                    modifier = Modifier.size(34.dp)
                ) {
                    if (isUpdating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = AccentCyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.subs_update_one),
                            tint = AccentCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${sub.name} ($actualCount)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (sub.totalBytes > 0L) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${(progress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = barColor
                            )
                        }
                    }
                    if (sub.totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { progress },
                            color = barColor,
                            trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                        )
                    }
                }

                IconButton(
                    onClick = onPingGroup,
                    enabled = actualCount > 0,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = stringResource(R.string.servers_ping_all),
                        tint = AccentCyan,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.subs_info_title)) },
                            onClick = { menuOpen = false; onOpenInfo() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.subs_update_one)) },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                            onClick = { menuOpen = false; onUpdate() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.subs_edit_title)) },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = { menuOpen = false; onEdit() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_clear), color = PingRed) },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = PingRed) },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }

            // Rich usage & expiration summary row (handles both limited & unlimited plans!)
            if (sub.totalBytes > 0L || usedBytes > 0L || daysLeftText != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val trafficText = when {
                        sub.totalBytes > 0L ->
                            "${Formatters.formatBytes(usedBytes)} / ${Formatters.formatBytes(sub.totalBytes)} · ${stringResource(R.string.subs_remaining, Formatters.formatBytes(remainingBytes))}"
                        usedBytes > 0L ->
                            "${Formatters.formatBytes(usedBytes)} · ${stringResource(R.string.subs_unlimited)}"
                        else -> ""
                    }
                    Text(
                        text = trafficText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (daysLeftText != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = daysLeftText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (sub.expireAtMs <= System.currentTimeMillis()) PingRed else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (!sub.announce.isNullOrBlank()) {
                Text(
                    text = sub.announce,
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentCyan,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            if (!sub.lastError.isNullOrBlank()) {
                Text(
                    text = sub.lastError,
                    style = MaterialTheme.typography.labelSmall,
                    color = PingRed,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun SubscriptionInfoDialog(
    sub: SubscriptionEntity,
    settings: AppSettings,
    onDismiss: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val usedBytes = (sub.uploadBytes + sub.downloadBytes).coerceAtLeast(0L)
    val remainingBytes = (sub.totalBytes - usedBytes).coerceAtLeast(0L)

    @Composable
    fun InfoLine(label: String, value: String) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = sub.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (sub.totalBytes > 0L) {
                    val progress = (usedBytes.toFloat() / sub.totalBytes.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        color = when {
                            progress >= 0.90f -> PingRed
                            progress >= 0.75f -> PingAmber
                            else -> AccentCyan
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                    InfoLine(stringResource(R.string.subs_info_remaining), Formatters.formatBytes(remainingBytes))
                    InfoLine(stringResource(R.string.subs_info_used), Formatters.formatBytes(usedBytes))
                    InfoLine(stringResource(R.string.subs_info_total), Formatters.formatBytes(sub.totalBytes))
                } else if (usedBytes > 0L) {
                    InfoLine(stringResource(R.string.subs_info_used), Formatters.formatBytes(usedBytes))
                    InfoLine(stringResource(R.string.subs_info_total), stringResource(R.string.subs_unlimited))
                }
                InfoLine(stringResource(R.string.subs_info_upload), Formatters.formatBytes(sub.uploadBytes))
                InfoLine(stringResource(R.string.subs_info_download), Formatters.formatBytes(sub.downloadBytes))
                if (sub.expireAtMs > 0L) {
                    InfoLine(
                        stringResource(R.string.subs_expires, "").trimEnd(':', ' '),
                        DateDisplay.formatDate(sub.expireAtMs, settings.language, settings.calendarType)
                    )
                }
                if (sub.updateIntervalHours > 0) {
                    InfoLine(
                        stringResource(R.string.subs_info_interval),
                        stringResource(R.string.subs_info_interval_hours, sub.updateIntervalHours)
                    )
                }
                if (sub.lastUpdatedAt > 0L) {
                    InfoLine(
                        stringResource(R.string.subs_info_last_updated),
                        DateDisplay.formatDateTime(sub.lastUpdatedAt, settings.language, settings.calendarType, includeSeconds = false)
                    )
                }
                if (!sub.announce.isNullOrBlank()) {
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.subs_info_announce),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = AccentCyan
                    )
                    Text(text = sub.announce, style = MaterialTheme.typography.bodySmall)
                }
                if (!sub.webPageUrl.isNullOrBlank() || !sub.supportUrl.isNullOrBlank()) {
                    HorizontalDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!sub.webPageUrl.isNullOrBlank()) {
                            TextButton(onClick = { runCatching { uriHandler.openUri(sub.webPageUrl) } }) {
                                Text(stringResource(R.string.subs_open_panel))
                            }
                        }
                        if (!sub.supportUrl.isNullOrBlank()) {
                            TextButton(onClick = { runCatching { uriHandler.openUri(sub.supportUrl) } }) {
                                Text(stringResource(R.string.subs_open_support))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun SignatureServerCard(
    profile: VpnProfileEntity,
    selected: Boolean,
    isTesting: Boolean,
    sourceLabel: String? = null,
    onSelect: () -> Unit,
    onTestDelay: () -> Unit,
    onEdit: () -> Unit,
    onShareQr: () -> Unit,
    onDelete: () -> Unit
) {
    val cardBg = if (selected) {
        AccentTeal.copy(alpha = 0.22f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val stripBg = if (selected) AccentCyan else MaterialTheme.colorScheme.surfaceVariant
    val stripFg = if (selected) Color(0xFF00242B) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(14.dp),
        color = cardBg,
        tonalElevation = if (selected) 2.dp else 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Vertical protocol badge strip (fixed height card + graphicsLayer rotation prevents layout inflation)
            Box(
                modifier = Modifier
                    .width(26.dp)
                    .fillMaxHeight()
                    .background(stripBg)
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = profile.protocol.uppercase(),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = stripFg,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier
                        .requiredWidth(68.dp)
                        .graphicsLayer { rotationZ = -90f }
                )
            }

            // Main content: Name + endpoint + solid ping badge
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = buildString {
                            append(profile.address)
                            if (profile.port > 0) append(":${profile.port}")
                            if (profile.security != "none") append(" · ${profile.security.uppercase()}")
                            if (!sourceLabel.isNullOrBlank()) append(" · $sourceLabel")
                            val totalBytes = profile.totalTxBytes + profile.totalRxBytes
                            if (totalBytes > 0L) append(" · ${Formatters.formatBytes(totalBytes)}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    // Tappable ping badge
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !isTesting, onClick = onTestDelay),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isTesting -> CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .size(14.dp),
                                strokeWidth = 2.dp,
                                color = AccentCyan
                            )
                            profile.lastDelayMs != null -> {
                                val badgeColor = when {
                                    profile.lastDelayMs <= 0 -> PingRed
                                    profile.lastDelayMs < 500 -> PingGreen
                                    profile.lastDelayMs < 1200 -> PingAmber
                                    else -> Color(0xFFEA580C)
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = badgeColor
                                ) {
                                    Text(
                                        text = if (profile.lastDelayMs > 0) "${profile.lastDelayMs} ms" else "ERR",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (badgeColor == PingGreen || badgeColor == PingAmber) {
                                            Color(0xFF00241A)
                                        } else Color.White,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            else -> Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Speed,
                                        contentDescription = stringResource(R.string.servers_test_one),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = "Ping",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Compact trailing action panel: Edit | Share/QR | Delete
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.editor_tab_form),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(onClick = onShareQr, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.servers_show_qr),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.action_clear),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun QrShareDialog(
    profile: VpnProfileEntity,
    onCopy: () -> Unit,
    onDismiss: () -> Unit
) {
    val qrBitmap: Bitmap? = remember(profile.rawConfig) {
        if (profile.rawConfig.length <= 2800) {
            QrCodeGenerator.generate(profile.rawConfig, sizePx = 640)
        } else null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = profile.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (qrBitmap != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .padding(10.dp)
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.servers_qr_title),
                            modifier = Modifier.size(220.dp)
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.servers_qr_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCopy) {
                Text(stringResource(R.string.servers_copy_link))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun SubscriptionEditDialog(
    existing: SubscriptionEntity?,
    onSave: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var url by remember { mutableStateOf(existing?.url ?: "") }
    var ua by remember { mutableStateOf(existing?.userAgent ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (existing == null) R.string.subs_add else R.string.subs_edit_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.subs_name_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.subs_url_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ua,
                    onValueChange = { ua = it },
                    label = { Text(stringResource(R.string.subs_ua_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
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
                enabled = url.trim().startsWith("http://", true) || url.trim().startsWith("https://", true),
                onClick = { onSave(name, url, ua) }
            ) {
                Text(stringResource(R.string.action_done))
            }
        }
    )
}

@Composable
private fun AddProfileDialog(
    onImport: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.servers_add_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(R.string.servers_add_hint)) },
                minLines = 5,
                maxLines = 10,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = { onImport(text) }
            ) {
                Text(stringResource(R.string.action_done))
            }
        }
    )
}

@Composable
private fun SubscriptionReorderDialog(
    subscriptions: List<SubscriptionEntity>,
    onConfirm: (List<Long>) -> Unit,
    onDismiss: () -> Unit
) {
    var ordered by remember(subscriptions) { mutableStateOf(subscriptions) }

    fun move(index: Int, delta: Int) {
        val target = index + delta
        if (target !in ordered.indices) return
        val mutable = ordered.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(target, item)
        ordered = mutable
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.subs_reorder_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.subs_reorder_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(ordered.size, key = { ordered[it].id }) { idx ->
                        val sub = ordered[idx]
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = AccentCyan.copy(alpha = 0.2f)
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = AccentCyan,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sub.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(R.string.subs_nodes_count, sub.nodeCount),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { move(idx, -1) },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = stringResource(R.string.subs_move_up),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { move(idx, 1) },
                                    enabled = idx < ordered.lastIndex,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = stringResource(R.string.subs_move_down),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(ordered.map { it.id }) }) {
                Text(stringResource(R.string.editor_save), fontWeight = FontWeight.Bold)
            }
        }
    )
}
