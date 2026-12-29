package com.mskashef.gatewatch.proxy

import com.mskashef.gatewatch.data.ProfileProtocol
import org.json.JSONArray
import org.json.JSONObject

data class XrayBuildOptions(
    val bypassLan: Boolean = true,
    val bypassIran: Boolean = true,
    val customDirectRules: Set<String> = emptySet(),
    val customProxyRules: Set<String> = emptySet(),
    val customBlockRules: Set<String> = emptySet(),
    val remoteDns: String = "https://1.1.1.1/dns-query",
    val domesticDns: String = "223.5.5.5",
    val fakeDnsEnabled: Boolean = false,
    val fragmentEnabled: Boolean = false,
    val muxEnabled: Boolean = false,
    val allowInsecureGlobal: Boolean = false
)

/**
 * Generates an Xray-core v26+ JSON config (flat outbound settings) with optional
 * smart routing (Bypass LAN, Bypass Iran, custom Direct/Proxy/Block rules),
 * split DNS / FakeDNS, TLS Fragment, Mux, and TLS cert pinning (`pinnedPeerCertSha256`).
 */
object XrayConfigBuilder {
    fun build(
        rawConfig: String,
        socksPort: Int,
        socksHost: String = "127.0.0.1",
        options: XrayBuildOptions = XrayBuildOptions()
    ): Result<String> = runCatching {
        val parsed = ShareLinkParser.parse(rawConfig).getOrThrow()
        if (parsed.protocol == ProfileProtocol.RAW_JSON) {
            buildFromRawJson(parsed.rawConfig, socksHost, socksPort, options)
        } else {
            buildFromParsed(parsed, socksHost, socksPort, options)
        }
    }

    /**
     * Validates and pretty-prints a raw Xray JSON config (auto-migrating legacy `vnext`/`servers`).
     */
    fun validateAndFormatJson(rawJson: String): Result<String> = runCatching {
        val obj = JSONObject(rawJson.trim())
        val outbounds = obj.optJSONArray("outbounds")
        require(outbounds != null && outbounds.length() > 0) {
            "Config must contain a non-empty \"outbounds\" array."
        }
        for (i in 0 until outbounds.length()) {
            val ob = outbounds.optJSONObject(i)
                ?: error("outbounds[$i] must be a JSON object.")
            require(ob.optString("protocol").isNotBlank()) {
                "outbounds[$i] is missing \"protocol\"."
            }
            migrateLegacyOutboundSettings(ob)
        }
        obj.toString(2)
    }

    private fun buildFromRawJson(
        raw: String,
        socksHost: String,
        socksPort: Int,
        options: XrayBuildOptions
    ): String {
        val root = JSONObject(raw)
        val fullConfig = if (root.has("outbounds")) {
            root
        } else {
            JSONObject().apply {
                put("outbounds", JSONArray().put(root))
            }
        }
        if (socksPort > 0) {
            fullConfig.put("inbounds", JSONArray().put(buildSocksInbound(socksHost, socksPort)))
        } else {
            fullConfig.remove("inbounds")
        }
        val outbounds = fullConfig.optJSONArray("outbounds")
        if (outbounds != null) {
            for (i in 0 until outbounds.length()) {
                val ob = outbounds.optJSONObject(i) ?: continue
                migrateLegacyOutboundSettings(ob)
            }
        }
        if (!fullConfig.has("log")) {
            fullConfig.put("log", JSONObject().put("loglevel", "warning"))
        }
        // Preserve raw JSON routing/DNS if user explicitly supplied them; otherwise apply GateWatch defaults
        if (!fullConfig.has("routing")) {
            fullConfig.put("routing", buildRouting(options))
        }
        if (!fullConfig.has("dns") && socksPort > 0) {
            fullConfig.put("dns", buildDns(options))
        }
        return fullConfig.toString(2)
    }

    private fun buildFromParsed(
        cfg: ParsedProxyConfig,
        socksHost: String,
        socksPort: Int,
        options: XrayBuildOptions
    ): String {
        val proxyOutbound = buildOutbound(cfg, options)
        val outbounds = JSONArray().put(proxyOutbound)
            .put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
            .put(JSONObject().put("tag", "block").put("protocol", "blackhole"))

        if (options.fragmentEnabled && (cfg.security.equals("tls", true) || cfg.security.equals("reality", true))) {
            // Attach TLS ClientHello fragmentation via dialerProxy
            val stream = proxyOutbound.optJSONObject("streamSettings") ?: JSONObject()
            val sockopt = stream.optJSONObject("sockopt") ?: JSONObject()
            sockopt.put("dialerProxy", "fragment")
            stream.put("sockopt", sockopt)
            proxyOutbound.put("streamSettings", stream)

            outbounds.put(
                JSONObject()
                    .put("tag", "fragment")
                    .put("protocol", "freedom")
                    .put(
                        "settings",
                        JSONObject().put(
                            "fragment",
                            JSONObject()
                                .put("packets", "tlshello")
                                .put("length", "100-200")
                                .put("interval", "10-20")
                        )
                    )
            )
        }

        val root = JSONObject().apply {
            put("log", JSONObject().put("loglevel", "warning"))
            if (socksPort > 0) {
                put("inbounds", JSONArray().put(buildSocksInbound(socksHost, socksPort)))
                put("dns", buildDns(options))
            }
            put("outbounds", outbounds)
            put("routing", buildRouting(options))
        }
        if (options.fakeDnsEnabled && socksPort > 0) {
            root.put(
                "fakedns",
                JSONArray().put(
                    JSONObject()
                        .put("ipPool", "198.18.0.0/15")
                        .put("poolSize", 65535)
                )
            )
        }
        return root.toString(2)
    }

    private fun buildDns(options: XrayBuildOptions): JSONObject {
        val servers = JSONArray()
        if (options.fakeDnsEnabled) {
            servers.put("fakedns")
        }
        servers.put(options.remoteDns.ifBlank { "https://1.1.1.1/dns-query" })
        if (options.bypassIran) {
            val domesticObj = JSONObject()
                .put("address", options.domesticDns.ifBlank { "223.5.5.5" })
                .put("domains", JSONArray().put("geosite:category-ir").put("domain:.ir"))
            servers.put(domesticObj)
        }
        return JSONObject()
            .put("queryStrategy", "UseIPv4")
            .put("servers", servers)
    }

    private fun buildRouting(options: XrayBuildOptions): JSONObject {
        val rules = JSONArray()

        // 1. Custom Block rules
        val (blockDomains, blockIps) = splitDomainAndIpRules(options.customBlockRules)
        if (blockDomains.isNotEmpty()) {
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("domain", JSONArray(blockDomains))
                    .put("outboundTag", "block")
            )
        }
        if (blockIps.isNotEmpty()) {
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("ip", JSONArray(blockIps))
                    .put("outboundTag", "block")
            )
        }

        // 2. Custom Proxy rules (override bypass rules)
        val (proxyDomains, proxyIps) = splitDomainAndIpRules(options.customProxyRules)
        if (proxyDomains.isNotEmpty()) {
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("domain", JSONArray(proxyDomains))
                    .put("outboundTag", "proxy")
            )
        }
        if (proxyIps.isNotEmpty()) {
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("ip", JSONArray(proxyIps))
                    .put("outboundTag", "proxy")
            )
        }

        // 3. Custom Direct rules
        val (directDomains, directIps) = splitDomainAndIpRules(options.customDirectRules)
        if (directDomains.isNotEmpty()) {
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("domain", JSONArray(directDomains))
                    .put("outboundTag", "direct")
            )
        }
        if (directIps.isNotEmpty()) {
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("ip", JSONArray(directIps))
                    .put("outboundTag", "direct")
            )
        }

        // 4. Bypass LAN
        if (options.bypassLan) {
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("ip", JSONArray().put("geoip:private"))
                    .put("outboundTag", "direct")
            )
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("domain", JSONArray().put("geosite:private"))
                    .put("outboundTag", "direct")
            )
        }

        // 5. Bypass Iran
        if (options.bypassIran) {
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("domain", JSONArray().put("geosite:category-ir").put("domain:.ir"))
                    .put("outboundTag", "direct")
            )
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("ip", JSONArray().put("geoip:ir"))
                    .put("outboundTag", "direct")
            )
        }

        return JSONObject()
            .put("domainStrategy", "IPIfNonMatch")
            .put("rules", rules)
    }

    private fun splitDomainAndIpRules(rules: Set<String>): Pair<List<String>, List<String>> {
        val domains = mutableListOf<String>()
        val ips = mutableListOf<String>()
        for (raw in rules) {
            val r = raw.trim().lowercase()
            if (r.isEmpty()) continue
            val isIpLike = r.startsWith("geoip:") ||
                r.contains('/') ||
                r.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")) ||
                (r.contains(':') && !r.startsWith("geosite:") && !r.startsWith("domain:") && !r.startsWith("full:") && !r.startsWith("regexp:") && !r.startsWith("keyword:"))
            if (isIpLike) {
                ips.add(r)
            } else {
                domains.add(
                    if (r.startsWith("geosite:") || r.startsWith("domain:") || r.startsWith("full:") || r.startsWith("keyword:") || r.startsWith("regexp:")) r
                    else "domain:$r"
                )
            }
        }
        return domains to ips
    }

    private fun buildSocksInbound(host: String, port: Int): JSONObject = JSONObject().apply {
        put("tag", "gatewatch-socks")
        put("listen", host)
        put("port", port)
        put("protocol", "socks")
        put(
            "settings",
            JSONObject()
                .put("auth", "noauth")
                .put("udp", true)
        )
        put("sniffing", JSONObject().put("enabled", false))
    }

    private fun migrateLegacyOutboundSettings(outbound: JSONObject) {
        migrateLegacyTlsSettings(outbound)
        val proto = outbound.optString("protocol").lowercase()
        val settings = outbound.optJSONObject("settings") ?: return
        when (proto) {
            "vless", "vmess" -> {
                val vnext = settings.optJSONArray("vnext") ?: return
                if (vnext.length() == 0) return
                val first = vnext.optJSONObject(0) ?: return
                val flat = JSONObject()
                if (first.has("address")) flat.put("address", first.get("address"))
                if (first.has("port")) flat.put("port", first.get("port"))
                val users = first.optJSONArray("users")
                if (users != null && users.length() > 0) {
                    val user = users.optJSONObject(0)
                    if (user != null) {
                        val keys = user.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            flat.put(k, user.get(k))
                        }
                    }
                }
                outbound.put("settings", flat)
            }

            "trojan", "shadowsocks", "socks", "http" -> {
                val servers = settings.optJSONArray("servers") ?: return
                if (servers.length() == 0) return
                val first = servers.optJSONObject(0) ?: return
                val flat = JSONObject()
                val keys = first.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    flat.put(k, first.get(k))
                }
                outbound.put("settings", flat)
            }
        }
    }

    private fun migrateLegacyTlsSettings(outbound: JSONObject) {
        val tls = outbound.optJSONObject("streamSettings")?.optJSONObject("tlsSettings") ?: return
        // Xray-core v26.12.22+ removed `allowInsecure` (rejects configs containing it).
        tls.remove("allowInsecure")
        if (tls.has("pinnedPeerCertSha256") && !tls.isNull("pinnedPeerCertSha256")) {
            val arr = tls.optJSONArray("pinnedPeerCertSha256")
            val raw = if (arr != null) {
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }.joinToString(",")
            } else {
                tls.optString("pinnedPeerCertSha256")
            }
            val normalized = ShareLinkParser.normalizePinnedCertSha256(raw)
            if (normalized.isNotBlank()) {
                tls.put("pinnedPeerCertSha256", normalized)
            } else {
                tls.remove("pinnedPeerCertSha256")
            }
        }
    }

    private fun buildOutbound(cfg: ParsedProxyConfig, options: XrayBuildOptions): JSONObject {
        val outbound = JSONObject().put("tag", "proxy")
        // Xray-core v26.12.22+ uses flat outbound `settings` (no `vnext` or `servers` wrappers)
        when (cfg.protocol) {
            ProfileProtocol.VLESS -> {
                outbound.put("protocol", "vless")
                val settings = JSONObject()
                    .put("address", cfg.address)
                    .put("port", cfg.port)
                    .put("id", cfg.userIdOrPass)
                    .put("encryption", cfg.method.ifBlank { "none" })
                if (cfg.flow.isNotBlank()) {
                    settings.put("flow", cfg.flow)
                }
                outbound.put("settings", settings)
            }

            ProfileProtocol.VMESS -> {
                outbound.put("protocol", "vmess")
                val settings = JSONObject()
                    .put("address", cfg.address)
                    .put("port", cfg.port)
                    .put("id", cfg.userIdOrPass)
                    .put("alterId", cfg.alterId)
                    .put("security", cfg.method.ifBlank { "auto" })
                outbound.put("settings", settings)
            }

            ProfileProtocol.TROJAN -> {
                outbound.put("protocol", "trojan")
                outbound.put(
                    "settings",
                    JSONObject()
                        .put("address", cfg.address)
                        .put("port", cfg.port)
                        .put("password", cfg.userIdOrPass)
                )
            }

            ProfileProtocol.SHADOWSOCKS -> {
                outbound.put("protocol", "shadowsocks")
                outbound.put(
                    "settings",
                    JSONObject()
                        .put("address", cfg.address)
                        .put("port", cfg.port)
                        .put("method", cfg.method)
                        .put("password", cfg.userIdOrPass)
                )
            }
        }
        outbound.put("streamSettings", buildStreamSettings(cfg, options))
        if (options.muxEnabled && cfg.flow.isBlank() && cfg.transport != "grpc" && cfg.transport != "xhttp") {
            outbound.put(
                "mux",
                JSONObject()
                    .put("enabled", true)
                    .put("concurrency", 8)
            )
        }
        return outbound
    }

    private fun buildStreamSettings(cfg: ParsedProxyConfig, options: XrayBuildOptions): JSONObject {
        val stream = JSONObject()
        val net = cfg.transport.lowercase().ifBlank { "tcp" }
        stream.put("network", net)

        when (cfg.security.lowercase()) {
            "tls" -> {
                stream.put("security", "tls")
                val tls = JSONObject()
                val sni = cfg.sni.ifBlank { cfg.host.ifBlank { cfg.address } }
                if (sni.isNotBlank()) tls.put("serverName", sni)
                if (cfg.fingerprint.isNotBlank()) tls.put("fingerprint", cfg.fingerprint)
                // Xray-core v26.12.22+ removed `allowInsecure` in favor of `pinnedPeerCertSha256` (`pcs`)
                // and optional `verifyPeerCertByName` (`vcn`).
                val pinnedSha = ShareLinkParser.normalizePinnedCertSha256(cfg.pinnedPeerCertSha256)
                if (pinnedSha.isNotBlank()) {
                    tls.put("pinnedPeerCertSha256", pinnedSha)
                }
                val verifyByName = cfg.verifyPeerCertByName.trim()
                if (verifyByName.isNotBlank()) {
                    tls.put("verifyPeerCertByName", verifyByName)
                }
                if (cfg.alpn.isNotBlank()) {
                    val arr = JSONArray()
                    cfg.alpn.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { arr.put(it) }
                    if (arr.length() > 0) tls.put("alpn", arr)
                }
                stream.put("tlsSettings", tls)
            }

            "reality" -> {
                stream.put("security", "reality")
                val reality = JSONObject()
                    .put("show", false)
                    .put("serverName", cfg.sni.ifBlank { cfg.address })
                    .put("publicKey", cfg.publicKey)
                    .put("shortId", cfg.shortId)
                    .put("spiderX", cfg.spiderX)
                    .put("fingerprint", cfg.fingerprint.ifBlank { "chrome" })
                stream.put("realitySettings", reality)
            }

            else -> stream.put("security", "none")
        }

        when (net) {
            "ws" -> {
                val ws = JSONObject()
                ws.put("path", cfg.path.ifBlank { "/" })
                if (cfg.host.isNotBlank()) {
                    ws.put("headers", JSONObject().put("Host", cfg.host))
                }
                stream.put("wsSettings", ws)
            }

            "grpc" -> {
                val grpc = JSONObject()
                grpc.put("serviceName", cfg.serviceName.ifBlank { cfg.path })
                if (cfg.authority.isNotBlank()) grpc.put("authority", cfg.authority)
                stream.put("grpcSettings", grpc)
            }

            "httpupgrade" -> {
                val hu = JSONObject()
                hu.put("path", cfg.path.ifBlank { "/" })
                if (cfg.host.isNotBlank()) hu.put("host", cfg.host)
                stream.put("httpupgradeSettings", hu)
            }

            "xhttp" -> {
                val xh = JSONObject()
                xh.put("path", cfg.path.ifBlank { "/" })
                if (cfg.host.isNotBlank()) xh.put("host", cfg.host)
                stream.put("xhttpSettings", xh)
            }

            "http" -> {
                val h2 = JSONObject()
                h2.put("path", cfg.path.ifBlank { "/" })
                if (cfg.host.isNotBlank()) {
                    val arr = JSONArray()
                    cfg.host.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { arr.put(it) }
                    if (arr.length() > 0) h2.put("host", arr)
                }
                stream.put("httpSettings", h2)
            }

            else -> {
                if (cfg.headerType.equals("http", ignoreCase = true)) {
                    val headers = JSONObject()
                    if (cfg.host.isNotBlank()) {
                        headers.put("Host", JSONArray().put(cfg.host))
                    }
                    val req = JSONObject()
                        .put("path", JSONArray().put(cfg.path.ifBlank { "/" }))
                        .put("headers", headers)
                    stream.put(
                        "tcpSettings",
                        JSONObject().put(
                            "header",
                            JSONObject()
                                .put("type", "http")
                                .put("request", req)
                        )
                    )
                }
            }
        }

        return stream
    }
}
