package com.mskashef.gatewatch.vpn

interface NativeTunnelCallbacks {
    fun protectSocket(fd: Int): Boolean

    fun onConnectionOpen(
        flowId: Long,
        ipVersion: Int,
        protocol: Int,
        srcIp: String,
        srcPort: Int,
        dstIp: String,
        dstPort: Int,
        startedAtMs: Long
    ): Int

    companion object {
        const val ACTION_NORMAL = 0
        const val ACTION_INSPECT_PROXY = 1
        const val ACTION_DROP_QUIC = 2
    }

    fun onConnectionUpdate(
        flowId: Long,
        status: Int,
        txBytes: Long,
        rxBytes: Long,
        txPackets: Long,
        rxPackets: Long,
        lastSeenAtMs: Long
    )

    fun onConnectionClose(
        flowId: Long,
        status: Int,
        errorCode: Int,
        txBytes: Long,
        rxBytes: Long,
        txPackets: Long,
        rxPackets: Long,
        lastSeenAtMs: Long
    )

    /**
     * @return true if non-DNS domain probing for this flow can stop.
     */
    fun onPayload(
        flowId: Long,
        protocol: Int,
        dstPort: Int,
        outbound: Boolean,
        isDns: Boolean,
        payload: ByteArray,
        timestampMs: Long
    ): Boolean
}

interface TunnelEngine {
    fun run(tunFd: Int, mtu: Int, mitmPort: Int = 0, callbacks: NativeTunnelCallbacks): Int
    fun stop()
}
