package com.mskashef.gatewatch.vpn

import android.util.Log
import com.mskashef.gatewatch.data.GateWatchDao
import com.mskashef.gatewatch.data.HttpExchangeEntity
import com.mskashef.gatewatch.data.InspectionStatus
import com.mskashef.gatewatch.inspect.HttpMessageParser
import com.mskashef.gatewatch.inspect.LocalCaManager
import com.mskashef.gatewatch.inspect.TlsSniParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Loopback-only (127.0.0.1) SOCKS5 proxy used strictly during opt-in, temporary
 * per-app TLS/HTTP inspection while ALL other apps flow untouched through zdtun.
 *
 * Security guarantees:
 * - Binds only to 127.0.0.1 on an ephemeral port (unreachable from LAN/Internet).
 * - Always verifies upstream server TLS certificates with standard system trust store.
 * - Never bypasses Android certificate pinning or user CA restrictions.
 * - Clearly records TLS_REJECTED when a selected app rejects GateWatch's local CA.
 */
class LocalInspectionProxy(
    private val dao: GateWatchDao,
    private val caManager: LocalCaManager,
    private val protectSocket: (Socket) -> Boolean,
    private val maskSensitiveHeaders: Boolean
) {
    private data class PendingOwner(
        val uid: Int,
        val packageName: String?,
        val appName: String,
        val domainHint: String?,
        val createdAtMs: Long
    )

    private val running = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool()
    private val dbScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingOwners = ConcurrentHashMap<String, ConcurrentLinkedDeque<PendingOwner>>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    var listeningPort: Int = 0
        private set

    fun registerPendingFlow(
        dstIp: String,
        dstPort: Int,
        uid: Int,
        packageName: String?,
        appName: String,
        domainHint: String? = null
    ) {
        val key = "$dstIp:$dstPort"
        val queue = pendingOwners.getOrPut(key) { ConcurrentLinkedDeque() }
        queue.addLast(PendingOwner(uid, packageName, appName, domainHint, System.currentTimeMillis()))
        // Trim stale entries older than 15 seconds
        val cutoff = System.currentTimeMillis() - 15_000L
        while (queue.peekFirst()?.createdAtMs?.let { it < cutoff } == true) {
            queue.pollFirst()
        }
    }

    private fun consumeOwner(dstHost: String, dstPort: Int): PendingOwner {
        val queue = pendingOwners["$dstHost:$dstPort"]
        return queue?.pollFirst() ?: PendingOwner(-1, null, "Inspected App", null, System.currentTimeMillis())
    }

    fun start(): Int {
        if (!running.compareAndSet(false, true)) return listeningPort
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 64)
        serverSocket = ss
        listeningPort = ss.localPort
        Log.i(TAG, "LocalInspectionProxy listening on 127.0.0.1:$listeningPort")

        executor.execute {
            while (running.get()) {
                val client = runCatching { ss.accept() }.getOrNull() ?: break
                executor.execute { handleClient(client) }
            }
        }
        return listeningPort
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        executor.shutdownNow()
        dbScope.cancel()
        Log.i(TAG, "LocalInspectionProxy stopped")
    }

    private fun handleClient(client: Socket) {
        var upstream: Socket? = null
        try {
            client.soTimeout = 30_000
            val target = performSocks5Handshake(client) ?: return
            val (dstHost, dstPort) = target
            val owner = consumeOwner(dstHost, dstPort)

            // Bind to ephemeral local port first so Android allocates the native FD before protect()
            val rawUpstream = Socket().apply {
                bind(null)
            }
            if (!protectSocket(rawUpstream)) {
                Log.w(TAG, "protect(upstream) returned false for $dstHost:$dstPort")
            }
            rawUpstream.connect(InetSocketAddress(dstHost, dstPort), 12_000)
            rawUpstream.soTimeout = 30_000
            upstream = rawUpstream

            val clientIn = BufferedInputStream(client.getInputStream(), 16384)
            clientIn.mark(8192)
            val peekBuf = ByteArray(4096)
            val peekLen = clientIn.read(peekBuf)
            if (peekLen <= 0) return
            val firstBytes = peekBuf.copyOf(peekLen)
            clientIn.reset()

            val isTls = peekLen >= 5 &&
                (firstBytes[0].toInt() and 0xFF) == 0x16 &&
                (firstBytes[1].toInt() and 0xFF) == 0x03

            if (isTls) {
                val sni = TlsSniParser.extractSni(firstBytes) ?: owner.domainHint ?: dstHost
                handleTlsMitm(client, clientIn, rawUpstream, owner, sni, dstHost, dstPort)
            } else if (looksLikeHttp(firstBytes)) {
                handleHttpLoop(
                    clientIn = clientIn,
                    clientOut = client.getOutputStream(),
                    upstreamIn = BufferedInputStream(rawUpstream.getInputStream(), 16384),
                    upstreamOut = rawUpstream.getOutputStream(),
                    owner = owner,
                    scheme = "http",
                    host = dstHost,
                    port = dstPort,
                    inspectionStatus = InspectionStatus.PLAINTEXT_HTTP
                )
            } else {
                // Non-TLS, non-HTTP TCP stream: transparent passthrough
                relayBidirectional(clientIn, client.getOutputStream(), rawUpstream.getInputStream(), rawUpstream.getOutputStream())
            }
        } catch (t: Throwable) {
            Log.d(TAG, "Client session ended: ${t.message}")
        } finally {
            runCatching { upstream?.close() }
            runCatching { client.close() }
        }
    }

    private fun handleTlsMitm(
        client: Socket,
        clientIn: BufferedInputStream,
        rawUpstream: Socket,
        owner: PendingOwner,
        sni: String,
        dstIp: String,
        dstPort: Int
    ) {
        val startedAt = System.currentTimeMillis()
        // 1. Complete verified upstream TLS handshake first (NEVER disable cert verification)
        val upstreamSsl = try {
            val sf = SSLSocketFactory.getDefault() as SSLSocketFactory
            (sf.createSocket(rawUpstream, sni, dstPort, true) as SSLSocket).apply {
                soTimeout = 30_000
                sslParameters = sslParameters.apply {
                    endpointIdentificationAlgorithm = "HTTPS"
                    applicationProtocols = arrayOf("http/1.1")
                }
                startHandshake()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Upstream TLS failed for $sni ($dstIp:$dstPort): ${e.message}")
            recordEvent(
                owner = owner,
                scheme = "https",
                host = sni,
                port = dstPort,
                method = "TLS",
                path = "/",
                responseCode = 0,
                inspectionStatus = InspectionStatus.UPSTREAM_ERROR,
                status = "Upstream TLS failed: ${e.message ?: e.javaClass.simpleName}",
                startedAt = startedAt
            )
            return
        }

        // 2. Accept client TLS with GateWatch local CA leaf cert via SSLEngine (ALPN http/1.1)
        val clientSslStream = try {
            val serverCtx = caManager.getServerSslContext(sni)
            val engine = serverCtx.createSSLEngine().apply {
                useClientMode = false
                sslParameters = sslParameters.apply {
                    applicationProtocols = arrayOf("http/1.1")
                }
            }
            SslEngineStream(clientIn, client.getOutputStream(), engine).also {
                it.primeWithPeekedBytes()
                it.doHandshake()
            }
        } catch (e: SSLHandshakeException) {
            recordEvent(
                owner = owner,
                scheme = "https",
                host = sni,
                port = dstPort,
                method = "TLS",
                path = "($dstIp:$dstPort)",
                responseCode = 0,
                inspectionStatus = InspectionStatus.TLS_REJECTED,
                status = "Client rejected local CA (Android 7+ default trust or certificate pinning): ${e.message}",
                startedAt = startedAt
            )
            runCatching { upstreamSsl.close() }
            return
        } catch (e: Exception) {
            recordEvent(
                owner = owner,
                scheme = "https",
                host = sni,
                port = dstPort,
                method = "TLS",
                path = "($dstIp:$dstPort)",
                responseCode = 0,
                inspectionStatus = InspectionStatus.TLS_REJECTED,
                status = "Client TLS handshake error: ${e.message ?: e.javaClass.simpleName}",
                startedAt = startedAt
            )
            runCatching { upstreamSsl.close() }
            return
        }

        try {
            val decClientIn = BufferedInputStream(clientSslStream.inputStream, 16384)
            val decUpstreamIn = BufferedInputStream(upstreamSsl.inputStream, 16384)
            handleHttpLoop(
                clientIn = decClientIn,
                clientOut = clientSslStream.outputStream,
                upstreamIn = decUpstreamIn,
                upstreamOut = upstreamSsl.outputStream,
                owner = owner,
                scheme = "https",
                host = sni,
                port = dstPort,
                inspectionStatus = InspectionStatus.DECRYPTED
            )
        } finally {
            clientSslStream.closeQuietly()
            runCatching { upstreamSsl.close() }
        }
    }

    private fun handleHttpLoop(
        clientIn: BufferedInputStream,
        clientOut: OutputStream,
        upstreamIn: BufferedInputStream,
        upstreamOut: OutputStream,
        owner: PendingOwner,
        scheme: String,
        host: String,
        port: Int,
        inspectionStatus: String
    ) {
        for (i in 0 until 64) { // support HTTP/1.1 keep-alive up to 64 requests per socket
            val reqStart = System.currentTimeMillis()
            val req = runCatching { HttpMessageParser.readAndForwardRequest(clientIn, upstreamOut) }
                .getOrNull() ?: break
            val reqHost = req.headerValue("Host")?.substringBefore(':')?.takeIf { it.isNotBlank() } ?: host
            val resp = runCatching {
                HttpMessageParser.readAndForwardResponse(upstreamIn, clientOut, req.methodOrVersion)
            }.getOrNull()

            val duration = (System.currentTimeMillis() - reqStart).coerceAtLeast(0L)
            val respCode = resp?.pathOrCode?.toIntOrNull() ?: 0

            recordEvent(
                owner = owner,
                scheme = scheme,
                host = reqHost,
                port = port,
                method = req.methodOrVersion.take(16),
                path = req.pathOrCode.take(1024),
                responseCode = respCode,
                contentType = resp?.contentType,
                reqHeaders = req.formatHeaders(maskSensitiveHeaders),
                reqBody = req.bodyPreview,
                respHeaders = resp?.formatHeaders(maskSensitiveHeaders) ?: "",
                respBody = resp?.bodyPreview ?: "",
                reqSize = req.totalWireBytes,
                respSize = resp?.totalWireBytes ?: 0L,
                inspectionStatus = inspectionStatus,
                status = resp?.startLine ?: "No response",
                durationMs = duration,
                startedAt = reqStart
            )

            val connHdr = resp?.headerValue("Connection") ?: req.headerValue("Connection")
            if (connHdr?.contains("close", ignoreCase = true) == true || resp == null) {
                break
            }
        }
    }

    private fun performSocks5Handshake(client: Socket): Pair<String, Int>? {
        val din = DataInputStream(client.getInputStream())
        val out = client.getOutputStream()

        // Greeting: VER, NMETHODS, METHODS...
        val ver = din.readUnsignedByte()
        if (ver != 0x05) return null
        val nMethods = din.readUnsignedByte()
        val methods = ByteArray(nMethods)
        din.readFully(methods)
        // Reply: no auth required (0x00)
        out.write(byteArrayOf(0x05, 0x00))
        out.flush()

        // Request: VER, CMD, RSV, ATYP, DST.ADDR, DST.PORT
        val rVer = din.readUnsignedByte()
        val cmd = din.readUnsignedByte()
        din.readUnsignedByte() // RSV
        val atyp = din.readUnsignedByte()
        if (rVer != 0x05 || cmd != 0x01) {
            out.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            out.flush()
            return null
        }

        val dstHost = when (atyp) {
            0x01 -> {
                val ip = ByteArray(4)
                din.readFully(ip)
                InetAddress.getByAddress(ip).hostAddress ?: return null
            }
            0x03 -> {
                val len = din.readUnsignedByte()
                val domain = ByteArray(len)
                din.readFully(domain)
                String(domain, Charsets.US_ASCII)
            }
            0x04 -> {
                val ip6 = ByteArray(16)
                din.readFully(ip6)
                InetAddress.getByAddress(ip6).hostAddress ?: return null
            }
            else -> return null
        }
        val dstPort = din.readUnsignedShort()

        // Reply: success (0x00)
        out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
        out.flush()
        return dstHost to dstPort
    }

    private fun looksLikeHttp(bytes: ByteArray): Boolean {
        val text = String(bytes, 0, minOf(bytes.size, 16), Charsets.ISO_8859_1)
        return HTTP_METHODS.any { text.startsWith(it) }
    }

    private fun relayBidirectional(
        clientIn: InputStream,
        clientOut: OutputStream,
        upstreamIn: InputStream,
        upstreamOut: OutputStream
    ) {
        val t1 = Thread { copyQuietly(clientIn, upstreamOut) }
        val t2 = Thread { copyQuietly(upstreamIn, clientOut) }
        t1.start()
        t2.start()
        t1.join()
        t2.join()
    }

    private fun copyQuietly(input: InputStream, output: OutputStream) {
        val buf = ByteArray(8192)
        runCatching {
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                output.write(buf, 0, n)
                output.flush()
            }
        }
    }

    private fun recordEvent(
        owner: PendingOwner,
        scheme: String,
        host: String,
        port: Int,
        method: String,
        path: String,
        responseCode: Int,
        inspectionStatus: String,
        status: String,
        startedAt: Long,
        contentType: String? = null,
        reqHeaders: String = "",
        reqBody: String = "",
        respHeaders: String = "",
        respBody: String = "",
        reqSize: Long = 0L,
        respSize: Long = 0L,
        durationMs: Long = 0L
    ) {
        dbScope.launch {
            runCatching {
                dao.insertHttpExchange(
                    HttpExchangeEntity(
                        uid = owner.uid,
                        packageName = owner.packageName,
                        appName = owner.appName,
                        scheme = scheme,
                        host = host,
                        port = port,
                        method = method,
                        path = path,
                        responseCode = responseCode,
                        contentType = contentType,
                        requestHeaders = reqHeaders,
                        requestBody = reqBody,
                        responseHeaders = respHeaders,
                        responseBody = respBody,
                        requestSize = reqSize,
                        responseSize = respSize,
                        inspectionStatus = inspectionStatus,
                        status = status,
                        durationMs = durationMs,
                        timestamp = startedAt
                    )
                )
            }.onFailure { Log.e(TAG, "Failed to insert HTTP exchange", it) }
        }
    }

    companion object {
        private const val TAG = "LocalInspectionProxy"
        private val HTTP_METHODS = arrayOf(
            "GET ", "POST ", "HEAD ", "PUT ", "DELETE ", "OPTIONS ", "PATCH "
        )
    }
}
