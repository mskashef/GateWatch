package com.mskashef.gatewatch.proxy

import com.mskashef.gatewatch.data.ProfileProtocol
import org.json.JSONArray
import org.json.JSONObject

/**
 * Generates a complete Xray-core JSON config with a local SOCKS5 inbound (UDP enabled)
 * meant to sit behind GateWatch's zdtun engine inside the same UID.
 */
object XrayConfigBuilder {
    fun build(
        rawConfig: String,
        socksPort: Int,
        socksHost: String = "127.0.0.1"
    ): Result<String> = runCatching {
        val parsed = ShareLinkParser.parse(rawConfig).getOrThrow()
        if (parsed.protocol == ProfileProtocol.RAW_JSON) {
            buildFromRawJson(parsed.rawConfig, socksHost, socksPort)
        } else {
            buildFromParsed(parsed, socksHost, socksPort)
        }
    }

    private fun buildFromRawJson(raw: String, socksHost: String, socksPort: Int): String {
        val root = JSONObject(raw)
        val hasOutbounds = root.has("outbounds")
        val fullConfig = if (hasOutbounds) {
            root
        } else {
            // Single outbound object wrapped into a full config
            JSONObject().apply {
                put("outbounds", JSONArray().put(root))
            }
        }
        // Always ensure a local SOCKS5 inbound is present for zdtun (unless delay-testing with socksPort <= 0)
        if (socksPort > 0) {
            fullConfig.put("inbounds", JSONArray().put(buildSocksInbound(socksHost, socksPort)))
        } else {
            fullConfig.remove("inbounds")
        }
        // Auto-migrate legacy vnext/servers outbounds to Xray v26 flat settings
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
        return fullConfig.toString(2)
    }

    private fun buildFromParsed(cfg: ParsedProxyConfig, socksHost: String, socksPort: Int): String {
        val proxyOutbound = buildOutbound(cfg)
        val root = JSONObject().apply {
            put("log", JSONObject().put("loglevel", "warning"))
            if (socksPort > 0) {
                put("inbounds", JSONArray().put(buildSocksInbound(socksHost, socksPort)))
            }
            put(
                "outbounds",
                JSONArray()
                    .put(proxyOutbound)
                    .put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
                    .put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
            )
            put(
                "routing",
                JSONObject()
                    .put("domainStrategy", "IPIfNonMatch")
                    .put("rules", JSONArray())
            )
        }
        return root.toString(2)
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

    private fun buildOutbound(cfg: ParsedProxyConfig): JSONObject {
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
        outbound.put("streamSettings", buildStreamSettings(cfg))
        return outbound
    }

    private fun buildStreamSettings(cfg: ParsedProxyConfig): JSONObject {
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
                if (cfg.allowInsecure) tls.put("allowInsecure", true)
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
                if (cfg.fingerprint.isNotBlank()) {
                    reality.put("fingerprint", cfg.fingerprint)
                } else {
                    reality.put("fingerprint", "chrome")
                }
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
