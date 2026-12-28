package com.mskashef.gatewatch.inspect

import java.net.InetAddress

data class DnsMessage(
    val transactionId: Int,
    val isResponse: Boolean,
    val rcode: Int,
    val queryDomain: String?,
    val queryType: Int,
    val resolvedIps: List<String>
)

/**
 * Pure-Kotlin RFC 1035 DNS packet parser supporting UDP and TCP (2-byte length-prefixed) payloads.
 * Handles DNS name compression pointers safely with jump limits to prevent loops.
 */
object DnsParser {
    private const val HEADER_LEN = 12
    private const val TYPE_A = 1
    private const val TYPE_AAAA = 28
    private const val MAX_COMPRESSION_JUMPS = 16

    fun parse(payload: ByteArray, isTcp: Boolean = false): DnsMessage? {
        val offset = if (isTcp) {
            if (payload.size < 2 + HEADER_LEN) return null
            val msgLen = readU16(payload, 0)
            if (msgLen < HEADER_LEN || msgLen > payload.size - 2) return null
            2
        } else {
            if (payload.size < HEADER_LEN) return null
            0
        }

        val end = payload.size
        val txId = readU16(payload, offset)
        val flags = readU16(payload, offset + 2)
        val isResponse = (flags and 0x8000) != 0
        val rcode = flags and 0x000F
        val qdCount = readU16(payload, offset + 4)
        val anCount = readU16(payload, offset + 6)

        if (qdCount > 64 || anCount > 128) return null

        var pos = offset + HEADER_LEN
        var firstDomain: String? = null
        var firstQType = 0

        for (i in 0 until qdCount) {
            val nameResult = readName(payload, offset, end, pos) ?: return null
            pos = nameResult.nextPos
            if (pos + 4 > end) return null
            val qType = readU16(payload, pos)
            pos += 4 // qType + qClass
            if (i == 0) {
                firstDomain = nameResult.name.lowercase().trimEnd('.').ifEmpty { null }
                firstQType = qType
            }
        }

        val ips = mutableListOf<String>()
        if (isResponse && anCount > 0) {
            for (i in 0 until anCount) {
                if (pos >= end) break
                val nameResult = readName(payload, offset, end, pos) ?: break
                pos = nameResult.nextPos
                if (pos + 10 > end) break
                val rType = readU16(payload, pos)
                val rdLen = readU16(payload, pos + 8)
                pos += 10
                if (pos + rdLen > end) break

                when {
                    rType == TYPE_A && rdLen == 4 -> {
                        val addrBytes = payload.copyOfRange(pos, pos + 4)
                        runCatching { InetAddress.getByAddress(addrBytes).hostAddress }
                            ?.getOrNull()
                            ?.let { ips.add(it) }
                    }
                    rType == TYPE_AAAA && rdLen == 16 -> {
                        val addrBytes = payload.copyOfRange(pos, pos + 16)
                        runCatching { InetAddress.getByAddress(addrBytes).hostAddress }
                            ?.getOrNull()
                            ?.let { ips.add(it) }
                    }
                }
                pos += rdLen
            }
        }

        if (firstDomain == null && ips.isEmpty()) return null
        return DnsMessage(
            transactionId = txId,
            isResponse = isResponse,
            rcode = rcode,
            queryDomain = firstDomain,
            queryType = firstQType,
            resolvedIps = ips
        )
    }

    private data class NameResult(val name: String, val nextPos: Int)

    private fun readName(buf: ByteArray, msgStart: Int, end: Int, startPos: Int): NameResult? {
        val sb = StringBuilder()
        var pos = startPos
        var nextPos = -1
        var jumped = false
        var jumps = 0

        while (pos < end) {
            val len = buf[pos].toInt() and 0xFF
            if (len == 0) {
                if (!jumped) nextPos = pos + 1
                return NameResult(sb.toString(), if (nextPos >= 0) nextPos else pos + 1)
            }
            if ((len and 0xC0) == 0xC0) {
                if (pos + 1 >= end) return null
                val ptr = ((len and 0x3F) shl 8) or (buf[pos + 1].toInt() and 0xFF)
                val target = msgStart + ptr
                if (target < msgStart || target >= end) return null
                if (!jumped) {
                    nextPos = pos + 2
                    jumped = true
                }
                jumps++
                if (jumps > MAX_COMPRESSION_JUMPS) return null
                pos = target
            } else {
                if ((len and 0xC0) != 0) return null // reserved label type
                pos += 1
                if (pos + len > end) return null
                if (sb.isNotEmpty()) sb.append('.')
                for (i in 0 until len) {
                    val ch = (buf[pos + i].toInt() and 0xFF).toChar()
                    if (ch in ' '..'~') {
                        sb.append(ch)
                    } else {
                        return null
                    }
                }
                pos += len
                if (!jumped) nextPos = pos
            }
        }
        return null
    }

    private fun readU16(buf: ByteArray, pos: Int): Int =
        ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)
}
