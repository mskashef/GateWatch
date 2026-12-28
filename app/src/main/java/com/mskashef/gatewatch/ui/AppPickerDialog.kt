package com.mskashef.gatewatch.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.ui.components.AppIconImage
import com.mskashef.gatewatch.vpn.InstalledAppItem
import com.mskashef.gatewatch.vpn.UidResolver

/**
 * Buffered app picker dialog: changes stay in local draft state until the user presses Done.
 * Pressing Cancel or dismissing discards all edits.
 */
@Composable
fun MultiAppPickerDialog(
    apps: List<InstalledAppItem>,
    isLoading: Boolean,
    selectedPackages: Set<String>,
    uidResolver: UidResolver,
    singleSelect: Boolean = false,
    titleOverride: String? = null,
    onConfirm: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var draftSelection by remember { mutableStateOf(selectedPackages) }
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }

    val filtered = remember(apps, query, showSystem, draftSelection) {
        val q = query.trim().lowercase()
        apps.filter { app ->
            if (!showSystem && app.isSystem && app.packageName !in draftSelection) return@filter false
            if (q.isEmpty()) return@filter true
            app.appName.lowercase().contains(q) || app.packageName.lowercase().contains(q)
        }.sortedWith(
            compareByDescending<InstalledAppItem> { it.packageName in selectedPackages }
                .thenBy { it.isSystem }
                .thenBy { it.appName.lowercase() }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                titleOverride ?: stringResource(R.string.picker_multi_title, draftSelection.size),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = { Text(stringResource(R.string.picker_search_hint)) }
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.clickable { showSystem = !showSystem },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = showSystem, onCheckedChange = { showSystem = it })
                        Text(
                            text = stringResource(R.string.picker_show_system),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (draftSelection.isNotEmpty()) {
                        TextButton(onClick = { draftSelection = emptySet() }) {
                            Text(
                                text = stringResource(R.string.action_clear),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                // Fixed height prevents the dialog from collapsing into a tiny sliver while loading
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                ) {
                    when {
                        isLoading && apps.isEmpty() -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = stringResource(R.string.picker_loading_apps),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        filtered.isEmpty() -> {
                            Text(
                                text = stringResource(R.string.empty_filtered),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                items(filtered, key = { it.packageName }) { item ->
                                    val isSelected = item.packageName in draftSelection
                                    val toggleAction = {
                                        draftSelection = if (singleSelect) {
                                            if (isSelected) emptySet() else setOf(item.packageName)
                                        } else {
                                            val next = draftSelection.toMutableSet()
                                            if (!next.add(item.packageName)) next.remove(item.packageName)
                                            next
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(onClick = toggleAction)
                                            .padding(vertical = 6.dp, horizontal = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (singleSelect) {
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = toggleAction
                                            )
                                        } else {
                                            Checkbox(
                                                checked = isSelected,
                                                onCheckedChange = { toggleAction() }
                                            )
                                        }
                                        AppIconImage(
                                            packageName = item.packageName,
                                            uidResolver = uidResolver,
                                            size = 34.dp
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.appName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = item.packageName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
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
            TextButton(
                onClick = {
                    onConfirm(draftSelection)
                    onDismiss()
                }
            ) {
                Text(stringResource(R.string.action_done), fontWeight = FontWeight.Bold)
            }
        }
    )
}
