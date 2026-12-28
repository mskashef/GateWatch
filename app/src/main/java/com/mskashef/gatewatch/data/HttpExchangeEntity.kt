package com.mskashef.gatewatch.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object InspectionStatus {
    const val DECRYPTED = "DECRYPTED"
    const val PLAINTEXT_HTTP = "PLAINTEXT_HTTP"
    const val TLS_REJECTED = "TLS_REJECTED"
    const val UPSTREAM_ERROR = "UPSTREAM_ERROR"
}

@Entity(
    tableName = "http_exchanges",
    indices = [
        Index("timestamp"),
        Index("host"),
        Index("uid"),
        Index("status")
    ]
)
data class HttpExchangeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uid: Int,
    val packageName: String?,
    val appName: String,
    val scheme: String, // "https" or "http"
    val host: String,
    val port: Int,
    val method: String, // "GET", "POST", "TLS", etc.
    val path: String,
    val responseCode: Int,
    val contentType: String?,
    val requestHeaders: String,
    val requestBody: String,
    val responseHeaders: String,
    val responseBody: String,
    val requestSize: Long,
    val responseSize: Long,
    val inspectionStatus: String,
    val status: String, // e.g., reason message if TLS_REJECTED
    val durationMs: Long,
    val timestamp: Long
)
