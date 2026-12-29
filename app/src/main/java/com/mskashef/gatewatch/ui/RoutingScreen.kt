package com.mskashef.gatewatch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import com.mskashef.gatewatch.ui.components.SectionCard
import com.mskashef.gatewatch.ui.components.SectionRowDivider
import com.mskashef.gatewatch.ui.components.SettingActionRow
import com.mskashef.gatewatch.ui.components.SettingSwitchRow

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RoutingScreen(
    settings: AppSettings,
    onToggleBypassLan: (Boolean) -> Unit,
    onToggleBypassIran: (Boolean) -> Unit,
    onOpenDirectAppsPicker: () -> Unit,
    onAddRule: (String, String) -> Unit,
    onRemoveRule: (String, String) -> Unit,
    onSaveDns: (String, String, Boolean) -> Unit,
    onToggleFragment: (Boolean) -> Unit,
    onToggleMux: (Boolean) -> Unit,
    onToggleAllowInsecure: (Boolean) -> Unit,
    onToggleAllowLan: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    var showDnsDialog by remember { mutableStateOf(false) }
    var activeRuleTab by remember { mutableStateOf("direct") }
    var ruleInput by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.routing_title), fontWeight = FontWeight.Bold) },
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
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionCard(title = stringResource(R.string.routing_section_bypass)) {
                SettingSwitchRow(
                    icon = Icons.Rounded.Lan,
                    badgeColor = Color(0xFF00897B),
                    title = stringResource(R.string.routing_bypass_lan),
                    subtitle = stringResource(R.string.routing_bypass_lan_desc),
                    checked = settings.bypassLan,
                    onCheckedChange = onToggleBypassLan
                )
                SectionRowDivider()
                SettingSwitchRow(
                    icon = Icons.Rounded.Public,
                    badgeColor = Color(0xFF1E88E5),
                    title = stringResource(R.string.routing_bypass_iran),
                    subtitle = stringResource(R.string.routing_bypass_iran_desc),
                    checked = settings.bypassIran,
                    onCheckedChange = onToggleBypassIran
                )
                SectionRowDivider()
                SettingActionRow(
                    icon = Icons.Rounded.Apps,
                    badgeColor = Color(0xFF5C6BC0),
                    title = stringResource(R.string.routing_direct_apps_title, settings.directPackages.size),
                    subtitle = stringResource(R.string.routing_direct_apps_desc),
                    showChevron = true,
                    onClick = onOpenDirectAppsPicker
                )
            }

            // Custom rules card: Direct / Proxy / Block
            SectionCard(title = stringResource(R.string.routing_section_custom)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val tabs = listOf(
                            "direct" to R.string.routing_rule_direct,
                            "proxy" to R.string.routing_rule_proxy,
                            "block" to R.string.routing_rule_block
                        )
                        tabs.forEachIndexed { idx, (key, res) ->
                            SegmentedButton(
                                selected = activeRuleTab == key,
                                onClick = { activeRuleTab = key },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3)
                            ) {
                                Text(stringResource(res), maxLines = 1)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = ruleInput,
                            onValueChange = { ruleInput = it },
                            placeholder = { Text(stringResource(R.string.routing_rule_hint)) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            enabled = ruleInput.isNotBlank(),
                            onClick = {
                                onAddRule(activeRuleTab, ruleInput)
                                ruleInput = ""
                            }
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }

                    val activeRules = when (activeRuleTab) {
                        "direct" -> settings.customDirectRules
                        "proxy" -> settings.customProxyRules
                        else -> settings.customBlockRules
                    }
                    if (activeRules.isEmpty()) {
                        Text(
                            text = stringResource(R.string.routing_rules_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            activeRules.sorted().forEach { rule ->
                                InputChip(
                                    selected = true,
                                    onClick = { onRemoveRule(activeRuleTab, rule) },
                                    label = { Text(rule, maxLines = 1) },
                                    trailingIcon = {
                                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                )
                            }
                        }
                    }
                }
            }

            SectionCard(title = stringResource(R.string.routing_section_dns)) {
                SettingActionRow(
                    icon = Icons.Rounded.Dns,
                    badgeColor = Color(0xFF00ACC1),
                    title = stringResource(R.string.routing_dns_config),
                    subtitle = "${settings.remoteDns} · ${settings.domesticDns}" +
                        if (settings.fakeDnsEnabled) " · FakeDNS" else "",
                    showChevron = true,
                    onClick = { showDnsDialog = true }
                )
            }

            SectionCard(title = stringResource(R.string.routing_section_tuning)) {
                SettingSwitchRow(
                    icon = Icons.AutoMirrored.Rounded.AltRoute,
                    badgeColor = Color(0xFF8E24AA),
                    title = stringResource(R.string.routing_fragment_title),
                    subtitle = stringResource(R.string.routing_fragment_desc),
                    checked = settings.fragmentEnabled,
                    onCheckedChange = onToggleFragment
                )
                SectionRowDivider()
                SettingSwitchRow(
                    icon = Icons.Rounded.Speed,
                    badgeColor = Color(0xFFF57C00),
                    title = stringResource(R.string.routing_mux_title),
                    subtitle = stringResource(R.string.routing_mux_desc),
                    checked = settings.muxEnabled,
                    onCheckedChange = onToggleMux
                )
                SectionRowDivider()
                SettingSwitchRow(
                    icon = Icons.Rounded.Security,
                    badgeColor = Color(0xFFD32F2F),
                    title = stringResource(R.string.routing_allow_insecure_title),
                    subtitle = stringResource(R.string.routing_allow_insecure_desc),
                    checked = settings.allowInsecureGlobal,
                    onCheckedChange = onToggleAllowInsecure
                )
                SectionRowDivider()
                SettingSwitchRow(
                    icon = Icons.Rounded.Lan,
                    badgeColor = Color(0xFF00ACC1),
                    title = stringResource(R.string.routing_allow_lan_title),
                    subtitle = stringResource(R.string.routing_allow_lan_desc, settings.builtinSocksPort),
                    checked = settings.allowLanEnabled,
                    onCheckedChange = onToggleAllowLan
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(
                        text = stringResource(R.string.routing_apply_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    if (showDnsDialog) {
        DnsConfigDialog(
            remoteDns = settings.remoteDns,
            domesticDns = settings.domesticDns,
            fakeDns = settings.fakeDnsEnabled,
            onSave = { remote, domestic, fake ->
                onSaveDns(remote, domestic, fake)
                showDnsDialog = false
            },
            onDismiss = { showDnsDialog = false }
        )
    }
}

@Composable
private fun DnsConfigDialog(
    remoteDns: String,
    domesticDns: String,
    fakeDns: Boolean,
    onSave: (String, String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var remote by remember { mutableStateOf(remoteDns) }
    var domestic by remember { mutableStateOf(domesticDns) }
    var fake by remember { mutableStateOf(fakeDns) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.routing_dns_config)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = remote,
                    onValueChange = { remote = it },
                    label = { Text(stringResource(R.string.routing_dns_remote)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = domestic,
                    onValueChange = { domestic = it },
                    label = { Text(stringResource(R.string.routing_dns_domestic)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(stringResource(R.string.routing_dns_fake))
                    Switch(checked = fake, onCheckedChange = { fake = it })
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        confirmButton = {
            TextButton(onClick = { onSave(remote, domestic, fake) }) { Text(stringResource(R.string.action_done)) }
        }
    )
}
