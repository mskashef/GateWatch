package com.mskashef.gatewatch.proxy

import android.content.Context
import android.util.Log
import go.Seq
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import libv2ray.Libv2ray

/**
 * Measures real end-to-end outbound proxy delay through Xray-core's `measureOutboundDelay`
 * without interrupting the active VPN session.
 */
object DelayTester {
    private const val TAG = "DelayTester"
    const val DEFAULT_TEST_URL = "https://www.gstatic.com/generate_204"

    @Volatile
    private var initialized = false

    private fun ensureEnv(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            runCatching {
                Seq.setContext(context.applicationContext)
                Libv2ray.initCoreEnv(context.applicationContext.filesDir.absolutePath, "")
            }
            initialized = true
        }
    }

    /**
     * Returns positive RTT in milliseconds, or -1 on error/timeout.
     */
    suspend fun measureRealDelay(
        context: Context,
        rawConfig: String,
        testUrl: String = DEFAULT_TEST_URL
    ): Int = withContext(Dispatchers.IO) {
        ensureEnv(context)
        val configJson = XrayConfigBuilder.build(
            rawConfig = rawConfig,
            socksPort = 0 // no inbound listener needed for measureOutboundDelay
        ).getOrElse {
            Log.w(TAG, "Cannot build config for delay test: ${it.message}")
            return@withContext -1
        }
        runCatching {
            val ms = Libv2ray.measureOutboundDelay(configJson, testUrl)
            if (ms > 0L) ms.toInt() else -1
        }.getOrElse { err ->
            Log.d(TAG, "Delay test failed: ${err.message}")
            -1
        }
    }
}
