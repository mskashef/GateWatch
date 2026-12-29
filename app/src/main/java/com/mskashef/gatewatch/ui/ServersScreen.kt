package com.mskashef.gatewatch.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.core.DateDisplay
import com.mskashef.gatewatch.core.Formatters
import com.mskashef.gatewatch.data.AppSettings
import com.mskashef.gatewatch.data.ProfileProtocol
import com.mskashef.gatewatch.data.SubscriptionEntity
import com.mskashef.gatewatch.data.VpnProfileEntity
import com.mskashef.gatewatch.proxy.QrCodeGenerator
import com.mskashef.gatewatch.ui.components.MiniPill

@Composable
fun ServersScreen(
    profiles: List<VpnProfileEntity>,
    subscriptions: List<SubscriptionEntity>,
    activeProfileId: Long,
    testingProfileIds: Set<Long>,
    batchTestProgress: Pair<Int, Int>?,
    updatingSubIds: Set<Long>,
    settings: AppSettings,
    onSelectProfile: (VpnProfileEntity) -> Unit,
    onImportRaw: (String) -> Unit,
    onScanQr: () -> Unit,
    onTestOneDelay: (VpnProfileEntity) -> Unit,
    onTestAllDelay: () -> Unit,
    onRemoveFailed: () -> Unit,
    onRenameProfile: (VpnProfileEntity, String) -> Unit,
    onDeleteProfile: (VpnProfileEntity) -> Unit,
    onCopyMessage: () -> Unit,
    onSaveSubscription: (SubscriptionEntity?, String, String, String) -> Unit,
    onUpdateSubscription: (SubscriptionEntity) -> Unit,
    onUpdateAllSubscriptions: () -> Unit,
    onDeleteSubscription: (SubscriptionEntity) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var showSubs by remember { mutableStateOf(false) }
    var sortByDelay by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<VpnProfileEntity?>(null) }
    var qrTarget by remember { mutableStateOf<VpnProfileEntity?>(null) }
    var showSubDialog by remember { mutableStateOf(false) }
    var editSubTarget by remember { mutableStateOf<SubscriptionEntity?>(null) }

    val displayedProfiles = remember(profiles, sortByDelay) {
        if (!sortByDelay) profiles
        else profiles.sortedWith(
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

    Column(modifier = Modifier.fillMaxSize()) {
        // Segmented toggle: Servers | Subscriptions
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            SegmentedButton(
                selected = !showSubs,
                onClick = { showSubs = false },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
            ) {
                Text("${stringResource(R.string.servers_tab_nodes)} (${profiles.size})", maxLines = 1)
            }
            SegmentedButton(
                selected = showSubs,
                onClick = { showSubs = true },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
            ) {
                Text("${stringResource(R.string.servers_tab_subs)} (${subscriptions.size})", maxLines = 1)
            }
        }

        if (!showSubs) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val clipText = clipboard.getText()?.text.orEmpty()
                        if (clipText.isNotBlank()) onImportRaw(clipText) else showAddDialog = true
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.servers_import_clipboard), maxLines = 1)
                }
                OutlinedButton(
                    onClick = onScanQr,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = stringResource(R.string.servers_scan_qr), modifier = Modifier.size(20.dp))
                }
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.servers_add_manual), modifier = Modifier.size(20.dp))
                }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = null)
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.servers_test_all)) },
                            leadingIcon = { Icon(Icons.Rounded.Speed, contentDescription = null) },
                            enabled = profiles.isNotEmpty() && batchTestProgress == null,
                            onClick = {
                                showMenu = false
                                onTestAllDelay()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (sortByDelay) R.string.servers_sort_default else R.string.servers_sort_delay
                                    )
                                )
                            },
                            onClick = {
                                sortByDelay = !sortByDelay
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.servers_remove_failed), color = Color(0xFFD32F2F)) },
                            leadingIcon = {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = Color(0xFFD32F2F))
                            },
                            onClick = {
                                showMenu = false
                                onRemoveFailed()
                            }
                        )
                    }
                }
            }

            if (batchTestProgress != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(R.string.servers_testing_all, batchTestProgress.first, batchTestProgress.second),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (displayedProfiles.isEmpty()) {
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
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(48.dp)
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
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(displayedProfiles, key = { it.id }) { profile ->
                        ServerCard(
                            profile = profile,
                            selected = profile.id == activeProfileId,
                            isTesting = profile.id in testingProfileIds,
                            onSelect = { onSelectProfile(profile) },
                            onTestDelay = { onTestOneDelay(profile) },
                            onShowQr = { qrTarget = profile },
                            onCopy = {
                                clipboard.setText(AnnotatedString(profile.rawConfig))
                                onCopyMessage()
                            },
                            onRename = { renameTarget = profile },
                            onDelete = { onDeleteProfile(profile) }
                        )
                    }
                    item { Spacer(modifier = Modifier.height(12.dp)) }
                }
            }
        } else {
            // Subscriptions tab
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        editSubTarget = null
                        showSubDialog = true
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.subs_add), maxLines = 1)
                }
                OutlinedButton(
                    onClick = onUpdateAllSubscriptions,
                    enabled = subscriptions.isNotEmpty() && updatingSubIds.isEmpty(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.subs_update_all), maxLines = 1)
                }
            }

            if (subscriptions.isEmpty()) {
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
                            imageVector = Icons.Rounded.RssFeed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = stringResource(R.string.subs_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(subscriptions, key = { it.id }) { sub ->
                        SubscriptionCard(
                            sub = sub,
                            isUpdating = sub.id in updatingSubIds,
                            settings = settings,
                            onUpdate = { onUpdateSubscription(sub) },
                            onEdit = {
                                editSubTarget = sub
                                showSubDialog = true
                            },
                            onDelete = { onDeleteSubscription(sub) }
                        )
                    }
                    item { Spacer(modifier = Modifier.height(12.dp)) }
                }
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

    val target = renameTarget
    if (target != null) {
        RenameProfileDialog(
            initialName = target.name,
            onConfirm = { newName ->
                onRenameProfile(target, newName)
                renameTarget = null
            },
            onDismiss = { renameTarget = null }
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
}

@Composable
private fun ServerCard(
    profile: VpnProfileEntity,
    selected: Boolean,
    isTesting: Boolean,
    onSelect: () -> Unit,
    onTestDelay: () -> Unit,
    onShowQr: () -> Unit,
    onCopy: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val protoColor = when (profile.protocol) {
        ProfileProtocol.VLESS -> Color(0xFF00897B)
        ProfileProtocol.VMESS -> Color(0xFF1E88E5)
        ProfileProtocol.TROJAN -> Color(0xFF8E24AA)
        ProfileProtocol.SHADOWSOCKS -> Color(0xFFF57C00)
        else -> Color(0xFF546E7A)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (selected) {
            BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
        } else null,
        tonalElevation = if (selected) 2.dp else 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = onSelect)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (profile.port > 0) "${profile.address}:${profile.port}" else profile.address,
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
                        text = profile.protocol,
                        containerColor = protoColor.copy(alpha = 0.14f),
                        contentColor = protoColor
                    )
                    MiniPill(
                        text = profile.transport.uppercase(),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (profile.security != "none") {
                        val secColor = if (profile.security == "reality") Color(0xFFD81B60) else Color(0xFF00796B)
                        MiniPill(
                            text = profile.security.uppercase(),
                            containerColor = secColor.copy(alpha = 0.14f),
                            contentColor = secColor
                        )
                    }
                }
            }

            // Delay pill / test button
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !isTesting, onClick = onTestDelay)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isTesting -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    profile.lastDelayMs != null -> {
                        val delayColor = when {
                            profile.lastDelayMs <= 0 -> Color(0xFFC62828)
                            profile.lastDelayMs < 500 -> Color(0xFF2E7D32)
                            profile.lastDelayMs < 1200 -> Color(0xFFF57C00)
                            else -> Color(0xFFD84315)
                        }
                        MiniPill(
                            text = if (profile.lastDelayMs > 0) "${profile.lastDelayMs} ms" else "ERR",
                            containerColor = delayColor.copy(alpha = 0.14f),
                            contentColor = delayColor
                        )
                    }
                    else -> Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = stringResource(R.string.servers_test_one),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.servers_test_one)) },
                        leadingIcon = { Icon(Icons.Rounded.Speed, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onTestDelay()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.servers_show_qr)) },
                        leadingIcon = { Icon(Icons.Rounded.QrCode2, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onShowQr()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.servers_copy_link)) },
                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onCopy()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.servers_rename_title)) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_clear), color = Color(0xFFD32F2F)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = Color(0xFFD32F2F))
                        },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SubscriptionCard(
    sub: SubscriptionEntity,
    isUpdating: Boolean,
    settings: AppSettings,
    onUpdate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = sub.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.subs_nodes_count, sub.nodeCount) +
                            if (sub.lastUpdatedAt > 0L) {
                                " · ${DateDisplay.formatDateTime(sub.lastUpdatedAt, settings.language, settings.calendarType, includeSeconds = false)}"
                            } else {
                                " · ${stringResource(R.string.subs_never_updated)}"
                            },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onUpdate, enabled = !isUpdating, modifier = Modifier.size(36.dp)) {
                    if (isUpdating) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.subs_update_one), modifier = Modifier.size(20.dp))
                    }
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = Color(0xFFD32F2F), modifier = Modifier.size(18.dp))
                }
            }

            if (sub.totalBytes > 0L) {
                val used = (sub.uploadBytes + sub.downloadBytes).coerceAtLeast(0L)
                val progress = (used.toFloat() / sub.totalBytes.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${Formatters.formatBytes(used)} / ${Formatters.formatBytes(sub.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (sub.expireAtMs > 0L) {
                        Text(
                            text = stringResource(
                                R.string.subs_expires,
                                DateDisplay.formatDate(sub.expireAtMs, settings.language, settings.calendarType)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (sub.expireAtMs > 0L) {
                Text(
                    text = stringResource(
                        R.string.subs_expires,
                        DateDisplay.formatDate(sub.expireAtMs, settings.language, settings.calendarType)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!sub.lastError.isNullOrBlank()) {
                Text(
                    text = sub.lastError,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFC62828),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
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
private fun RenameProfileDialog(
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.servers_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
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
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name.trim()) }
            ) {
                Text(stringResource(R.string.action_done))
            }
        }
    )
}
