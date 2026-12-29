package com.mskashef.gatewatch.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class SubscriptionParserTest {
    @Test
    fun parsesUserInfoHeader() {
        val header = "upload=1024; download=2048; total=1048576; expire=1767225600"
        val info = SubscriptionManager.parseUserInfoHeader(header)
        assertEquals(1024L, info.uploadBytes)
        assertEquals(2048L, info.downloadBytes)
        assertEquals(1048576L, info.totalBytes)
        assertEquals(1767225600_000L, info.expireAtMs)

        val commaHeader = "upload=50, download=100, total=500, expire=1767225600000"
        val info2 = SubscriptionManager.parseUserInfoHeader(commaHeader)
        assertEquals(50L, info2.uploadBytes)
        assertEquals(1767225600_000L, info2.expireAtMs)
    }

    @Test
    fun decodesBase64ProfileHeaders() {
        val encoded = Base64.getEncoder().encodeToString("My Panel VIP".toByteArray(Charsets.UTF_8))
        assertEquals("My Panel VIP", SubscriptionManager.decodeMaybeBase64Header("base64:$encoded"))
        assertEquals("Plain Title", SubscriptionManager.decodeMaybeBase64Header("Plain Title"))
    }

    @Test
    fun parsesBase64SubscriptionBody() {
        val raw = """
            vless://11111111-2222-3333-4444-555555555555@one.example.com:443?type=tcp&security=tls#One
            trojan://secret@two.example.com:443#Two
        """.trimIndent()
        val b64 = Base64.getEncoder().encodeToString(raw.toByteArray(Charsets.UTF_8))
        val parsed = SubscriptionManager.parseBody(b64)
        assertEquals(2, parsed.size)
        assertEquals("One", parsed[0].name)
        assertEquals("Two", parsed[1].name)
        assertTrue(parsed[0].address == "one.example.com")
    }
}
