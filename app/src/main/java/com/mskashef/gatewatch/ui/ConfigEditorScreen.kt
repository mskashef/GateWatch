package com.mskashef.gatewatch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.data.VpnProfileEntity
import com.mskashef.gatewatch.proxy.XrayBuildOptions
import com.mskashef.gatewatch.proxy.XrayConfigBuilder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigEditorScreen(
    profile: VpnProfileEntity,
    buildOptions: XrayBuildOptions,
    socksPort: Int,
    onSave: (VpnProfileEntity, String) -> Unit,
    onBack: () -> Unit
) {
    val initialJson = remember(profile.id, profile.rawConfig) {
        if (profile.rawConfig.trim().startsWith("{")) {
            XrayConfigBuilder.validateAndFormatJson(profile.rawConfig).getOrDefault(profile.rawConfig)
        } else {
            XrayConfigBuilder.build(
                rawConfig = profile.rawConfig,
                socksPort = socksPort,
                options = buildOptions
            ).getOrDefault(profile.rawConfig)
        }
    }

    var jsonText by remember(profile.id) { mutableStateOf(initialJson) }
    var statusMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = profile.name,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            val res = XrayConfigBuilder.validateAndFormatJson(jsonText)
                            res.fold(
                                onSuccess = { formatted ->
                                    jsonText = formatted
                                    statusMessage = true to "OK"
                                    onSave(profile, formatted)
                                },
                                onFailure = { err ->
                                    statusMessage = false to (err.message ?: "Invalid JSON")
                                }
                            )
                        }
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                        Text(stringResource(R.string.editor_save), fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val res = XrayConfigBuilder.validateAndFormatJson(jsonText)
                        res.fold(
                            onSuccess = { formatted ->
                                jsonText = formatted
                                statusMessage = true to "JSON valid"
                            },
                            onFailure = { err ->
                                statusMessage = false to (err.message ?: "Invalid JSON")
                            }
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                    Text(stringResource(R.string.editor_validate_format))
                }
            }

            val st = statusMessage
            if (st != null) {
                Text(
                    text = if (st.first) stringResource(R.string.editor_valid_ok) else st.second,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (st.first) Color(0xFF10B981) else Color(0xFFEF4444)
                )
            }

            OutlinedTextField(
                value = jsonText,
                onValueChange = {
                    jsonText = it
                    statusMessage = null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                ),
                shape = RoundedCornerShape(14.dp)
            )
        }
    }
}
