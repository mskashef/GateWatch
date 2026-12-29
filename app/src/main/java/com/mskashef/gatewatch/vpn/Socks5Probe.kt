package com.mskashef.gatewatch.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

sealed interface Socks5ProbeResult {
    data object OkNoAuth : Socks5ProbeResult
    data object OkAuthAccepted : Socks5ProbeResult
    data object AuthRequired : Socks5ProbeResult
    data object AuthFailed : Socks5ProbeResult
    data class NotSocks5(val firstByte: Int) : Socks5ProbeResult
    data class Failed(val reason: String) : Socks5ProbeResult
}

/**
 * Lightweight 100% local SOCKS5 greeting check against the configured proxy endpoint.
 * Never makes external network requests.
 */
object Socks5Probe {
    suspend fun test(
        host: String,
        port: Int,
        username: String = "",
        password: String = "",
        timeoutMs: Int = 1800
    ): Socks5ProbeResult = withContext(Dispatchers.IO) {
        val targetHost = host.trim().ifEmpty { "127.0.0.1" }
        val socket = Socket()
        try {
            socket.soTimeout = timeoutMs
            socket.connect(InetSocketAddress(targetHost, port), timeoutMs)
            val out = socket.getOutputStream()
            val inp = socket.getInputStream()

            val useAuth = username.isNotBlank()
            out.write(
                if (useAuth) byteArrayOf(0x05, 0x02, 0x00, 0x02)
                else byteArrayOf(0x05, 0x01, 0x00)
            )
            out.flush()

            val ver = inp.read()
            if (ver < 0) return@withContext Socks5ProbeResult.Failed("Connection closed by proxy")
            if (ver != 0x05) return@withContext Socks5ProbeResult.NotSocks5(ver)

            val method = inp.read()
            when (method) {
                0x00 -> Socks5ProbeResult.OkNoAuth
                0x02 -> {
                    if (!useAuth) {
                        Socks5ProbeResult.AuthRequired
                    } else {
                        val uBytes = username.toByteArray(Charsets.UTF_8)
                        val pBytes = password.toByteArray(Charsets.UTF_8)
                        if (uBytes.size > 255 || pBytes.size > 255) {
                            return@withContext Socks5ProbeResult.AuthFailed
                        }
                        val authReq = ByteArray(3 + uBytes.size + pBytes.size)
                        authReq[0] = 0x01
                        authReq[1] = uBytes.size.toByte()
                        System.arraycopy(uBytes, 0, authReq, 2, uBytes.size)
                        authReq[2 + uBytes.size] = pBytes.size.toByte()
                        System.arraycopy(pBytes, 0, authReq, 3 + uBytes.size, pBytes.size)
                        out.write(authReq)
                        out.flush()

                        val authVer = inp.read()
                        val authStatus = inp.read()
                        if (authVer == 0x01 && authStatus == 0x00) {
                            Socks5ProbeResult.OkAuthAccepted
                        } else {
                            Socks5ProbeResult.AuthFailed
                        }
                    }
                }
                0xFF -> Socks5ProbeResult.AuthFailed
                else -> Socks5ProbeResult.NotSocks5(ver)
            }
        } catch (e: SocketTimeoutException) {
            Socks5ProbeResult.Failed("Timed out (${timeoutMs}ms)")
        } catch (e: IOException) {
            Socks5ProbeResult.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            runCatching { socket.close() }
        }
    }
}
