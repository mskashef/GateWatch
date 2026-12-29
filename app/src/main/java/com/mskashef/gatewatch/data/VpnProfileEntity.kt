package com.mskashef.gatewatch.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object ProfileProtocol {
    const val VLESS = "VLESS"
    const val VMESS = "VMESS"
    const val TROJAN = "TROJAN"
    const val SHADOWSOCKS = "SS"
    const val RAW_JSON = "JSON"
}

@Entity(
    tableName = "vpn_profiles",
    indices = [
        Index(value = ["addedAt"]),
        Index(value = ["sortOrder"])
    ]
)
data class VpnProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val protocol: String,
    val address: String,
    val port: Int,
    val transport: String = "tcp",
    val security: String = "none",
    val rawConfig: String,
    val subscriptionId: Long? = null,
    val lastDelayMs: Int? = null,
    val totalTxBytes: Long = 0L,
    val totalRxBytes: Long = 0L,
    val lastConnectedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val sortOrder: Int = 0
)
