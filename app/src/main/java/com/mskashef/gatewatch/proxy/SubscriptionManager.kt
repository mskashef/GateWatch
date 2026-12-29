package com.mskashef.gatewatch.proxy

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class SubscriptionUserInfo(
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireAtMs: Long = 0L
)

data class SubscriptionFetchResult(
    val configs: List<ParsedProxyConfig>,
    val userInfo: SubscriptionUserInfo,
    val suggestedTitle: String? = null
)

/**
 * Fetches and parses V2Ray/Xray subscription URLs.
 * Adapted from v2rayNG (GPL-3.0) subscription header & Base64 conventions.
 * Only ever connects to the exact URL explicitly added by the user.
 */
object SubscriptionManager {
    private const val DEFAULT_USER_AGENT = "GateWatch/0.7.0 v2rayNG/1.9"

    suspend fun fetch(
        rawUrl: String,
        userAgent: String = "",
        timeoutMs: Int = 15_000
    ): Result<SubscriptionFetchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val urlStr = rawUrl.trim()
            require(urlStr.startsWith("http://", true) || urlStr.startsWith("https://", true)) {
                "Subscription URL must start with http:// or https://"
            }

            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "GET"
                setRequestProperty("User-Agent", userAgent.ifBlank { DEFAULT_USER_AGENT })
            }

            try {
                val code = conn.responseCode
                require(code in 200..299) { "HTTP $code from subscription server" }

                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val userInfoHeader = conn.getHeaderField("Subscription-Userinfo")
                    ?: conn.getHeaderField("subscription-userinfo")
                val userInfo = parseUserInfoHeader(userInfoHeader)
                val titleHeader = parseProfileTitle(
                    conn.getHeaderField("profile-title") ?: conn.getHeaderField("Profile-Title")
                )

                val configs = parseBody(body)
                require(configs.isNotEmpty()) { "Subscription returned no valid proxy links" }

                SubscriptionFetchResult(
                    configs = configs,
                    userInfo = userInfo,
                    suggestedTitle = titleHeader
                )
            } finally {
                conn.disconnect()
            }
        }
    }

    fun parseBody(rawBody: String): List<ParsedProxyConfig> {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return emptyList()

        // Try direct parsing first (plain text links or JSON)
        val direct = ShareLinkParser.parseBatch(trimmed)
        if (direct.isNotEmpty()) return direct

        // Fallback: Base64-encoded subscription list (standard v2rayN/v2rayNG format)
        val decoded = runCatching { ShareLinkParser.decodeBase64Flexible(trimmed) }.getOrNull()
        if (!decoded.isNullOrBlank()) {
            return ShareLinkParser.parseBatch(decoded)
        }
        return emptyList()
    }

    /**
     * Parses `Subscription-Userinfo: upload=123; download=456; total=789; expire=1700000000`.
     */
    fun parseUserInfoHeader(header: String?): SubscriptionUserInfo {
        if (header.isNullOrBlank()) return SubscriptionUserInfo()
        var upload = 0L
        var download = 0L
        var total = 0L
        var expireSec = 0L
        for (part in header.split(';')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val key = part.substring(0, eq).trim().lowercase()
            val value = part.substring(eq + 1).trim().toLongOrNull() ?: continue
            when (key) {
                "upload" -> upload = value.coerceAtLeast(0L)
                "download" -> download = value.coerceAtLeast(0L)
                "total" -> total = value.coerceAtLeast(0L)
                "expire" -> expireSec = value.coerceAtLeast(0L)
            }
        }
        return SubscriptionUserInfo(
            uploadBytes = upload,
            downloadBytes = download,
            totalBytes = total,
            expireAtMs = if (expireSec > 0L) expireSec * 1000L else 0L
        )
    }

    private fun parseProfileTitle(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val trimmed = header.trim()
        return if (trimmed.startsWith("base64:", ignoreCase = true)) {
            runCatching {
                ShareLinkParser.decodeBase64Flexible(trimmed.substringAfter(':')).trim()
            }.getOrNull()?.ifBlank { null }
        } else {
            trimmed.ifBlank { null }
        }
    }
}
