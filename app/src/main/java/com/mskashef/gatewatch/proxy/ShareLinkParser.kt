package com.mskashef.gatewatch.proxy

import com.mskashef.gatewatch.data.ProfileProtocol
import com.mskashef.gatewatch.data.VpnProfileEntity
import org.json.JSONObject
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64

data class ParsedProxyConfig(
    val name: String,
    val protocol: String,
    val address: String,
    val port: Int,
    val userIdOrPass: String = "",
    val method: String = "none",
    val alterId: Int = 0,
    val flow: String = "",
    val transport: String = "tcp",
    val headerType: String = "none",
    val host: String = "",
    val path: String = "",
    val serviceName: String = "",
    val authority: String = "",
    val security: String = "none",
    val sni: String = "",
    val fingerprint: String = "",
    val alpn: String = "",
    val publicKey: String = "",
    val shortId: String = "",
    val spiderX: String = "",
    val allowInsecure: Boolean = false,
    val rawConfig: String
) {
    fun toEntity(sortOrder: Int = 0): VpnProfileEntity = VpnProfileEntity(
        name = name.ifBlank { "$protocol $address:$port" },
        protocol = protocol,
        address = address,
        port = port,
        transport = transport.lowercase().ifBlank { "tcp" },
        security = security.lowercase().ifBlank { "none" },
        rawConfig = rawConfig.trim(),
        sortOrder = sortOrder
    )
}

/**
 * Pure Kotlin/JVM parser for V2Ray/Xray share links and raw JSON configs.
 * Supports: vless://, vmess://, trojan://, ss:// (SIP002 & legacy), and raw Xray JSON.
 */
object ShareLinkParser {
    fun parse(input: String): Result<ParsedProxyConfig> = runCatching {
        val raw = input.trim()
        require(raw.isNotEmpty()) { "Empty config" }
        when {
            raw.startsWith("vless://", ignoreCase = true) -> parseVlessOrTrojan(raw, isVless = true)
            raw.startsWith("trojan://", ignoreCase = true) -> parseVlessOrTrojan(raw, isVless = false)
            raw.startsWith("vmess://", ignoreCase = true) -> parseVmess(raw)
            raw.startsWith("ss://", ignoreCase = true) -> parseShadowsocks(raw)
            raw.startsWith("{") -> parseRawJson(raw)
            else -> error("Unsupported link format. Use vless://, vmess://, trojan://, ss://, or JSON.")
        }
    }

    /**
     * Parses one or more newline-separated share links (or a single raw JSON block).
     */
    fun parseBatch(input: String): List<ParsedProxyConfig> {
        val trimmed = input.trim()
        if (trimmed.startsWith("{")) {
            return parse(trimmed).getOrNull()?.let { listOf(it) } ?: emptyList()
        }
        return trimmed.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line -> parse(line).getOrNull() }
            .toList()
    }

    private fun parseVlessOrTrojan(raw: String, isVless: Boolean): ParsedProxyConfig {
        val schemeEnd = raw.indexOf("://")
        val body = raw.substring(schemeEnd + 3)
        val (withoutFrag, frag) = splitOnce(body, '#')
        val (authorityAndUser, queryStr) = splitOnce(withoutFrag, '?')
        val atIdx = authorityAndUser.lastIndexOf('@')
        require(atIdx > 0) { "Missing user/password before @" }

        val userInfo = urlDecode(authorityAndUser.substring(0, atIdx))
        val hostPort = authorityAndUser.substring(atIdx + 1).substringBefore('/')
        val (host, port) = parseHostPort(hostPort)
        val params = parseQuery(queryStr)

        val transport = normalizeTransport(params["type"] ?: params["net"] ?: "tcp")
        val defaultSec = if (isVless) "none" else "tls"
        val security = (params["security"] ?: defaultSec).lowercase().ifBlank { defaultSec }
        val remarks = urlDecode(frag).ifBlank { "$host:$port" }

        return ParsedProxyConfig(
            name = remarks,
            protocol = if (isVless) ProfileProtocol.VLESS else ProfileProtocol.TROJAN,
            address = host,
            port = port,
            userIdOrPass = userInfo,
            method = params["encryption"] ?: "none",
            flow = params["flow"] ?: "",
            transport = transport,
            headerType = params["headerType"] ?: "none",
            host = params["host"] ?: "",
            path = params["path"] ?: "",
            serviceName = params["serviceName"] ?: "",
            authority = params["authority"] ?: "",
            security = security,
            sni = params["sni"] ?: params["peer"] ?: "",
            fingerprint = params["fp"] ?: "",
            alpn = params["alpn"] ?: "",
            publicKey = params["pbk"] ?: "",
            shortId = params["sid"] ?: "",
            spiderX = params["spx"] ?: "",
            allowInsecure = params["allowInsecure"] == "1" || params["allowInsecure"].equals("true", true),
            rawConfig = raw
        )
    }

    private fun parseVmess(raw: String): ParsedProxyConfig {
        val b64 = raw.substringAfter("://").trim()
        val jsonText = decodeBase64Flexible(b64)
        val obj = JSONObject(jsonText)

        val addr = obj.optString("add").trim()
        val port = obj.optInt("port", 0).let { if (it == 0) obj.optString("port").toIntOrNull() ?: 0 else it }
        require(addr.isNotEmpty() && port in 1..65535) { "Invalid VMess server address or port" }

        val id = obj.optString("id").trim()
        require(id.isNotEmpty()) { "Missing VMess UUID" }

        val net = normalizeTransport(obj.optString("net", "tcp"))
        val tlsRaw = obj.optString("tls", "").lowercase()
        val security = if (tlsRaw == "tls" || tlsRaw == "1" || tlsRaw == "true") "tls" else "none"
        val remarks = obj.optString("ps").trim().ifBlank { "$addr:$port" }

        return ParsedProxyConfig(
            name = remarks,
            protocol = ProfileProtocol.VMESS,
            address = addr,
            port = port,
            userIdOrPass = id,
            method = obj.optString("scy", "auto").ifBlank { "auto" },
            alterId = obj.optInt("aid", 0).let { if (it == 0) obj.optString("aid").toIntOrNull() ?: 0 else it },
            transport = net,
            headerType = obj.optString("type", "none").ifBlank { "none" },
            host = obj.optString("host", ""),
            path = obj.optString("path", ""),
            serviceName = obj.optString("path", "").takeIf { net == "grpc" } ?: "",
            security = security,
            sni = obj.optString("sni", ""),
            fingerprint = obj.optString("fp", ""),
            alpn = obj.optString("alpn", ""),
            allowInsecure = obj.optBoolean("allowInsecure", false) || obj.optString("insecure") == "1",
            rawConfig = raw
        )
    }

    private fun parseShadowsocks(raw: String): ParsedProxyConfig {
        val body = raw.substringAfter("://")
        val (withoutFrag, frag) = splitOnce(body, '#')
        val (mainPart, _) = splitOnce(withoutFrag, '?')

        val method: String
        val password: String
        val host: String
        val port: Int

        if (mainPart.contains('@')) {
            // SIP002: ss://BASE64(method:password)@host:port
            val atIdx = mainPart.lastIndexOf('@')
            val userPart = mainPart.substring(0, atIdx)
            val hpPart = mainPart.substring(atIdx + 1).substringBefore('/')
            val decoded = if (userPart.contains(':')) {
                urlDecode(userPart)
            } else {
                decodeBase64Flexible(userPart)
            }
            val (m, p) = splitOnce(decoded, ':')
            method = m.trim()
            password = p
            val parsedHp = parseHostPort(hpPart)
            host = parsedHp.first
            port = parsedHp.second
        } else {
            // Legacy: ss://BASE64(method:password@host:port)
            val decoded = decodeBase64Flexible(mainPart)
            val atIdx = decoded.lastIndexOf('@')
            require(atIdx > 0) { "Invalid legacy Shadowsocks link" }
            val (m, p) = splitOnce(decoded.substring(0, atIdx), ':')
            method = m.trim()
            password = p
            val parsedHp = parseHostPort(decoded.substring(atIdx + 1))
            host = parsedHp.first
            port = parsedHp.second
        }

        require(method.isNotEmpty() && host.isNotEmpty() && port in 1..65535) {
            "Invalid Shadowsocks link"
        }

        val remarks = urlDecode(frag).ifBlank { "$host:$port" }
        return ParsedProxyConfig(
            name = remarks,
            protocol = ProfileProtocol.SHADOWSOCKS,
            address = host,
            port = port,
            userIdOrPass = password,
            method = method,
            transport = "tcp",
            security = "none",
            rawConfig = raw
        )
    }

    private fun parseRawJson(raw: String): ParsedProxyConfig {
        val obj = JSONObject(raw)
        val outbounds = obj.optJSONArray("outbounds")
        val firstOutbound = if (outbounds != null && outbounds.length() > 0) {
            outbounds.getJSONObject(0)
        } else {
            obj
        }
        val proto = firstOutbound.optString("protocol", "json").uppercase()
        require(proto.isNotEmpty()) { "JSON config missing outbound protocol" }
        val remarks = obj.optString("remarks")
            .ifBlank { firstOutbound.optString("tag") }
            .ifBlank { "JSON ($proto)" }

        var addr = "custom"
        var port = 0
        val settings = firstOutbound.optJSONObject("settings")
        val vnext = settings?.optJSONArray("vnext")
        val servers = settings?.optJSONArray("servers")
        when {
            vnext != null && vnext.length() > 0 -> {
                addr = vnext.getJSONObject(0).optString("address", addr)
                port = vnext.getJSONObject(0).optInt("port", 0)
            }
            servers != null && servers.length() > 0 -> {
                addr = servers.getJSONObject(0).optString("address", addr)
                port = servers.getJSONObject(0).optInt("port", 0)
            }
        }

        val stream = firstOutbound.optJSONObject("streamSettings")
        val transport = normalizeTransport(stream?.optString("network", "tcp") ?: "tcp")
        val security = (stream?.optString("security", "none") ?: "none").lowercase()

        return ParsedProxyConfig(
            name = remarks,
            protocol = ProfileProtocol.RAW_JSON,
            address = addr,
            port = port,
            transport = transport,
            security = security,
            rawConfig = raw
        )
    }

    private fun normalizeTransport(net: String): String = when (net.trim().lowercase()) {
        "raw", "tcp" -> "tcp"
        "ws", "websocket" -> "ws"
        "grpc", "gun" -> "grpc"
        "httpupgrade" -> "httpupgrade"
        "xhttp", "splithttp" -> "xhttp"
        "h2", "http" -> "http"
        else -> net.trim().lowercase().ifBlank { "tcp" }
    }

    private fun parseHostPort(hostPort: String): Pair<String, Int> {
        val trimmed = hostPort.trim()
        val host: String
        val portStr: String
        if (trimmed.startsWith("[")) {
            val closeIdx = trimmed.indexOf(']')
            require(closeIdx > 1) { "Invalid IPv6 address" }
            host = trimmed.substring(1, closeIdx)
            portStr = trimmed.substring(closeIdx + 1).removePrefix(":")
        } else {
            val colonIdx = trimmed.lastIndexOf(':')
            require(colonIdx > 0) { "Missing port" }
            host = trimmed.substring(0, colonIdx)
            portStr = trimmed.substring(colonIdx + 1)
        }
        val port = portStr.toIntOrNull() ?: 0
        require(host.isNotBlank() && port in 1..65535) { "Invalid host or port" }
        return host to port
    }

    private fun splitOnce(value: String, delimiter: Char): Pair<String, String> {
        val idx = value.indexOf(delimiter)
        return if (idx < 0) value to "" else value.substring(0, idx) to value.substring(idx + 1)
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val (k, v) = splitOnce(pair, '=')
            out[urlDecode(k)] = urlDecode(v)
        }
        return out
    }

    private fun urlDecode(value: String): String {
        if (value.isEmpty()) return ""
        return runCatching {
            URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrDefault(value)
    }

    fun decodeBase64Flexible(input: String): String {
        var cleaned = input.trim()
            .replace("\r", "")
            .replace("\n", "")
            .replace('-', '+')
            .replace('_', '/')
        val pad = cleaned.length % 4
        if (pad != 0) {
            cleaned += "=".repeat(4 - pad)
        }
        return String(Base64.getDecoder().decode(cleaned), StandardCharsets.UTF_8)
    }
}
