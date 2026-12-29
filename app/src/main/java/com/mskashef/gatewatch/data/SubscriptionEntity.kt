package com.mskashef.gatewatch.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "subscriptions",
    indices = [
        Index(value = ["addedAt"]),
        Index(value = ["sortOrder"])
    ]
)
data class SubscriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val userAgent: String = "",
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireAtMs: Long = 0L,
    val lastUpdatedAt: Long = 0L,
    val updateIntervalHours: Int = 0,
    val webPageUrl: String? = null,
    val supportUrl: String? = null,
    val announce: String? = null,
    val nodeCount: Int = 0,
    val lastError: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val sortOrder: Int = 0
)
