package com.mskashef.gatewatch.proxy

import com.mskashef.gatewatch.data.ProfileProtocol
import com.mskashef.gatewatch.data.VpnProfileEntity
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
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
    val pinnedPeerCertSha256: String = "",
    val verifyPeerCertByName: String = "",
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
    private val HEX_64_REGEX = Regex("^[0-9a-f]{64}$")

    /**
     * Normalizes one or more comma/semicolon-separated SHA-256 certificate fingerprints
     * into lowercase raw hex (stripping colons and whitespace) for Xray-core v26+ (`pcs`).
     */
    fun normalizePinnedCertSha256(raw: String): String {
        if (raw.isBlank()) return ""
        return raw.split(',', ';')
            .map { entry ->
                entry.trim()
                    .replace(":", "")
                    .replace(" ", "")
                    .replace("\t", "")
                    .replace("-", "")
                    .lowercase()
            }
            .filter { it.isNotEmpty() }
            .joinToString(",")
    }

    /**
     * Returns true when [raw] is blank (optional) or every entry normalizes to exactly 64 hex chars.
     */
    fun isValidPinnedCertSha256(raw: String): Boolean {
        val normalized = normalizePinnedCertSha256(raw)
        if (normalized.isEmpty()) return true
        return normalized.split(',').all { HEX_64_REGEX.matches(it) }
    }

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
            pinnedPeerCertSha256 = normalizePinnedCertSha256(
                params["pcs"] ?: params["pinnedPeerCertSha256"] ?: ""
            ),
            verifyPeerCertByName = (params["vcn"] ?: params["verifyPeerCertByName"] ?: "").trim(),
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
            pinnedPeerCertSha256 = normalizePinnedCertSha256(
                obj.optString("pcs").ifBlank { obj.optString("pinnedPeerCertSha256") }
            ),
            verifyPeerCertByName = obj.optString("vcn")
                .ifBlank { obj.optString("verifyPeerCertByName") }
                .trim(),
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
            settings != null && settings.has("address") -> {
                addr = settings.optString("address", addr).ifBlank { addr }
                port = settings.optInt("port", 0)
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

    /**
     * Extracts an editable single-server [ParsedProxyConfig] (VLESS/VMess/Trojan/SS) from either
     * a share link or a simple single-proxy-outbound raw Xray JSON config.
     * Returns null when [raw] is invalid or represents a complex multi-proxy/chained JSON config.
     */
    fun extractFormConfig(raw: String, fallbackName: String = ""): ParsedProxyConfig? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (!trimmed.startsWith("{")) {
            val parsed = parse(trimmed).getOrNull() ?: return null
            return if (parsed.protocol != ProfileProtocol.RAW_JSON) parsed else null
        }
        return runCatching {
            val root = JSONObject(trimmed)
            val outbounds = root.optJSONArray("outbounds")
                ?: JSONArray().put(root)
            val supportedProxies = setOf("vless", "vmess", "trojan", "shadowsocks")
            val allProxyTypes = setOf("vless", "vmess", "trojan", "shadowsocks", "socks", "http", "wireguard", "hysteria")

            val proxyOutbounds = mutableListOf<JSONObject>()
            for (i in 0 until outbounds.length()) {
                val ob = outbounds.optJSONObject(i) ?: continue
                val proto = ob.optString("protocol").lowercase()
                if (proto in allProxyTypes) proxyOutbounds.add(ob)
            }
            if (proxyOutbounds.size != 1) return null

            val ob = proxyOutbounds[0]
            val proto = ob.optString("protocol").lowercase()
            if (proto !in supportedProxies) return null

            // Do not auto-flatten custom chained dialerProxy configs (other than built-in "fragment")
            val stream = ob.optJSONObject("streamSettings")
            val dialerProxy = stream?.optJSONObject("sockopt")?.optString("dialerProxy").orEmpty()
            if (dialerProxy.isNotBlank() && !dialerProxy.equals("fragment", ignoreCase = true)) {
                return null
            }

            val settings = ob.optJSONObject("settings") ?: return null
            var addr = ""
            var port = 0
            var userIdOrPass = ""
            var method = if (proto == "vmess") "auto" else "none"
            var alterId = 0
            var flow = ""

            when (proto) {
                "vless", "vmess" -> {
                    val vnext = settings.optJSONArray("vnext")
                    if (vnext != null && vnext.length() > 0) {
                        val first = vnext.optJSONObject(0) ?: return null
                        addr = first.optString("address").trim()
                        port = first.optInt("port", 0)
                        val user = first.optJSONArray("users")?.optJSONObject(0)
                        if (user != null) {
                            userIdOrPass = user.optString("id").trim()
                            method = if (proto == "vless") {
                                user.optString("encryption", "none").ifBlank { "none" }
                            } else {
                                user.optString("security", "auto").ifBlank { "auto" }
                            }
                            alterId = user.optInt("alterId", 0)
                            flow = user.optString("flow", "")
                        }
                    } else {
                        addr = settings.optString("address").trim()
                        port = settings.optInt("port", 0)
                        userIdOrPass = settings.optString("id").trim()
                        method = if (proto == "vless") {
                            settings.optString("encryption", "none").ifBlank { "none" }
                        } else {
                            settings.optString("security", "auto").ifBlank { "auto" }
                        }
                        alterId = settings.optInt("alterId", 0)
                        flow = settings.optString("flow", "")
                    }
                }

                "trojan" -> {
                    val servers = settings.optJSONArray("servers")
                    val src = if (servers != null && servers.length() > 0) servers.optJSONObject(0) else settings
                    if (src != null) {
                        addr = src.optString("address").trim()
                        port = src.optInt("port", 0)
                        userIdOrPass = src.optString("password")
                    }
                }

                "shadowsocks" -> {
                    val servers = settings.optJSONArray("servers")
                    val src = if (servers != null && servers.length() > 0) servers.optJSONObject(0) else settings
                    if (src != null) {
                        addr = src.optString("address").trim()
                        port = src.optInt("port", 0)
                        method = src.optString("method", "").trim()
                        userIdOrPass = src.optString("password")
                    }
                }
            }

            if (addr.isBlank() || port !in 1..65535) return null

            val transport = normalizeTransport(stream?.optString("network", "tcp") ?: "tcp")
            val security = (stream?.optString("security", "none") ?: "none").lowercase().ifBlank { "none" }
            var headerType = "none"
            var host = ""
            var path = ""
            var serviceName = ""
            var authority = ""

            when (transport) {
                "ws" -> {
                    val ws = stream?.optJSONObject("wsSettings")
                    path = ws?.optString("path").orEmpty()
                    host = ws?.optJSONObject("headers")?.optString("Host").orEmpty()
                        .ifBlank { ws?.optString("host").orEmpty() }
                }

                "grpc" -> {
                    val grpc = stream?.optJSONObject("grpcSettings")
                    serviceName = grpc?.optString("serviceName").orEmpty()
                    authority = grpc?.optString("authority").orEmpty()
                }

                "httpupgrade" -> {
                    val hu = stream?.optJSONObject("httpupgradeSettings")
                    path = hu?.optString("path").orEmpty()
                    host = hu?.optString("host").orEmpty()
                }

                "xhttp" -> {
                    val xh = stream?.optJSONObject("xhttpSettings")
                    path = xh?.optString("path").orEmpty()
                    host = xh?.optString("host").orEmpty()
                }

                "http" -> {
                    val h2 = stream?.optJSONObject("httpSettings")
                    path = h2?.optString("path").orEmpty()
                    val hosts = h2?.optJSONArray("host")
                    if (hosts != null && hosts.length() > 0) {
                        host = (0 until hosts.length()).mapNotNull { hosts.optString(it).takeIf(String::isNotBlank) }
                            .joinToString(",")
                    }
                }

                else -> {
                    val tcpHeader = stream?.optJSONObject("tcpSettings")?.optJSONObject("header")
                    headerType = tcpHeader?.optString("type", "none").orEmpty().ifBlank { "none" }
                    val req = tcpHeader?.optJSONObject("request")
                    if (req != null) {
                        val pArr = req.optJSONArray("path")
                        if (pArr != null && pArr.length() > 0) path = pArr.optString(0)
                        val hArr = req.optJSONObject("headers")?.optJSONArray("Host")
                        if (hArr != null && hArr.length() > 0) host = hArr.optString(0)
                    }
                }
            }

            var sni = ""
            var fingerprint = ""
            var alpn = ""
            var publicKey = ""
            var shortId = ""
            var spiderX = ""
            var pinnedPeerCertSha256 = ""
            var verifyPeerCertByName = ""
            var allowInsecure = false

            when (security) {
                "tls" -> {
                    val tls = stream?.optJSONObject("tlsSettings")
                    sni = tls?.optString("serverName").orEmpty()
                    fingerprint = tls?.optString("fingerprint").orEmpty()
                    pinnedPeerCertSha256 = normalizePinnedCertSha256(
                        readStringOrArray(tls, "pinnedPeerCertSha256")
                    )
                    verifyPeerCertByName = readStringOrArray(tls, "verifyPeerCertByName").trim()
                    allowInsecure = tls?.optBoolean("allowInsecure", false) ?: false
                    val alpnArr = tls?.optJSONArray("alpn")
                    if (alpnArr != null && alpnArr.length() > 0) {
                        alpn = (0 until alpnArr.length()).mapNotNull { alpnArr.optString(it).takeIf(String::isNotBlank) }
                            .joinToString(",")
                    }
                }

                "reality" -> {
                    val reality = stream?.optJSONObject("realitySettings")
                    sni = reality?.optString("serverName").orEmpty()
                    fingerprint = reality?.optString("fingerprint").orEmpty()
                    publicKey = reality?.optString("publicKey").orEmpty()
                    shortId = reality?.optString("shortId").orEmpty()
                    spiderX = reality?.optString("spiderX").orEmpty()
                }
            }

            val remarks = root.optString("remarks")
                .ifBlank { fallbackName }
                .ifBlank { "$addr:$port" }

            val protocolConst = when (proto) {
                "vless" -> ProfileProtocol.VLESS
                "vmess" -> ProfileProtocol.VMESS
                "trojan" -> ProfileProtocol.TROJAN
                else -> ProfileProtocol.SHADOWSOCKS
            }

            ParsedProxyConfig(
                name = remarks,
                protocol = protocolConst,
                address = addr,
                port = port,
                userIdOrPass = userIdOrPass,
                method = method,
                alterId = alterId,
                flow = flow,
                transport = transport,
                headerType = headerType,
                host = host,
                path = path,
                serviceName = serviceName,
                authority = authority,
                security = security,
                sni = sni,
                fingerprint = fingerprint,
                alpn = alpn,
                publicKey = publicKey,
                shortId = shortId,
                spiderX = spiderX,
                pinnedPeerCertSha256 = pinnedPeerCertSha256,
                verifyPeerCertByName = verifyPeerCertByName,
                allowInsecure = allowInsecure,
                rawConfig = trimmed
            )
        }.getOrNull()
    }

    /**
     * Serializes a [ParsedProxyConfig] back to a clean, standard share link
     * (`vless://`, `vmess://`, `trojan://`, or SIP002 `ss://`).
     */
    fun toShareLink(cfg: ParsedProxyConfig): String {
        val hostPart = formatHostForUri(cfg.address.trim())
        val remark = cfg.name.trim().ifBlank { "${cfg.address.trim()}:${cfg.port}" }
        val encRemark = urlEncode(remark)

        return when (cfg.protocol.uppercase()) {
            ProfileProtocol.VLESS, ProfileProtocol.TROJAN -> {
                val isVless = cfg.protocol.equals(ProfileProtocol.VLESS, ignoreCase = true)
                val scheme = if (isVless) "vless" else "trojan"
                val userPart = urlEncode(cfg.userIdOrPass)
                val params = LinkedHashMap<String, String>()
                if (isVless) {
                    params["encryption"] = cfg.method.trim().ifBlank { "none" }
                    if (cfg.flow.isNotBlank()) params["flow"] = cfg.flow.trim()
                }
                val net = normalizeTransport(cfg.transport)
                params["type"] = net
                when (net) {
                    "tcp" -> {
                        val ht = cfg.headerType.trim().ifBlank { "none" }
                        if (!ht.equals("none", ignoreCase = true)) {
                            params["headerType"] = ht
                            if (cfg.host.isNotBlank()) params["host"] = cfg.host.trim()
                            if (cfg.path.isNotBlank()) params["path"] = cfg.path.trim()
                        }
                    }

                    "grpc" -> {
                        if (cfg.serviceName.isNotBlank()) params["serviceName"] = cfg.serviceName.trim()
                        if (cfg.authority.isNotBlank()) params["authority"] = cfg.authority.trim()
                    }

                    else -> {
                        if (cfg.host.isNotBlank()) params["host"] = cfg.host.trim()
                        if (cfg.path.isNotBlank()) params["path"] = cfg.path.trim()
                    }
                }
                val sec = cfg.security.trim().lowercase().ifBlank { "none" }
                params["security"] = sec
                when (sec) {
                    "tls" -> {
                        if (cfg.sni.isNotBlank()) params["sni"] = cfg.sni.trim()
                        if (cfg.fingerprint.isNotBlank()) params["fp"] = cfg.fingerprint.trim()
                        if (cfg.alpn.isNotBlank()) params["alpn"] = cfg.alpn.trim()
                        val pcs = normalizePinnedCertSha256(cfg.pinnedPeerCertSha256)
                        if (pcs.isNotBlank()) params["pcs"] = pcs
                        if (cfg.verifyPeerCertByName.isNotBlank()) params["vcn"] = cfg.verifyPeerCertByName.trim()
                    }

                    "reality" -> {
                        if (cfg.sni.isNotBlank()) params["sni"] = cfg.sni.trim()
                        if (cfg.fingerprint.isNotBlank()) params["fp"] = cfg.fingerprint.trim()
                        if (cfg.publicKey.isNotBlank()) params["pbk"] = cfg.publicKey.trim()
                        if (cfg.shortId.isNotBlank()) params["sid"] = cfg.shortId.trim()
                        if (cfg.spiderX.isNotBlank()) params["spx"] = cfg.spiderX.trim()
                    }
                }
                val query = params.entries.joinToString("&") { (k, v) -> "$k=${urlEncode(v)}" }
                "$scheme://$userPart@$hostPart:${cfg.port}?$query#$encRemark"
            }

            ProfileProtocol.VMESS -> {
                val net = normalizeTransport(cfg.transport)
                val sec = cfg.security.trim().lowercase()
                val obj = JSONObject().apply {
                    put("v", "2")
                    put("ps", remark)
                    put("add", cfg.address.trim())
                    put("port", cfg.port.toString())
                    put("id", cfg.userIdOrPass.trim())
                    put("aid", cfg.alterId.toString())
                    put("scy", cfg.method.trim().ifBlank { "auto" })
                    put("net", net)
                    put("type", if (net == "tcp") cfg.headerType.trim().ifBlank { "none" } else "none")
                    put("host", cfg.host.trim())
                    put("path", if (net == "grpc") cfg.serviceName.ifBlank { cfg.path }.trim() else cfg.path.trim())
                    put("tls", if (sec == "tls") "tls" else "")
                    if (sec == "tls") {
                        if (cfg.sni.isNotBlank()) put("sni", cfg.sni.trim())
                        if (cfg.fingerprint.isNotBlank()) put("fp", cfg.fingerprint.trim())
                        if (cfg.alpn.isNotBlank()) put("alpn", cfg.alpn.trim())
                        val pcs = normalizePinnedCertSha256(cfg.pinnedPeerCertSha256)
                        if (pcs.isNotBlank()) put("pcs", pcs)
                        if (cfg.verifyPeerCertByName.isNotBlank()) put("vcn", cfg.verifyPeerCertByName.trim())
                    }
                }
                val b64 = Base64.getEncoder().encodeToString(obj.toString().toByteArray(StandardCharsets.UTF_8))
                "vmess://$b64"
            }

            ProfileProtocol.SHADOWSOCKS -> {
                val creds = "${cfg.method.trim()}:${cfg.userIdOrPass}"
                val b64 = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(creds.toByteArray(StandardCharsets.UTF_8))
                "ss://$b64@$hostPart:${cfg.port}#$encRemark"
            }

            else -> cfg.rawConfig
        }
    }

    private fun readStringOrArray(obj: JSONObject?, key: String): String {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return ""
        val arr = obj.optJSONArray(key)
        if (arr != null) {
            return (0 until arr.length())
                .mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
                .joinToString(",")
        }
        return obj.optString(key).orEmpty()
    }

    private fun formatHostForUri(host: String): String {
        val clean = host.removePrefix("[").removeSuffix("]")
        return if (clean.contains(':')) "[$clean]" else clean
    }

    private fun urlEncode(value: String): String {
        if (value.isEmpty()) return ""
        return URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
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
