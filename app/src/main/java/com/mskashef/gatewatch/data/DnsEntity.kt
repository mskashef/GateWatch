package com.mskashef.gatewatch.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "dns_events",
    indices = [
        Index("timestamp"),
        Index("domain"),
        Index("uid")
    ]
)
data class DnsEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uid: Int,
    val packageName: String?,
    val appName: String,
    val domain: String,
    val queryType: Int,
    val resolvedIps: String,
    val rcode: Int,
    val isResponse: Boolean,
    val timestamp: Long
)
