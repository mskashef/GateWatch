package com.mskashef.gatewatch.vpn

/**
 * JNI wrapper over libgatewatch_vpn.so (zdtun LGPL-3.0).
 */
class ZdtunEngine : TunnelEngine {
    private external fun nativeRun(
        tunFd: Int,
        mtu: Int,
        proxyHost: String?,
        proxyPort: Int,
        isUpstreamProxy: Boolean,
        proxyUser: String?,
        proxyPass: String?,
        callbacks: NativeTunnelCallbacks
    ): Int

    private external fun nativeStop()

    override fun run(
        tunFd: Int,
        mtu: Int,
        proxyHost: String?,
        proxyPort: Int,
        isUpstreamProxy: Boolean,
        proxyUser: String?,
        proxyPass: String?,
        callbacks: NativeTunnelCallbacks
    ): Int {
        return nativeRun(tunFd, mtu, proxyHost, proxyPort, isUpstreamProxy, proxyUser, proxyPass, callbacks)
    }

    override fun stop() {
        nativeStop()
    }

    companion object {
        init {
            System.loadLibrary("gatewatch_vpn")
        }
    }
}
