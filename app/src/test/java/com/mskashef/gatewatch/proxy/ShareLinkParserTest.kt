package com.mskashef.gatewatch.proxy

import com.mskashef.gatewatch.data.ProfileProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ShareLinkParserTest {
    @Test
    fun parsesVlessRealityAndBuildsConfig() {
        val link = "vless://11111111-2222-3333-4444-555555555555@example.com:443" +
            "?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.cloudflare.com" +
            "&fp=chrome&pbk=abcDEF123&sid=deadbeef&type=tcp#Germany%20Node"

        val parsed = ShareLinkParser.parse(link).getOrThrow()
        assertEquals(ProfileProtocol.VLESS, parsed.protocol)
        assertEquals("example.com", parsed.address)
        assertEquals(443, parsed.port)
        assertEquals("reality", parsed.security)
        assertEquals("xtls-rprx-vision", parsed.flow)
        assertEquals("Germany Node", parsed.name)

        val json = XrayConfigBuilder.build(link, socksPort = 10818).getOrThrow()
        assertTrue(json.contains("\"port\": 10818"))
        assertTrue(json.contains("\"protocol\": \"vless\""))
        assertTrue(json.contains("\"security\": \"reality\""))
        assertTrue(json.contains("\"publicKey\": \"abcDEF123\""))
        assertTrue(!json.contains("\"vnext\""))
        assertTrue(json.contains("\"address\": \"example.com\""))
    }

    @Test
    fun migratesLegacyVnextRawJsonToFlatSettings() {
        val legacyJson = """
            {"outbounds":[{"tag":"proxy","protocol":"vless","settings":{"vnext":[{"address":"srv.example.com","port":443,"users":[{"id":"11111111-2222-3333-4444-555555555555","encryption":"none"}]}]}}]}
        """.trimIndent()
        val built = XrayConfigBuilder.build(legacyJson, socksPort = 10818).getOrThrow()
        assertTrue(!built.contains("\"vnext\""))
        assertTrue(built.contains("\"address\": \"srv.example.com\""))
        assertTrue(built.contains("\"id\": \"11111111-2222-3333-4444-555555555555\""))
    }

    @Test
    fun parsesVmessBase64() {
        val payload = """{"v":"2","ps":"NL Server","add":"nl.example.org","port":"8443","id":"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee","aid":"0","scy":"auto","net":"ws","type":"none","host":"cdn.example.org","path":"/ws","tls":"tls","sni":"cdn.example.org"}"""
        val b64 = Base64.getEncoder().encodeToString(payload.toByteArray(Charsets.UTF_8))
        val parsed = ShareLinkParser.parse("vmess://$b64").getOrThrow()

        assertEquals(ProfileProtocol.VMESS, parsed.protocol)
        assertEquals("NL Server", parsed.name)
        assertEquals("nl.example.org", parsed.address)
        assertEquals(8443, parsed.port)
        assertEquals("ws", parsed.transport)
        assertEquals("tls", parsed.security)
    }

    @Test
    fun parsesTrojanWsTls() {
        val link = "trojan://secretpass@tr.example.com:443?type=ws&security=tls&host=h.example.com&path=%2Ft#My%20Trojan"
        val parsed = ShareLinkParser.parse(link).getOrThrow()

        assertEquals(ProfileProtocol.TROJAN, parsed.protocol)
        assertEquals("tr.example.com", parsed.address)
        assertEquals("secretpass", parsed.userIdOrPass)
        assertEquals("ws", parsed.transport)
        assertEquals("/t", parsed.path)
        assertEquals("My Trojan", parsed.name)
    }

    @Test
    fun parsesShadowsocksSip002AndLegacy() {
        val creds = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-256-gcm:myPass123".toByteArray(Charsets.UTF_8))
        val sip002 = ShareLinkParser.parse("ss://$creds@ss.example.com:8388#SS1").getOrThrow()
        assertEquals(ProfileProtocol.SHADOWSOCKS, sip002.protocol)
        assertEquals("aes-256-gcm", sip002.method)
        assertEquals("myPass123", sip002.userIdOrPass)
        assertEquals("SS1", sip002.name)

        val legacyBody = Base64.getEncoder()
            .encodeToString("chacha20-ietf-poly1305:pw@1.2.3.4:9000".toByteArray(Charsets.UTF_8))
        val legacy = ShareLinkParser.parse("ss://$legacyBody#Legacy").getOrThrow()
        assertEquals("chacha20-ietf-poly1305", legacy.method)
        assertEquals("1.2.3.4", legacy.address)
        assertEquals(9000, legacy.port)
    }

    @Test
    fun parsesBatchAndIgnoresComments() {
        val batch = """
            # comment
            vless://11111111-2222-3333-4444-555555555555@a.com:443?type=tcp&security=tls#One
            invalid://foo
            trojan://pass@b.com:443#Two
        """.trimIndent()
        val list = ShareLinkParser.parseBatch(batch)
        assertEquals(2, list.size)
        assertEquals("One", list[0].name)
        assertEquals("Two", list[1].name)
    }

    @Test
    fun roundTripsShareLinksForAllProtocols() {
        val vless = ParsedProxyConfig(
            name = "DE Reality",
            protocol = ProfileProtocol.VLESS,
            address = "de.example.com",
            port = 443,
            userIdOrPass = "11111111-2222-3333-4444-555555555555",
            method = "none",
            flow = "xtls-rprx-vision",
            transport = "tcp",
            security = "reality",
            sni = "www.microsoft.com",
            fingerprint = "chrome",
            publicKey = "PUBKEY123",
            shortId = "ab12",
            spiderX = "/x",
            rawConfig = ""
        )
        val vlessParsed = ShareLinkParser.parse(ShareLinkParser.toShareLink(vless)).getOrThrow()
        assertEquals("DE Reality", vlessParsed.name)
        assertEquals("de.example.com", vlessParsed.address)
        assertEquals(443, vlessParsed.port)
        assertEquals("xtls-rprx-vision", vlessParsed.flow)
        assertEquals("reality", vlessParsed.security)
        assertEquals("PUBKEY123", vlessParsed.publicKey)
        assertEquals("ab12", vlessParsed.shortId)
        assertEquals("/x", vlessParsed.spiderX)

        val vmess = ParsedProxyConfig(
            name = "NL WS",
            protocol = ProfileProtocol.VMESS,
            address = "nl.example.org",
            port = 8443,
            userIdOrPass = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
            method = "aes-128-gcm",
            alterId = 0,
            transport = "ws",
            host = "cdn.example.org",
            path = "/ws",
            security = "tls",
            sni = "cdn.example.org",
            alpn = "h2,http/1.1",
            pinnedPeerCertSha256 = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99",
            verifyPeerCertByName = "verify.example.org",
            rawConfig = ""
        )
        val vmessParsed = ShareLinkParser.parse(ShareLinkParser.toShareLink(vmess)).getOrThrow()
        assertEquals(ProfileProtocol.VMESS, vmessParsed.protocol)
        assertEquals("NL WS", vmessParsed.name)
        assertEquals("aes-128-gcm", vmessParsed.method)
        assertEquals("/ws", vmessParsed.path)
        assertEquals("cdn.example.org", vmessParsed.sni)
        assertEquals(
            "aabbccddeeff00112233445566778899aabbccddeeff00112233445566778899",
            vmessParsed.pinnedPeerCertSha256
        )
        assertEquals("verify.example.org", vmessParsed.verifyPeerCertByName)
        assertEquals(false, vmessParsed.allowInsecure)

        val trojan = ParsedProxyConfig(
            name = "TR gRPC",
            protocol = ProfileProtocol.TROJAN,
            address = "2001:db8::1",
            port = 443,
            userIdOrPass = "p@ss:word!",
            transport = "grpc",
            serviceName = "svc",
            authority = "auth.example.com",
            security = "tls",
            sni = "tr.example.com",
            rawConfig = ""
        )
        val trojanLink = ShareLinkParser.toShareLink(trojan)
        assertTrue(trojanLink.contains("[2001:db8::1]:443"))
        val trojanParsed = ShareLinkParser.parse(trojanLink).getOrThrow()
        assertEquals("2001:db8::1", trojanParsed.address)
        assertEquals("p@ss:word!", trojanParsed.userIdOrPass)
        assertEquals("grpc", trojanParsed.transport)
        assertEquals("svc", trojanParsed.serviceName)
        assertEquals("auth.example.com", trojanParsed.authority)

        val ss = ParsedProxyConfig(
            name = "SS Node",
            protocol = ProfileProtocol.SHADOWSOCKS,
            address = "ss.example.com",
            port = 8388,
            userIdOrPass = "secret",
            method = "2022-blake3-aes-128-gcm",
            rawConfig = ""
        )
        val ssParsed = ShareLinkParser.parse(ShareLinkParser.toShareLink(ss)).getOrThrow()
        assertEquals("2022-blake3-aes-128-gcm", ssParsed.method)
        assertEquals("secret", ssParsed.userIdOrPass)
        assertEquals("SS Node", ssParsed.name)
    }

    @Test
    fun extractsFormConfigFromSimpleFlatAndLegacyJsonAndSkipsComplex() {
        val flatJson = """
            {
              "remarks": "Flat VLESS",
              "outbounds": [
                {
                  "tag": "proxy",
                  "protocol": "vless",
                  "settings": {
                    "address": "flat.example.com",
                    "port": 443,
                    "id": "11111111-2222-3333-4444-555555555555",
                    "encryption": "none",
                    "flow": "xtls-rprx-vision"
                  },
                  "streamSettings": {
                    "network": "tcp",
                    "security": "reality",
                    "realitySettings": {
                      "serverName": "example.com",
                      "publicKey": "PK",
                      "shortId": "11",
                      "fingerprint": "firefox"
                    }
                  }
                },
                { "tag": "direct", "protocol": "freedom" },
                { "tag": "block", "protocol": "blackhole" }
              ]
            }
        """.trimIndent()
        val flatParsed = ShareLinkParser.extractFormConfig(flatJson)
        assertNotNull(flatParsed)
        assertEquals("Flat VLESS", flatParsed!!.name)
        assertEquals("flat.example.com", flatParsed.address)
        assertEquals("xtls-rprx-vision", flatParsed.flow)
        assertEquals("reality", flatParsed.security)
        assertEquals("PK", flatParsed.publicKey)
        assertEquals("firefox", flatParsed.fingerprint)

        // Also verifies parseRawJson reads flat settings address/port
        val rawSummary = ShareLinkParser.parse(flatJson).getOrThrow()
        assertEquals("flat.example.com", rawSummary.address)
        assertEquals(443, rawSummary.port)

        val legacyJson = """
            {
              "outbounds": [
                {
                  "tag": "proxy",
                  "protocol": "trojan",
                  "settings": {
                    "servers": [{ "address": "leg.example.com", "port": 8443, "password": "pw" }]
                  },
                  "streamSettings": {
                    "network": "ws",
                    "security": "tls",
                    "wsSettings": { "path": "/t", "headers": { "Host": "cdn.leg.com" } },
                    "tlsSettings": { "serverName": "cdn.leg.com", "alpn": ["h2", "http/1.1"] }
                  }
                }
              ]
            }
        """.trimIndent()
        val legacyParsed = ShareLinkParser.extractFormConfig(legacyJson, fallbackName = "Fallback")
        assertNotNull(legacyParsed)
        assertEquals(ProfileProtocol.TROJAN, legacyParsed!!.protocol)
        assertEquals("Fallback", legacyParsed.name)
        assertEquals("leg.example.com", legacyParsed.address)
        assertEquals(8443, legacyParsed.port)
        assertEquals("cdn.leg.com", legacyParsed.host)
        assertEquals("/t", legacyParsed.path)
        assertEquals("h2,http/1.1", legacyParsed.alpn)

        val complexMultiProxy = """
            {
              "outbounds": [
                { "tag": "p1", "protocol": "vless", "settings": { "address": "a.com", "port": 443, "id": "1" } },
                { "tag": "p2", "protocol": "trojan", "settings": { "address": "b.com", "port": 443, "password": "2" } }
              ]
            }
        """.trimIndent()
        assertNull(ShareLinkParser.extractFormConfig(complexMultiProxy))
    }

    @Test
    fun parsesAndValidatesPinnedCertSha256AndVerifyName() {
        val upperColonHash = "01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF"
        val expectedHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        assertTrue(ShareLinkParser.isValidPinnedCertSha256(""))
        assertTrue(ShareLinkParser.isValidPinnedCertSha256(upperColonHash))
        assertTrue(!ShareLinkParser.isValidPinnedCertSha256("abcd"))
        assertTrue(!ShareLinkParser.isValidPinnedCertSha256("z".repeat(64)))

        val link = "vless://11111111-2222-3333-4444-555555555555@example.com:443" +
            "?encryption=none&security=tls&sni=example.com&pcs=$upperColonHash&vcn=alt.example.com&allowInsecure=1#Pinned"
        val parsed = ShareLinkParser.parse(link).getOrThrow()
        assertEquals(expectedHex, parsed.pinnedPeerCertSha256)
        assertEquals("alt.example.com", parsed.verifyPeerCertByName)
        assertEquals(true, parsed.allowInsecure)

        val serialized = ShareLinkParser.toShareLink(parsed)
        assertTrue(serialized.contains("pcs=$expectedHex"))
        assertTrue(serialized.contains("vcn=alt.example.com"))
        assertTrue(!serialized.contains("allowInsecure"))
    }
}
