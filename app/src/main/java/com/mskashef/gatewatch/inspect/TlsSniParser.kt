package com.mskashef.gatewatch.inspect

/**
 * Extracts the Server Name Indication (SNI) hostname from an unencrypted TLS ClientHello record.
 * Performs passive metadata parsing only — NO decryption, NO certificate manipulation, NO MITM.
 */
object TlsSniParser {
    private const val TLS_HANDSHAKE = 0x16
    private const val HANDSHAKE_CLIENT_HELLO = 0x01
    private const val EXT_SERVER_NAME = 0x0000
    private const val SNI_HOST_NAME = 0x00

    fun extractSni(payload: ByteArray): String? {
        if (payload.size < 5) return null
        val contentType = payload[0].toInt() and 0xFF
        if (contentType != TLS_HANDSHAKE) return null

        val major = payload[1].toInt() and 0xFF
        val minor = payload[2].toInt() and 0xFF
        if (major != 0x03 || minor > 0x04) return null

        val recordLen = readU16(payload, 3)
        val recordEnd = (5 + recordLen).coerceAtMost(payload.size)
        return parseClientHelloAt(payload, 5, recordEnd)
    }

    /**
     * Extracts SNI directly from a bare TLS Handshake ClientHello message (used by QUIC CRYPTO frames).
     */
    fun extractSniFromHandshakeMessage(handshake: ByteArray): String? {
        return parseClientHelloAt(handshake, 0, handshake.size)
    }

    private fun parseClientHelloAt(payload: ByteArray, start: Int, recordEnd: Int): String? {
        var pos = start
        if (pos + 4 > recordEnd) return null

        val handshakeType = payload[pos].toInt() and 0xFF
        if (handshakeType != HANDSHAKE_CLIENT_HELLO) return null
        pos += 4 // type (1) + length (3)

        // Legacy version (2) + Random (32)
        pos += 34
        if (pos >= recordEnd) return null

        // Session ID
        val sessionIdLen = payload[pos].toInt() and 0xFF
        pos += 1 + sessionIdLen
        if (pos + 2 > recordEnd) return null

        // Cipher suites
        val cipherSuitesLen = readU16(payload, pos)
        pos += 2 + cipherSuitesLen
        if (pos + 1 > recordEnd) return null

        // Compression methods
        val compressionLen = payload[pos].toInt() and 0xFF
        pos += 1 + compressionLen
        if (pos + 2 > recordEnd) return null

        // Extensions
        val extTotalLen = readU16(payload, pos)
        pos += 2
        val extEnd = (pos + extTotalLen).coerceAtMost(recordEnd)

        while (pos + 4 <= extEnd) {
            val extType = readU16(payload, pos)
            val extLen = readU16(payload, pos + 2)
            pos += 4
            if (pos + extLen > extEnd) return null

            if (extType == EXT_SERVER_NAME) {
                return parseServerNameExtension(payload, pos, pos + extLen)
            }
            pos += extLen
        }
        return null
    }

    private fun parseServerNameExtension(buf: ByteArray, start: Int, end: Int): String? {
        if (start + 2 > end) return null
        val listLen = readU16(buf, start)
        var pos = start + 2
        val listEnd = (pos + listLen).coerceAtMost(end)

        while (pos + 3 <= listEnd) {
            val nameType = buf[pos].toInt() and 0xFF
            val nameLen = readU16(buf, pos + 1)
            pos += 3
            if (pos + nameLen > listEnd) return null

            if (nameType == SNI_HOST_NAME && nameLen > 0 && nameLen <= 253) {
                val candidate = String(buf, pos, nameLen, Charsets.US_ASCII).trim().lowercase()
                if (isValidHostname(candidate)) return candidate
            }
            pos += nameLen
        }
        return null
    }

    internal fun isValidHostname(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        for (ch in host) {
            if (!(ch in 'a'..'z' || ch in '0'..'9' || ch == '.' || ch == '-' || ch == '_')) {
                return false
            }
        }
        return host.contains('.')
    }

    private fun readU16(buf: ByteArray, pos: Int): Int =
        ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)
}
