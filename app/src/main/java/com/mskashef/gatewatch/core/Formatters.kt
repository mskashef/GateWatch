package com.mskashef.gatewatch.core

import java.util.Locale

object Formatters {
    const val PROTO_ICMP = 1
    const val PROTO_TCP = 6
    const val PROTO_UDP = 17
    const val PROTO_ICMPV6 = 58

    fun protocolName(proto: Int): String = when (proto) {
        PROTO_TCP -> "TCP"
        PROTO_UDP -> "UDP"
        PROTO_ICMP -> "ICMP"
        PROTO_ICMPV6 -> "ICMPv6"
        else -> "IP/$proto"
    }

    fun serviceHint(proto: Int, port: Int): String? = when {
        port == 53 -> "DNS"
        port == 80 && proto == PROTO_TCP -> "HTTP"
        port == 443 && proto == PROTO_TCP -> "HTTPS/TLS"
        port == 443 && proto == PROTO_UDP -> "QUIC/HTTP3"
        port == 853 -> "DoT"
        port == 123 && proto == PROTO_UDP -> "NTP"
        port == 22 && proto == PROTO_TCP -> "SSH"
        port == 25 || port == 465 || port == 587 -> "SMTP"
        port == 993 || port == 143 -> "IMAP"
        port == 5228 || port == 5229 || port == 5230 -> "FCM/Push"
        else -> null
    }

    fun formatBytes(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L)
        return when {
            b < 1024L -> "$b B"
            b < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", b / 1024.0)
            b < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f MB", b / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", b / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun formatDuration(durationMs: Long): String {
        val totalSec = (durationMs.coerceAtLeast(0L)) / 1000L
        return when {
            durationMs < 1000L -> "${durationMs.coerceAtLeast(0L)} ms"
            totalSec < 60L -> "${totalSec}s"
            totalSec < 3600L -> "${totalSec / 60}m ${totalSec % 60}s"
            else -> "${totalSec / 3600}h ${(totalSec % 3600) / 60}m"
        }
    }

    fun connectionStatusLabel(status: Int): String = when (status) {
        0 -> "NEW"
        1 -> "CONNECTING"
        2 -> "CONNECTED"
        3 -> "CLOSED"
        4 -> "ERROR"
        5 -> "SOCKET_ERROR"
        6 -> "CLIENT_ERROR"
        7 -> "RESET"
        8 -> "UNREACHABLE"
        9 -> "SOCKS5_ERROR"
        99 -> "BLOCKED"
        else -> "UNKNOWN"
    }
}
