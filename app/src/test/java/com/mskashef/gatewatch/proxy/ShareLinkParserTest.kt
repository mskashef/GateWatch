package com.mskashef.gatewatch.proxy

import com.mskashef.gatewatch.data.ProfileProtocol
import org.junit.Assert.assertEquals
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
}
