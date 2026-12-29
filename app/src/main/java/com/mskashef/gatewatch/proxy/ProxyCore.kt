package com.mskashef.gatewatch.proxy

/**
 * Abstraction for an embedded proxy core (currently Xray-core via libv2ray.aar;
 * designed so sing-box/libbox or other cores can plug in later without touching UI/VPN).
 */
interface ProxyCore {
    val isRunning: Boolean
    val localSocksPort: Int

    fun start(configJson: String, socksPort: Int): Result<Unit>
    fun stop()
}
