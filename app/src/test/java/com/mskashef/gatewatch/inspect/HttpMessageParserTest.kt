package com.mskashef.gatewatch.inspect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class HttpMessageParserTest {
    @Test
    fun parsesAndForwardsPostRequestAndMasksSensitiveHeaders() {
        val raw = (
            "POST /v1/events HTTP/1.1\r\n" +
                "Host: api.example.com\r\n" +
                "Authorization: Bearer secret-token-123\r\n" +
                "Content-Type: application/json\r\n" +
                "Content-Length: 13\r\n" +
                "\r\n" +
                "{\"ok\":true}\r\n"
            ).toByteArray(Charsets.ISO_8859_1)

        val fwd = ByteArrayOutputStream()
        val parsed = HttpMessageParser.readAndForwardRequest(
            BufferedInputStream(ByteArrayInputStream(raw)),
            fwd
        )
        assertNotNull(parsed)
        assertEquals("POST", parsed!!.methodOrVersion)
        assertEquals("/v1/events", parsed.pathOrCode)
        assertTrue(parsed.formatHeaders(maskSensitive = true).contains("masked"))
        assertTrue(!parsed.formatHeaders(maskSensitive = true).contains("secret-token-123"))
        assertTrue(parsed.formatHeaders(maskSensitive = false).contains("secret-token-123"))
        assertTrue(parsed.bodyPreview.contains("ok"))
        assertEquals(raw.size, fwd.size())
    }

    @Test
    fun parsesChunkedJsonResponseCleanly() {
        val raw = (
            "HTTP/1.1 200 OK\r\n" +
                "Content-Type: application/json; charset=utf-8\r\n" +
                "Transfer-Encoding: chunked\r\n" +
                "\r\n" +
                "5\r\nhello\r\n" +
                "6\r\n world\r\n" +
                "0\r\n\r\n"
            ).toByteArray(Charsets.ISO_8859_1)

        val fwd = ByteArrayOutputStream()
        val parsed = HttpMessageParser.readAndForwardResponse(
            BufferedInputStream(ByteArrayInputStream(raw)),
            fwd,
            requestMethod = "GET"
        )
        assertNotNull(parsed)
        assertEquals("200", parsed!!.pathOrCode)
        assertEquals("hello world", parsed.bodyPreview)
        assertEquals(raw.size, fwd.size())
    }
}
