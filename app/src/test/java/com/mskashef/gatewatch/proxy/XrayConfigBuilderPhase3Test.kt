package com.mskashef.gatewatch.proxy

import org.junit.Assert.assertTrue
import org.junit.Test

class XrayConfigBuilderPhase3Test {
    @Test
    fun generatesRoutingDnsFragmentAndMux() {
        val link = "vless://11111111-2222-3333-4444-555555555555@example.com:443" +
            "?encryption=none&security=tls&sni=example.com&type=ws&path=%2Fws#Node"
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
        assertTrue(json.contains("\"allowInsecure\": true"))
        assertTrue(json.contains("\"concurrency\": 8"))
    }

    @Test
    fun validatesAndFormatsJson() {
        val raw = """{"outbounds":[{"protocol":"vless","settings":{"vnext":[{"address":"a.com","port":443,"users":[{"id":"11111111-2222-3333-4444-555555555555"}]}]}}]}"""
        val formatted = XrayConfigBuilder.validateAndFormatJson(raw).getOrThrow()
        assertTrue(!formatted.contains("\"vnext\""))
        assertTrue(formatted.contains("\"address\": \"a.com\""))
    }
}
