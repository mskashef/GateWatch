package com.mskashef.gatewatch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Http
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.core.DateDisplay
import com.mskashef.gatewatch.core.Formatters
import com.mskashef.gatewatch.data.AppSettings
import com.mskashef.gatewatch.data.HttpExchangeEntity
import com.mskashef.gatewatch.ui.components.SectionCard
import com.mskashef.gatewatch.ui.components.SectionRowDivider
import com.mskashef.gatewatch.ui.components.SettingInfoRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HttpExchangeDetailScreen(
    exchange: HttpExchangeEntity,
    settings: AppSettings,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.http_detail_title), fontWeight = FontWeight.Bold) },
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
            SectionCard(title = stringResource(R.string.http_detail_summary)) {
                SettingInfoRow(
                    icon = Icons.Rounded.Http,
                    badgeColor = Color(0xFF1E88E5),
                    label = stringResource(R.string.http_detail_method),
                    value = exchange.method
                )
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.Lock,
                    badgeColor = Color(0xFF00897B),
                    label = stringResource(R.string.http_detail_mode),
                    value = exchange.inspectionStatus
                )
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.Info,
                    badgeColor = Color(0xFFF57C00),
                    label = stringResource(R.string.detail_status),
                    value = if (exchange.responseCode > 0) "${exchange.responseCode} (${exchange.durationMs}ms)" else exchange.status
                )
                SectionRowDivider()
                SettingInfoRow(
                    icon = Icons.Rounded.Schedule,
                    badgeColor = Color(0xFF8E24AA),
                    label = stringResource(R.string.detail_started),
                    value = DateDisplay.formatDateTime(exchange.timestamp, settings.language, settings.calendarType)
                )
            }

            SectionCard(title = "URL") {
                SelectionContainer {
                    Text(
                        text = "${exchange.scheme}://${exchange.host}:${exchange.port}${exchange.path}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
            }

            if (exchange.requestHeaders.isNotBlank()) {
                CodeSection(
                    title = "${stringResource(R.string.http_detail_req_headers)} (${Formatters.formatBytes(exchange.requestSize)})",
                    content = exchange.requestHeaders
                )
            }
            if (exchange.requestBody.isNotBlank()) {
                CodeSection(
                    title = stringResource(R.string.http_detail_req_body),
                    content = exchange.requestBody
                )
            }
            if (exchange.responseHeaders.isNotBlank()) {
                CodeSection(
                    title = "${stringResource(R.string.http_detail_resp_headers)} (${Formatters.formatBytes(exchange.responseSize)})",
                    content = exchange.responseHeaders
                )
            }
            if (exchange.responseBody.isNotBlank()) {
                CodeSection(
                    title = stringResource(R.string.http_detail_resp_body),
                    content = exchange.responseBody
                )
            }
        }
    }
}

@Composable
private fun CodeSection(title: String, content: String) {
    SectionCard(title = title) {
        SelectionContainer {
            Text(
                text = content,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 10.dp)
            )
        }
    }
}
