package com.mskashef.gatewatch.inspect

/**
 * Extracts the Host header from plaintext HTTP/1.x requests.
 */
object HttpHostParser {
    private val HTTP_METHODS = arrayOf(
        "GET ", "POST ", "HEAD ", "PUT ", "DELETE ", "OPTIONS ", "PATCH ", "CONNECT "
    )

    fun extractHost(payload: ByteArray): String? {
        if (payload.size < 16) return null
        val text = String(payload, 0, payload.size.coerceAtMost(2048), Charsets.ISO_8859_1)
        if (HTTP_METHODS.none { text.startsWith(it) }) return null

        val lines = text.split("\r\n", "\n")
        for (i in 1 until lines.size) {
            val line = lines[i]
            if (line.isEmpty()) break
            if (line.startsWith("Host:", ignoreCase = true)) {
                val raw = line.substring(5).trim()
                if (raw.isEmpty()) return null
                // Strip optional :port suffix (while preserving bracketed IPv6)
                val host = if (raw.startsWith("[")) {
                    raw.substringBefore("]") + "]"
                } else {
                    raw.substringBefore(":")
                }.lowercase()
                return host.ifEmpty { null }
            }
        }
        return null
    }
}
