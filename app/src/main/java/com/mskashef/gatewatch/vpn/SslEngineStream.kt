package com.mskashef.gatewatch.vpn

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult
import javax.net.ssl.SSLHandshakeException

/**
 * Standard Android-compatible SSLEngine stream wrapper.
 * Allows performing a server-side TLS handshake over a BufferedInputStream whose
 * ClientHello bytes were already peeked/reset, without relying on OpenJDK-only
 * SSLSocketFactory.createSocket(Socket, InputStream, Boolean).
 */
class SslEngineStream(
    private val rawIn: InputStream,
    private val rawOut: OutputStream,
    private val engine: SSLEngine
) {
    private val writeLock = Any()
    private val session get() = engine.session

    private var netInBuf: ByteBuffer = ByteBuffer.allocate(maxOf(session.packetBufferSize, 32768))
    private var netOutBuf: ByteBuffer = ByteBuffer.allocate(maxOf(session.packetBufferSize, 32768))
    private var appInBuf: ByteBuffer = ByteBuffer.allocate(maxOf(session.applicationBufferSize, 32768)).apply { flip() }
    private val emptyBuf: ByteBuffer = ByteBuffer.allocate(0)

    fun doHandshake() {
        engine.beginHandshake()
        var hs = engine.handshakeStatus
        while (hs != SSLEngineResult.HandshakeStatus.FINISHED &&
            hs != SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING
        ) {
            when (hs) {
                SSLEngineResult.HandshakeStatus.NEED_UNWRAP -> {
                    appInBuf.compact()
                    val res = engine.unwrap(netInBuf, appInBuf)
                    appInBuf.flip()
                    when (res.status) {
                        SSLEngineResult.Status.OK -> {
                            hs = res.handshakeStatus
                        }
                        SSLEngineResult.Status.BUFFER_UNDERFLOW -> {
                            if (!readMoreNetBytes()) {
                                throw SSLHandshakeException("Peer closed connection during TLS handshake")
                            }
                            hs = engine.handshakeStatus
                        }
                        SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                            appInBuf = grow(appInBuf, maxOf(session.applicationBufferSize, appInBuf.capacity() * 2), readable = true)
                            hs = engine.handshakeStatus
                        }
                        SSLEngineResult.Status.CLOSED -> {
                            throw SSLHandshakeException("TLS engine closed during handshake")
                        }
                        else -> hs = engine.handshakeStatus
                    }
                }
                SSLEngineResult.HandshakeStatus.NEED_WRAP -> {
                    synchronized(writeLock) {
                        netOutBuf.clear()
                        val res = engine.wrap(emptyBuf, netOutBuf)
                        when (res.status) {
                            SSLEngineResult.Status.OK -> {
                                netOutBuf.flip()
                                writeAllNetBytes(netOutBuf)
                                hs = res.handshakeStatus
                            }
                            SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                                netOutBuf = ByteBuffer.allocate(maxOf(session.packetBufferSize, netOutBuf.capacity() * 2))
                                hs = engine.handshakeStatus
                            }
                            SSLEngineResult.Status.CLOSED -> {
                                netOutBuf.flip()
                                writeAllNetBytes(netOutBuf)
                                throw SSLHandshakeException("TLS engine closed while wrapping handshake")
                            }
                            else -> hs = res.handshakeStatus
                        }
                    }
                }
                SSLEngineResult.HandshakeStatus.NEED_TASK -> {
                    while (true) {
                        val task = engine.delegatedTask ?: break
                        task.run()
                    }
                    hs = engine.handshakeStatus
                }
                else -> {
                    hs = engine.handshakeStatus
                }
            }
        }
    }

    val inputStream: InputStream = object : InputStream() {
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) == 1) one[0].toInt() and 0xFF else -1
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (true) {
                if (appInBuf.hasRemaining()) {
                    val toCopy = minOf(len, appInBuf.remaining())
                    appInBuf.get(b, off, toCopy)
                    return toCopy
                }
                appInBuf.clear()
                val res = engine.unwrap(netInBuf, appInBuf)
                appInBuf.flip()
                when (res.status) {
                    SSLEngineResult.Status.OK -> {
                        if (appInBuf.hasRemaining()) {
                            val toCopy = minOf(len, appInBuf.remaining())
                            appInBuf.get(b, off, toCopy)
                            return toCopy
                        }
                    }
                    SSLEngineResult.Status.BUFFER_UNDERFLOW -> {
                        if (!readMoreNetBytes()) return -1
                    }
                    SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                        appInBuf = ByteBuffer.allocate(maxOf(session.applicationBufferSize, appInBuf.capacity() * 2)).apply { flip() }
                    }
                    SSLEngineResult.Status.CLOSED -> return -1
                    else -> return -1
                }
            }
        }

        override fun close() {
            closeQuietly()
        }
    }

    val outputStream: OutputStream = object : OutputStream() {
        override fun write(b: Int) {
            write(byteArrayOf(b.toByte()), 0, 1)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (len <= 0) return
            val src = ByteBuffer.wrap(b, off, len)
            synchronized(writeLock) {
                while (src.hasRemaining()) {
                    netOutBuf.clear()
                    val res = engine.wrap(src, netOutBuf)
                    when (res.status) {
                        SSLEngineResult.Status.OK -> {
                            netOutBuf.flip()
                            writeAllNetBytes(netOutBuf)
                        }
                        SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                            netOutBuf = ByteBuffer.allocate(maxOf(session.packetBufferSize, netOutBuf.capacity() * 2))
                        }
                        SSLEngineResult.Status.CLOSED -> throw IOException("TLS stream closed")
                        else -> throw IOException("Unexpected TLS wrap status: ${res.status}")
                    }
                }
            }
        }

        override fun flush() {
            synchronized(writeLock) { rawOut.flush() }
        }

        override fun close() {
            closeQuietly()
        }
    }

    fun primeWithPeekedBytes() {
        // netInBuf starts empty in write mode; prepare it as readable with 0 bytes
        netInBuf.flip()
    }

    private fun readMoreNetBytes(): Boolean {
        netInBuf.compact()
        if (!netInBuf.hasRemaining()) {
            val grown = ByteBuffer.allocate(netInBuf.capacity() * 2)
            netInBuf.flip()
            grown.put(netInBuf)
            netInBuf = grown
        }
        val tmp = ByteArray(minOf(netInBuf.remaining(), 16384))
        val n = rawIn.read(tmp)
        if (n <= 0) {
            netInBuf.flip()
            return false
        }
        netInBuf.put(tmp, 0, n)
        netInBuf.flip()
        return true
    }

    private fun writeAllNetBytes(buf: ByteBuffer) {
        if (!buf.hasRemaining()) return
        val bytes = ByteArray(buf.remaining())
        buf.get(bytes)
        rawOut.write(bytes)
        rawOut.flush()
    }

    private fun grow(old: ByteBuffer, newCap: Int, readable: Boolean): ByteBuffer {
        val next = ByteBuffer.allocate(newCap)
        if (readable) {
            next.put(old)
            next.flip()
        } else {
            old.flip()
            next.put(old)
        }
        return next
    }

    fun closeQuietly() {
        runCatching {
            synchronized(writeLock) {
                engine.closeOutbound()
                netOutBuf.clear()
                engine.wrap(emptyBuf, netOutBuf)
                netOutBuf.flip()
                writeAllNetBytes(netOutBuf)
            }
        }
    }
}
