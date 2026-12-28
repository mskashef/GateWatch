package com.mskashef.gatewatch.inspect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class NetworkParsersTest {
    @Test
    fun dnsParser_parsesQueryAndCompressedResponseWithIpv4() {
        val out = ByteArrayOutputStream()
        // Header: id=0x1234, flags=0x8180 (response, no error), qd=1, an=1, ns=0, ar=0
        out.write(byteArrayOf(0x12, 0x34, 0x81.toByte(), 0x80.toByte(), 0, 1, 0, 1, 0, 0, 0, 0))
        // Question: example.com, type A (1), class IN (1)
        out.write(byteArrayOf(7))
        out.write("example".toByteArray())
        out.write(byteArrayOf(3))
        out.write("com".toByteArray())
        out.write(byteArrayOf(0, 0, 1, 0, 1))
        // Answer: pointer to offset 12 (0xC00C), type A, class IN, ttl=60, rdlen=4, ip=93.184.216.34
        out.write(byteArrayOf(0xC0.toByte(), 0x0C, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 93, 184.toByte(), 216.toByte(), 34))

        val parsed = DnsParser.parse(out.toByteArray(), isTcp = false)
        assertNotNull(parsed)
        assertEquals(0x1234, parsed!!.transactionId)
        assertTrue(parsed.isResponse)
        assertEquals("example.com", parsed.queryDomain)
        assertEquals(listOf("93.184.216.34"), parsed.resolvedIps)
    }

    @Test
    fun dnsParser_handlesTcpLengthPrefix() {
        val msg = ByteArrayOutputStream()
        msg.write(byteArrayOf(0xAB.toByte(), 0xCD.toByte(), 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0))
        msg.write(byteArrayOf(3))
        msg.write("api".toByteArray())
        msg.write(byteArrayOf(7))
        msg.write("example".toByteArray())
        msg.write(byteArrayOf(3))
        msg.write("org".toByteArray())
        msg.write(byteArrayOf(0, 0, 28, 0, 1))
        val raw = msg.toByteArray()

        val framed = ByteArray(2 + raw.size)
        framed[0] = ((raw.size shr 8) and 0xFF).toByte()
        framed[1] = (raw.size and 0xFF).toByte()
        System.arraycopy(raw, 0, framed, 2, raw.size)

        val parsed = DnsParser.parse(framed, isTcp = true)
        assertNotNull(parsed)
        assertFalse(parsed!!.isResponse)
        assertEquals("api.example.org", parsed.queryDomain)
        assertEquals(28, parsed.queryType)
    }

    @Test
    fun dnsParser_rejectsCompressionLoop() {
        // Malicious self-referencing pointer at offset 12 -> 0xC00C
        val bad = byteArrayOf(
            0x00, 0x01, 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0,
            0xC0.toByte(), 0x0C, 0, 1, 0, 1
        )
        assertNull(DnsParser.parse(bad))
    }

    @Test
    fun tlsSniParser_extractsHostnameFromClientHello() {
        val host = "www.wikipedia.org".toByteArray(Charsets.US_ASCII)
        val sniExtBody = ByteArrayOutputStream().apply {
            val entryLen = 1 + 2 + host.size
            write(byteArrayOf(((entryLen shr 8) and 0xFF).toByte(), (entryLen and 0xFF).toByte()))
            write(0) // host_name
            write(byteArrayOf(((host.size shr 8) and 0xFF).toByte(), (host.size and 0xFF).toByte()))
            write(host)
        }.toByteArray()

        val extBlock = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x00, 0x00)) // extension type: server_name
            write(byteArrayOf(((sniExtBody.size shr 8) and 0xFF).toByte(), (sniExtBody.size and 0xFF).toByte()))
            write(sniExtBody)
        }.toByteArray()

        val helloBody = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x03, 0x03)) // TLS 1.2 legacy version
            write(ByteArray(32)) // random
            write(0) // session_id length
            write(byteArrayOf(0x00, 0x02, 0x13, 0x01)) // cipher suites
            write(byteArrayOf(0x01, 0x00)) // compression methods
            write(byteArrayOf(((extBlock.size shr 8) and 0xFF).toByte(), (extBlock.size and 0xFF).toByte()))
            write(extBlock)
        }.toByteArray()

        val handshake = ByteArrayOutputStream().apply {
            write(0x01) // ClientHello
            write(byteArrayOf(((helloBody.size shr 16) and 0xFF).toByte(), ((helloBody.size shr 8) and 0xFF).toByte(), (helloBody.size and 0xFF).toByte()))
            write(helloBody)
        }.toByteArray()

        val record = ByteArrayOutputStream().apply {
            write(0x16) // Handshake
            write(byteArrayOf(0x03, 0x01)) // TLS 1.0 record layer
            write(byteArrayOf(((handshake.size shr 8) and 0xFF).toByte(), (handshake.size and 0xFF).toByte()))
            write(handshake)
        }.toByteArray()

        assertEquals("www.wikipedia.org", TlsSniParser.extractSni(record))
    }

    @Test
    fun tlsSniParser_returnsNullOnNonTls() {
        assertNull(TlsSniParser.extractSni("GET / HTTP/1.1\r\nHost: example.com\r\n\r\n".toByteArray()))
    }

    @Test
    fun httpHostParser_extractsHostWithoutPort() {
        val req = "GET /index.html HTTP/1.1\r\nHost: api.service.local:8080\r\nUser-Agent: test\r\n\r\n"
        assertEquals("api.service.local", HttpHostParser.extractHost(req.toByteArray(Charsets.ISO_8859_1)))
    }
}
