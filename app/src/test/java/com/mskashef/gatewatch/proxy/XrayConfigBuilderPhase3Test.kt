package com.mskashef.gatewatch.proxy

import org.junit.Assert.assertTrue
import org.junit.Test

class XrayConfigBuilderPhase3Test {
    @Test
    fun generatesRoutingDnsFragmentAndMux() {
        val pinHash = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val upperColonHash = pinHash.uppercase().chunked(2).joinToString(":")
        val link = "vless://11111111-2222-3333-4444-555555555555@example.com:443" +
            "?encryption=none&security=tls&sni=example.com&pcs=$upperColonHash&vcn=alt.example.com&allowInsecure=1&type=ws&path=%2Fws#Node"
        val options = XrayBuildOptions(
            bypassLan = true,
            bypassIran = true,
            customDirectRules = setOf("mybank.ir"),
            customProxyRules = setOf("github.com"),
            customBlockRules = setOf("ads.example.com", "1.2.3.4"),
            remoteDns = "https://1.1.1.1/dns-query",
            domesticDns = "223.5.5.5",
            fakeDnsEnabled = true,
            fragmentEnabled = true,
            muxEnabled = true,
            allowInsecureGlobal = true
        )
        val json = XrayConfigBuilder.build(link, socksPort = 10818, options = options).getOrThrow()
        assertTrue(json.contains("\"geoip:private\""))
        assertTrue(json.contains("\"geosite:category-ir\""))
        assertTrue(json.contains("\"geoip:ir\""))
        assertTrue(json.contains("\"domain:mybank.ir\""))
        assertTrue(json.contains("\"domain:github.com\""))
        assertTrue(json.contains("\"domain:ads.example.com\""))
        assertTrue(json.contains("\"1.2.3.4\""))
        assertTrue(json.contains("\"fakedns\""))
        assertTrue(json.contains("\"dialerProxy\": \"fragment\""))
        assertTrue(!json.contains("\"allowInsecure\""))
        assertTrue(json.contains("\"pinnedPeerCertSha256\": \"$pinHash\""))
        assertTrue(json.contains("\"verifyPeerCertByName\": \"alt.example.com\""))
        assertTrue(json.contains("\"concurrency\": 8"))
    }

    @Test
    fun stripsAllowInsecureAndNormalizesPinInRawJson() {
        val raw = """{"outbounds":[{"protocol":"vless","settings":{"address":"a.com","port":443,"id":"11111111-2222-3333-4444-555555555555"},"streamSettings":{"security":"tls","tlsSettings":{"serverName":"a.com","allowInsecure":true,"pinnedPeerCertSha256":"AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99"}}}]}"""
        val formatted = XrayConfigBuilder.validateAndFormatJson(raw).getOrThrow()
        assertTrue(!formatted.contains("\"allowInsecure\""))
        assertTrue(formatted.contains("\"pinnedPeerCertSha256\": \"aabbccddeeff00112233445566778899aabbccddeeff00112233445566778899\""))
    }

    @Test
    fun validatesAndFormatsJson() {
        val raw = """{"outbounds":[{"protocol":"vless","settings":{"vnext":[{"address":"a.com","port":443,"users":[{"id":"11111111-2222-3333-4444-555555555555"}]}]}}]}"""
        val formatted = XrayConfigBuilder.validateAndFormatJson(raw).getOrThrow()
        assertTrue(!formatted.contains("\"vnext\""))
        assertTrue(formatted.contains("\"address\": \"a.com\""))
    }
}
