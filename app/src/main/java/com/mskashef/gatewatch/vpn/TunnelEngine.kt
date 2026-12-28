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
     * @return PAYLOAD_CONTINUE (0), PAYLOAD_DONE (1), or PAYLOAD_BLOCK (2) to close the flow.
     */
    fun onPayload(
        flowId: Long,
        protocol: Int,
        dstPort: Int,
        outbound: Boolean,
        isDns: Boolean,
        payload: ByteArray,
        timestampMs: Long
    ): Int

    companion object {
        const val ACTION_NORMAL = 0
        const val ACTION_INSPECT_PROXY = 1
        const val ACTION_DROP = 2

        const val PAYLOAD_CONTINUE = 0
        const val PAYLOAD_DONE = 1
        const val PAYLOAD_BLOCK = 2
    }
}

interface TunnelEngine {
    fun run(
        tunFd: Int,
        mtu: Int,
        proxyHost: String? = null,
        proxyPort: Int = 0,
        isUpstreamProxy: Boolean = false,
        proxyUser: String? = null,
        proxyPass: String? = null,
        callbacks: NativeTunnelCallbacks
    ): Int

    fun stop()
}
