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
    val suggestedTitle: String? = null,
    val updateIntervalHours: Int = 0,
    val webPageUrl: String? = null,
    val supportUrl: String? = null,
    val announce: String? = null
)

/**
 * Fetches and parses V2Ray/Xray subscription URLs including rich metadata headers
 * (`Subscription-Userinfo`, `profile-title`, `profile-update-interval`, `profile-web-page-url`,
 * `support-url`, `announce`). Adapted from v2rayNG (GPL-3.0) conventions.
 * Only ever connects to the exact URL explicitly added by the user.
 */
object SubscriptionManager {
    private const val DEFAULT_USER_AGENT = "GateWatch/0.7.4 v2rayNG/1.9"
    private const val MAX_REDIRECTS = 5

    suspend fun fetch(
        rawUrl: String,
        userAgent: String = "",
        timeoutMs: Int = 15_000
    ): Result<SubscriptionFetchResult> = withContext(Dispatchers.IO) {
        runCatching {
            var currentUrl = rawUrl.trim()
            require(currentUrl.startsWith("http://", true) || currentUrl.startsWith("https://", true)) {
                "Subscription URL must start with http:// or https://"
            }

            var redirects = 0
            while (true) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false // handle cross-protocol http <-> https cleanly
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", userAgent.ifBlank { DEFAULT_USER_AGENT })
                    setRequestProperty("Accept", "*/*")
                }
                try {
                    val code = conn.responseCode
                    if (code in listOf(301, 302, 303, 307, 308)) {
                        val location = findHeaderIgnoreCase(conn.headerFields, "Location")
                        require(!location.isNullOrBlank() && redirects < MAX_REDIRECTS) {
                            "Invalid redirect from subscription server"
                        }
                        currentUrl = URL(URL(currentUrl), location).toString()
                        redirects++
                        continue
                    }

                    require(code in 200..299) { "HTTP $code from subscription server" }

                    val headers = conn.headerFields
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val userInfo = parseUserInfoHeader(findHeaderIgnoreCase(headers, "subscription-userinfo"))
                    val titleHeader = decodeMaybeBase64Header(findHeaderIgnoreCase(headers, "profile-title"))
                    val intervalHours = findHeaderIgnoreCase(headers, "profile-update-interval")
                        ?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                    val webPageUrl = findHeaderIgnoreCase(headers, "profile-web-page-url")
                        ?.trim()?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                    val supportUrl = findHeaderIgnoreCase(headers, "support-url")
                        ?.trim()?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                    val announce = decodeMaybeBase64Header(findHeaderIgnoreCase(headers, "announce"))

                    val configs = parseBody(body)
                    require(configs.isNotEmpty()) { "Subscription returned no valid proxy links" }

                    return@runCatching SubscriptionFetchResult(
                        configs = configs,
                        userInfo = userInfo,
                        suggestedTitle = titleHeader,
                        updateIntervalHours = intervalHours,
                        webPageUrl = webPageUrl,
                        supportUrl = supportUrl,
                        announce = announce
                    )
                } finally {
                    conn.disconnect()
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("Unreachable")
        }
    }

    private fun findHeaderIgnoreCase(headers: Map<String?, List<String>>, target: String): String? {
        for ((k, values) in headers) {
            if (k != null && k.equals(target, ignoreCase = true)) {
                return values.firstOrNull { !it.isNullOrBlank() }
            }
        }
        return null
    }

    fun parseBody(rawBody: String): List<ParsedProxyConfig> {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return emptyList()

        val direct = ShareLinkParser.parseBatch(trimmed)
        if (direct.isNotEmpty()) return direct

        val decoded = runCatching { ShareLinkParser.decodeBase64Flexible(trimmed) }.getOrNull()
        if (!decoded.isNullOrBlank()) {
            return ShareLinkParser.parseBatch(decoded)
        }
        return emptyList()
    }

    /**
     * Parses `Subscription-Userinfo: upload=123; download=456; total=789; expire=1700000000`
     * (handles both `;` and `,` separators and epoch seconds or millis).
     */
    fun parseUserInfoHeader(header: String?): SubscriptionUserInfo {
        if (header.isNullOrBlank()) return SubscriptionUserInfo()
        var upload = 0L
        var download = 0L
        var total = 0L
        var expireRaw = 0L
        for (part in header.split(';', ',')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val key = part.substring(0, eq).trim().lowercase()
            val value = part.substring(eq + 1).trim().toLongOrNull() ?: continue
            when (key) {
                "upload" -> upload = value.coerceAtLeast(0L)
                "download" -> download = value.coerceAtLeast(0L)
                "total" -> total = value.coerceAtLeast(0L)
                "expire" -> expireRaw = value.coerceAtLeast(0L)
            }
        }
        // Panels normally send epoch seconds, occasionally milliseconds
        val expireMs = when {
            expireRaw <= 0L -> 0L
            expireRaw > 10_000_000_000L -> expireRaw
            else -> expireRaw * 1000L
        }
        return SubscriptionUserInfo(
            uploadBytes = upload,
            downloadBytes = download,
            totalBytes = total,
            expireAtMs = expireMs
        )
    }

    fun decodeMaybeBase64Header(header: String?): String? {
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
