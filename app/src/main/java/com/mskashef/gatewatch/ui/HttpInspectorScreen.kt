package com.mskashef.gatewatch.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import com.mskashef.gatewatch.data.HttpExchangeEntity
import com.mskashef.gatewatch.data.InspectionStatus
import com.mskashef.gatewatch.ui.components.MiniPill

@Composable
fun HttpInspectorScreen(
    exchanges: List<HttpExchangeEntity>,
    settings: AppSettings,
    onSelectExchange: (HttpExchangeEntity) -> Unit
) {
    if (exchanges.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.http_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(exchanges, key = { it.id }) { ex ->
            HttpExchangeRow(
                exchange = ex,
                settings = settings,
                onClick = { onSelectExchange(ex) }
            )
        }
        item { Spacer(modifier = Modifier.height(10.dp)) }
    }
}

@Composable
private fun HttpExchangeRow(
    exchange: HttpExchangeEntity,
    settings: AppSettings,
    onClick: () -> Unit
) {
    val methodColor = when (exchange.method.uppercase()) {
        "GET" -> Color(0xFF1E88E5)
        "POST" -> Color(0xFF43A047)
        "PUT", "PATCH" -> Color(0xFFF57C00)
        "DELETE" -> Color(0xFFE53935)
        else -> Color(0xFF8E24AA)
    }

    val statusColor = when (exchange.inspectionStatus) {
        InspectionStatus.DECRYPTED -> Color(0xFF00897B)
        InspectionStatus.PLAINTEXT_HTTP -> Color(0xFF1E88E5)
        InspectionStatus.TLS_REJECTED -> Color(0xFFE53935)
        else -> Color(0xFFF57C00)
    }

    val timeLabel = DateDisplay.formatTime(
        epochMs = exchange.timestamp,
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniPill(
                    text = exchange.method,
                    containerColor = methodColor.copy(alpha = 0.14f),
                    contentColor = methodColor
                )
                Spacer(modifier = Modifier.width(6.dp))
                MiniPill(
                    text = exchange.inspectionStatus,
                    containerColor = statusColor.copy(alpha = 0.14f),
                    contentColor = statusColor
                )
                if (exchange.responseCode > 0) {
                    Spacer(modifier = Modifier.width(6.dp))
                    val codeColor = when {
                        exchange.responseCode in 200..299 -> Color(0xFF2E7D32)
                        exchange.responseCode in 300..399 -> Color(0xFF1565C0)
                        else -> Color(0xFFC62828)
                    }
                    MiniPill(
                        text = exchange.responseCode.toString(),
                        containerColor = codeColor.copy(alpha = 0.14f),
                        contentColor = codeColor
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = "${exchange.scheme}://${exchange.host}${exchange.path}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (exchange.inspectionStatus == InspectionStatus.TLS_REJECTED) {
                        stringResource(R.string.http_rejected_hint)
                    } else {
                        "${exchange.appName} · ${exchange.contentType ?: exchange.status}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (exchange.inspectionStatus == InspectionStatus.TLS_REJECTED) {
                        Color(0xFFC62828)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (exchange.responseSize > 0L || exchange.requestSize > 0L) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = Formatters.formatBytes(exchange.requestSize + exchange.responseSize),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
