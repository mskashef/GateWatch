package com.mskashef.gatewatch.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object DomainSource {
    const val UNKNOWN = "UNKNOWN"
    const val DNS = "DNS"
    const val TLS_SNI = "TLS_SNI"
    const val QUIC_SNI = "QUIC_SNI"
    const val HTTP_HOST = "HTTP_HOST"
}

object FlowStatus {
    const val BLOCKED = 99
}

@Entity(
    tableName = "connections",
    indices = [
        Index("startedAt"),
        Index("lastSeenAt"),
        Index("uid"),
        Index("packageName"),
        Index("domain"),
        Index("protocol")
    ]
)
data class FlowEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uid: Int,
    val packageName: String?,
    val appName: String,
    val protocol: Int,
    val ipVersion: Int,
    val srcIp: String,
    val srcPort: Int,
    val dstIp: String,
    val dstPort: Int,
    val domain: String?,
    val domainSource: String,
    val status: Int,
    val errorCode: Int,
    val txBytes: Long,
    val rxBytes: Long,
    val txPackets: Long,
    val rxPackets: Long,
    val startedAt: Long,
    val lastSeenAt: Long,
    val endedAt: Long?,
    val isSingleAppMode: Boolean,
    val isBlocked: Boolean = false
)
