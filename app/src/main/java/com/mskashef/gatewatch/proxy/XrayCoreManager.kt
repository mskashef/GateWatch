package com.mskashef.gatewatch.proxy

import android.content.Context
import android.util.Log
import go.Seq
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Manages the embedded Xray-core instance (2dust/AndroidLibXrayLite libv2ray.aar)
 * running inside GateWatch's own UID so outbound traffic automatically bypasses tun0
 * and works natively with Android Always-on VPN + Block connections without VPN.
 */
class XrayCoreManager(private val appContext: Context) : ProxyCore {
    @Volatile
    private var controller: CoreController? = null

    @Volatile
    private var activePort: Int = 0

    override val isRunning: Boolean
        get() = runCatching { controller?.isRunning == true }.getOrDefault(false)

    override val localSocksPort: Int
        get() = activePort

    @Synchronized
    private fun ensureInitialized() {
        if (envInitialized) return
        runCatching {
            Seq.setContext(appContext.applicationContext)
            val assetsDir = appContext.filesDir.absolutePath
            Libv2ray.initCoreEnv(assetsDir, "")
            val ver = runCatching { Libv2ray.checkVersionX() }.getOrDefault("unknown")
            Log.i(TAG, "Initialized Xray-core environment: $ver")
        }.onFailure { err ->
            Log.e(TAG, "Failed to initialize Xray-core env", err)
        }
        envInitialized = true
    }

    @Synchronized
    override fun start(configJson: String, socksPort: Int): Result<Unit> = runCatching {
        stop()
        ensureInitialized()

        val callback = object : CoreCallbackHandler {
            override fun startup(): Long {
                Log.i(TAG, "Xray-core started on 127.0.0.1:$socksPort")
                return 0L
            }

            override fun shutdown(): Long {
                Log.i(TAG, "Xray-core shut down")
                return 0L
            }

            override fun onEmitStatus(code: Long, message: String?): Long {
                if (!message.isNullOrBlank()) {
                    Log.d(TAG, "Xray status[$code]: $message")
                }
                return 0L
            }
        }

        val core = Libv2ray.newCoreController(callback)
        // tunFd = 0 because GateWatch's zdtun owns Android tun0 and forwards to this local SOCKS5 port.
        core.startLoop(configJson, 0)
        controller = core
        activePort = socksPort

        // Briefly wait until the local SOCKS5 inbound is accepting connections
        val ready = waitForPort("127.0.0.1", socksPort, maxWaitMs = 2000L)
        if (!ready) {
            Log.w(TAG, "Local Xray SOCKS5 port $socksPort did not respond within 2s")
        }
    }.onFailure { err ->
        Log.e(TAG, "Failed to start Xray-core", err)
        runCatching { controller?.stopLoop() }
        controller = null
        activePort = 0
    }

    @Synchronized
    override fun stop() {
        val core = controller
        controller = null
        activePort = 0
        if (core != null) {
            runCatching {
                if (core.isRunning) {
                    core.stopLoop()
                }
            }.onFailure { err ->
                Log.w(TAG, "Error stopping Xray-core", err)
            }
        }
    }

    private fun waitForPort(host: String, port: Int, maxWaitMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + maxWaitMs
        while (System.currentTimeMillis() < deadline) {
            val sock = Socket()
            try {
                sock.connect(InetSocketAddress(host, port), 150)
                return true
            } catch (_: Throwable) {
                Thread.sleep(50L)
            } finally {
                runCatching { sock.close() }
            }
        }
        return false
    }

    companion object {
        private const val TAG = "XrayCoreManager"
        @Volatile
        private var envInitialized = false
    }
}
