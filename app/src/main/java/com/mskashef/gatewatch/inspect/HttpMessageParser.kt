package com.mskashef.gatewatch.inspect

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream

data class HttpParsedMessage(
    val startLine: String,
    val methodOrVersion: String,
    val pathOrCode: String,
    val headers: List<Pair<String, String>>,
    val rawHeaderBytes: ByteArray,
    val rawBodyBytes: ByteArray,
    val contentType: String?,
    val contentEncoding: String?,
    val totalWireBytes: Long,
    val bodyPreview: String
) {
    fun headerValue(name: String): String? =
        headers.firstOrNull { it.first.equals(name, ignoreCase = true) }?.second

    fun formatHeaders(maskSensitive: Boolean): String = headers.joinToString("\n") { (k, v) ->
        if (maskSensitive && SENSITIVE_HEADERS.contains(k.lowercase())) {
            "$k: •••• [masked]"
        } else {
            "$k: $v"
        }
    }

    companion object {
        private val SENSITIVE_HEADERS = setOf(
            "authorization",
            "proxy-authorization",
            "cookie",
            "set-cookie",
            "x-auth-token",
            "x-api-key"
        )
    }
}

/**
 * Streaming HTTP/1.x message reader that forwards exact wire bytes untouched while
 * extracting metadata and a bounded UTF-8 text preview (including gzip decoding).
 */
object HttpMessageParser {
    private const val MAX_HEADER_BYTES = 64 * 1024
    private const val MAX_PREVIEW_BYTES = 32 * 1024
    private const val MAX_FORWARD_CAPTURE_BYTES = 128 * 1024

    fun readAndForwardRequest(
        input: BufferedInputStream,
        upstreamOut: OutputStream
    ): HttpParsedMessage? = readAndForward(input, upstreamOut, isResponse = false)

    fun readAndForwardResponse(
        input: BufferedInputStream,
        clientOut: OutputStream,
        requestMethod: String
    ): HttpParsedMessage? = readAndForward(input, clientOut, isResponse = true, requestMethod = requestMethod)

    private fun readAndForward(
        input: BufferedInputStream,
        forwardOut: OutputStream,
        isResponse: Boolean,
        requestMethod: String = ""
    ): HttpParsedMessage? {
        val headerBuf = readHeaderBlock(input) ?: return null
        forwardOut.write(headerBuf)
        forwardOut.flush()

        val headerText = String(headerBuf, Charsets.ISO_8859_1)
        val lines = headerText.split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        val startLine = lines[0]
        val parts = startLine.split(' ', limit = 3)
        if (parts.size < 2) return null

        val headers = mutableListOf<Pair<String, String>>()
        var contentLength: Long? = null
        var isChunked = false
        var contentType: String? = null
        var contentEncoding: String? = null

        for (i in 1 until lines.size) {
            val line = lines[i]
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val name = line.substring(0, colon).trim()
            val value = line.substring(colon + 1).trim()
            headers.add(name to value)
            when {
                name.equals("Content-Length", ignoreCase = true) ->
                    contentLength = value.toLongOrNull()
                name.equals("Transfer-Encoding", ignoreCase = true) &&
                    value.contains("chunked", ignoreCase = true) ->
                    isChunked = true
                name.equals("Content-Type", ignoreCase = true) ->
                    contentType = value
                name.equals("Content-Encoding", ignoreCase = true) ->
                    contentEncoding = value
            }
        }

        val statusCode = if (isResponse) parts[1].toIntOrNull() ?: 0 else 0
        val noBody = isResponse && (
            requestMethod.equals("HEAD", ignoreCase = true) ||
                statusCode in 100..199 ||
                statusCode == 204 ||
                statusCode == 304
            )

        val captureOut = ByteArrayOutputStream()
        var bodyBytesForwarded = 0L

        if (!noBody) {
            if (isChunked) {
                bodyBytesForwarded = forwardChunkedBody(input, forwardOut, captureOut)
            } else if (contentLength != null && contentLength > 0L) {
                bodyBytesForwarded = forwardFixedBody(input, forwardOut, contentLength, captureOut)
            }
        }

        // Note: forwardChunkedBody already writes unchunked payload bytes into captureOut.
        val rawBody = captureOut.toByteArray()
        val preview = decodeBodyPreview(rawBody, contentType, contentEncoding)

        return HttpParsedMessage(
            startLine = startLine,
            methodOrVersion = parts[0],
            pathOrCode = parts[1],
            headers = headers,
            rawHeaderBytes = headerBuf,
            rawBodyBytes = rawBody,
            contentType = contentType,
            contentEncoding = contentEncoding,
            totalWireBytes = headerBuf.size + bodyBytesForwarded,
            bodyPreview = preview
        )
    }

    private fun readHeaderBlock(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        var state = 0 // matching \r\n\r\n
        while (out.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            out.write(b)
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) return out.toByteArray() else if (b == '\r'.code) 1 else 0
                else -> 0
            }
        }
        return null
    }

    private fun forwardFixedBody(
        input: InputStream,
        forwardOut: OutputStream,
        length: Long,
        captureOut: ByteArrayOutputStream
    ): Long {
        val buf = ByteArray(8192)
        var remaining = length
        var total = 0L
        while (remaining > 0L) {
            val toRead = minOf(buf.size.toLong(), remaining).toInt()
            val n = input.read(buf, 0, toRead)
            if (n <= 0) break
            forwardOut.write(buf, 0, n)
            if (captureOut.size() < MAX_FORWARD_CAPTURE_BYTES) {
                val keep = minOf(n, MAX_FORWARD_CAPTURE_BYTES - captureOut.size())
                captureOut.write(buf, 0, keep)
            }
            remaining -= n
            total += n
        }
        forwardOut.flush()
        return total
    }

    private fun forwardChunkedBody(
        input: InputStream,
        forwardOut: OutputStream,
        captureOut: ByteArrayOutputStream
    ): Long {
        var total = 0L
        val buf = ByteArray(8192)

        while (true) {
            val sizeLineBytes = readCrlfLine(input) ?: break
            forwardOut.write(sizeLineBytes)
            total += sizeLineBytes.size

            val sizeLine = String(sizeLineBytes, Charsets.ISO_8859_1).trim()
            val hex = sizeLine.substringBefore(';').trim()
            val chunkSize = hex.toIntOrNull(16) ?: break

            if (chunkSize == 0) {
                // Forward trailing headers up to empty CRLF
                while (true) {
                    val trailer = readCrlfLine(input) ?: break
                    forwardOut.write(trailer)
                    total += trailer.size
                    if (trailer.contentEquals(CRLF)) break
                }
                break
            }

            var remaining = chunkSize
            while (remaining > 0) {
                val n = input.read(buf, 0, minOf(buf.size, remaining))
                if (n <= 0) break
                forwardOut.write(buf, 0, n)
                if (captureOut.size() < MAX_FORWARD_CAPTURE_BYTES) {
                    val keep = minOf(n, MAX_FORWARD_CAPTURE_BYTES - captureOut.size())
                    captureOut.write(buf, 0, keep)
                }
                remaining -= n
                total += n
            }

            // Forward chunk terminating CRLF
            val endLine = readCrlfLine(input) ?: break
            forwardOut.write(endLine)
            total += endLine.size
        }
        forwardOut.flush()
        return total
    }

    private fun readCrlfLine(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        var prev = -1
        while (out.size() < 4096) {
            val b = input.read()
            if (b == -1) return if (out.size() > 0) out.toByteArray() else null
            out.write(b)
            if (prev == '\r'.code && b == '\n'.code) return out.toByteArray()
            prev = b
        }
        return out.toByteArray()
    }

    private fun decodeBodyPreview(
        rawBody: ByteArray,
        contentType: String?,
        contentEncoding: String?
    ): String {
        if (rawBody.isEmpty()) return ""
        val isText = isLikelyText(contentType)
        if (!isText) {
            return "[binary ${rawBody.size} bytes · ${contentType ?: "unknown"}]"
        }

        val decoded = when {
            contentEncoding?.contains("gzip", ignoreCase = true) == true -> {
                runCatching {
                    GZIPInputStream(ByteArrayInputStream(rawBody)).use { gz ->
                        readBoundedStream(gz, MAX_PREVIEW_BYTES)
                    }
                }.getOrElse {
                    return "[gzip data ${rawBody.size} bytes]"
                }
            }
            contentEncoding?.contains("deflate", ignoreCase = true) == true -> {
                runCatching {
                    InflaterInputStream(ByteArrayInputStream(rawBody)).use { inf ->
                        readBoundedStream(inf, MAX_PREVIEW_BYTES)
                    }
                }.getOrElse {
                    return "[deflate data ${rawBody.size} bytes]"
                }
            }
            contentEncoding?.contains("br", ignoreCase = true) == true -> {
                return "[brotli compressed ${rawBody.size} bytes]"
            }
            else -> {
                if (rawBody.size > MAX_PREVIEW_BYTES) rawBody.copyOf(MAX_PREVIEW_BYTES) else rawBody
            }
        }

        return String(decoded, Charsets.UTF_8)
            .let { if (rawBody.size > MAX_PREVIEW_BYTES) "$it\n… [truncated]" else it }
    }

    private fun readBoundedStream(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (out.size() < maxBytes) {
            val n = input.read(buf, 0, minOf(buf.size, maxBytes - out.size()))
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun isLikelyText(contentType: String?): Boolean {
        if (contentType == null) return false
        val ct = contentType.lowercase()
        return ct.startsWith("text/") ||
            ct.contains("json") ||
            ct.contains("xml") ||
            ct.contains("javascript") ||
            ct.contains("x-www-form-urlencoded") ||
            ct.contains("graphql") ||
            ct.contains("html")
    }

    private val CRLF = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte())
}
