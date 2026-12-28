package com.mskashef.gatewatch.inspect

enum class DomainCategory(val label: String) {
    ADS("ADS"),
    TRACKER("TRACKER"),
    TELEMETRY("TELEMETRY"),
    PUSH("PUSH"),
    AUTH("AUTH"),
    CDN("CDN"),
    API("API"),
    GENERAL("GENERAL")
}

/**
 * Lightweight, 100% offline domain category classifier to help users understand
 * what kinds of endpoints an app is contacting (ads, trackers, telemetry, push, CDN, etc.).
 */
object DomainClassifier {
    private val ADS_TOKENS = listOf(
        "doubleclick", "googlesyndication", "googleadservices", "admob", "unityads",
        "applovin", "ironsource", "vungle", "inmobi", "chartboost", "adsrvr", "adnxs",
        "criteo", "pubmatic", "rubiconproject", "taboola", "outbrain", "moatads",
        "tapsell", "yektanet", "adivery", "sabavision", "ads."
    )

    private val TRACKER_TOKENS = listOf(
        "appsflyer", "adjust.com", "branch.io", "kochava", "singular.net", "amplitude",
        "mixpanel", "segment.io", "segment.com", "braze", "onesignal", "clever-tap",
        "clevertap", "fullstory", "hotjar", "scorecardresearch", "quantserve",
        "facebook.net", "pixel.", "tracker", "app-measurement", "graph.facebook.com",
        "graph.instagram.com", "logging.", "events.", "collect."
    )

    private val TELEMETRY_TOKENS = listOf(
        "google-analytics", "analytics", "crashlytics", "sentry.io", "bugsnag",
        "firebaseinstallations", "firebaselogging", "appmetrica", "metrika",
        "telemetry", "metrics", "diagnostics", "crash", "stats.", "log.", "report."
    )

    private val PUSH_TOKENS = listOf(
        "mtalk.google.com", "fcm", "push.", "notification", "firebasecloudmessaging",
        "apns", "pushe"
    )

    private val AUTH_TOKENS = listOf(
        "accounts.google", "oauth", "openid", "login.", "auth.", "signin", "sso.",
        "identity."
    )

    private val CDN_TOKENS = listOf(
        "cloudfront", "akamai", "fastly", "cloudflare", "gstatic", "googleusercontent",
        "fbcdn", "cdninstagram", "twimg", "cdn.", "static.", "assets.", "media."
    )

    fun classify(domain: String?): DomainCategory {
        if (domain.isNullOrBlank()) return DomainCategory.GENERAL
        val d = domain.lowercase()
        return when {
            ADS_TOKENS.any { d.contains(it) } -> DomainCategory.ADS
            TRACKER_TOKENS.any { d.contains(it) } -> DomainCategory.TRACKER
            TELEMETRY_TOKENS.any { d.contains(it) } -> DomainCategory.TELEMETRY
            PUSH_TOKENS.any { d.contains(it) } -> DomainCategory.PUSH
            AUTH_TOKENS.any { d.contains(it) } -> DomainCategory.AUTH
            CDN_TOKENS.any { d.contains(it) } -> DomainCategory.CDN
            d.startsWith("api.") || d.contains(".api.") || d.contains("googleapis") -> DomainCategory.API
            else -> DomainCategory.GENERAL
        }
    }

    fun isSuspiciousOrTracking(category: DomainCategory): Boolean =
        category == DomainCategory.ADS ||
            category == DomainCategory.TRACKER ||
            category == DomainCategory.TELEMETRY
}
