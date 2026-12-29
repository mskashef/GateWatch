package com.mskashef.gatewatch.data

import android.content.Context
import com.mskashef.gatewatch.core.AppLanguage
import com.mskashef.gatewatch.core.CalendarType
import com.mskashef.gatewatch.core.LocaleManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    AMOLED("amoled");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class CaptureMode(val key: String) {
    ALL_APPS("all_apps"),
    SINGLE_APP("single_app");

    companion object {
        fun fromKey(key: String?): CaptureMode =
            entries.firstOrNull { it.key == key } ?: ALL_APPS
    }
}

enum class ProxyMode(val key: String) {
    DIRECT("direct"),
    BUILTIN_XRAY("builtin_xray"),
    EXTERNAL_SOCKS5("external_socks5");

    companion object {
        fun fromKey(key: String?, legacyExternalEnabled: Boolean): ProxyMode =
            entries.firstOrNull { it.key == key }
                ?: if (legacyExternalEnabled) EXTERNAL_SOCKS5 else DIRECT
    }
}

data class AppSettings(
    val language: AppLanguage,
    val themeMode: ThemeMode,
    val dynamicColor: Boolean,
    val calendarType: CalendarType,
    val captureMode: CaptureMode,
    val targetPackage: String?,
    val targetAppName: String?,
    val retentionDays: Int,
    val tlsInspectionEnabled: Boolean,
    val inspectionPackages: Set<String>,
    val maskSensitiveHeaders: Boolean,
    // Firewall (local, no root)
    val firewallEnabled: Boolean,
    val blockTrackersEnabled: Boolean,
    val blockedCategories: Set<String>,
    val blockedPackages: Set<String>,
    val blockedDomains: Set<String>,
    // Optional upstream SOCKS5 proxy chaining (e.g. v2rayNG / NekoBox / Clash)
    val proxyMode: ProxyMode,
    val activeProfileId: Long,
    val builtinSocksPort: Int,
    val upstreamProxyEnabled: Boolean,
    val upstreamProxyHost: String,
    val upstreamProxyPort: Int,
    val upstreamProxyUser: String,
    val upstreamProxyPass: String,
    val upstreamProxyAppPackage: String?,
    val autoScrollConnections: Boolean,
    // Traffic metadata logging (opt-in, decoupled from VPN & Firewall)
    val trafficLoggingEnabled: Boolean,
    // Phase 3: Smart Routing, DNS, Xray tuning, and per-app Direct bypass
    val bypassLan: Boolean,
    val bypassIran: Boolean,
    val customDirectRules: Set<String>,
    val customProxyRules: Set<String>,
    val customBlockRules: Set<String>,
    val remoteDns: String,
    val domesticDns: String,
    val fakeDnsEnabled: Boolean,
    val fragmentEnabled: Boolean,
    val muxEnabled: Boolean,
    val allowInsecureGlobal: Boolean,
    val directPackages: Set<String>,
    // Phase 4: LAN sharing
    val allowLanEnabled: Boolean,
    // Always-on Firewall mode: main VPN toggle switches between Proxy (Xray/External) and Direct
    val alwaysOnFirewallMode: Boolean,
    val lastProxyMode: ProxyMode,
    // Remember last selected group/subscription tab in ServersScreen (-1 = All, 0 = Manual, >0 = subId)
    val lastServersGroupId: Long
)

class AppSettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun read(): AppSettings {
        val savedLang = prefs.getString(KEY_LANGUAGE, null)
        val language = if (savedLang != null) {
            AppLanguage.fromCode(savedLang)
        } else {
            LocaleManager.resolveInitialLanguage(appContext)
        }
        val rawInspectSet = prefs.getStringSet(KEY_INSPECTION_PACKAGES, null)
        val savedTargetPkg = prefs.getString(KEY_TARGET_PKG, null)
        val inspectionPackages = when {
            rawInspectSet != null -> rawInspectSet.toSet()
            !savedTargetPkg.isNullOrBlank() -> setOf(savedTargetPkg)
            else -> emptySet()
        }
        val blockTrackersLegacy = prefs.getBoolean(KEY_BLOCK_TRACKERS, false)
        val rawCategories = prefs.getStringSet(KEY_BLOCKED_CATEGORIES, null)
        val blockedCategories = when {
            rawCategories != null -> rawCategories.toSet()
            blockTrackersLegacy -> setOf("ADS", "TRACKER", "TELEMETRY")
            else -> emptySet()
        }
        return AppSettings(
            language = language,
            themeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME, null)),
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, true),
            calendarType = CalendarType.fromKey(prefs.getString(KEY_CALENDAR, null)),
            captureMode = CaptureMode.fromKey(prefs.getString(KEY_CAPTURE_MODE, null)),
            targetPackage = savedTargetPkg,
            targetAppName = prefs.getString(KEY_TARGET_NAME, null),
            retentionDays = prefs.getInt(KEY_RETENTION_DAYS, 14).coerceIn(1, 365),
            tlsInspectionEnabled = prefs.getBoolean(KEY_TLS_INSPECTION, false),
            inspectionPackages = inspectionPackages,
            maskSensitiveHeaders = prefs.getBoolean(KEY_MASK_HEADERS, true),
            firewallEnabled = prefs.getBoolean(KEY_FIREWALL_ENABLED, true),
            blockTrackersEnabled = TRACKER_CATS.all { it in blockedCategories },
            blockedCategories = blockedCategories,
            blockedPackages = prefs.getStringSet(KEY_BLOCKED_PACKAGES, emptySet())?.toSet() ?: emptySet(),
            blockedDomains = prefs.getStringSet(KEY_BLOCKED_DOMAINS, emptySet())
                ?.map { it.trim().lowercase() }
                ?.filter { it.isNotEmpty() }
                ?.toSet() ?: emptySet(),
            upstreamProxyEnabled = prefs.getBoolean(KEY_UPSTREAM_ENABLED, false),
            proxyMode = ProxyMode.fromKey(
                prefs.getString(KEY_PROXY_MODE, null),
                prefs.getBoolean(KEY_UPSTREAM_ENABLED, false)
            ),
            activeProfileId = prefs.getLong(KEY_ACTIVE_PROFILE_ID, 0L),
            builtinSocksPort = prefs.getInt(KEY_BUILTIN_SOCKS_PORT, 10818).coerceIn(1024, 65535),
            upstreamProxyHost = prefs.getString(KEY_UPSTREAM_HOST, "127.0.0.1") ?: "127.0.0.1",
            upstreamProxyPort = prefs.getInt(KEY_UPSTREAM_PORT, 10808).coerceIn(1, 65535),
            upstreamProxyUser = prefs.getString(KEY_UPSTREAM_USER, "") ?: "",
            upstreamProxyPass = prefs.getString(KEY_UPSTREAM_PASS, "") ?: "",
            upstreamProxyAppPackage = prefs.getString(KEY_UPSTREAM_APP_PKG, null)?.ifBlank { null },
            autoScrollConnections = prefs.getBoolean(KEY_AUTO_SCROLL_CONNECTIONS, false),
            trafficLoggingEnabled = prefs.getBoolean(KEY_TRAFFIC_LOGGING, false),
            bypassLan = prefs.getBoolean(KEY_BYPASS_LAN, true),
            bypassIran = prefs.getBoolean(KEY_BYPASS_IRAN, true),
            customDirectRules = prefs.getStringSet(KEY_DIRECT_RULES, emptySet())?.toSet() ?: emptySet(),
            customProxyRules = prefs.getStringSet(KEY_PROXY_RULES, emptySet())?.toSet() ?: emptySet(),
            customBlockRules = prefs.getStringSet(KEY_BLOCK_RULES, emptySet())?.toSet() ?: emptySet(),
            remoteDns = prefs.getString(KEY_REMOTE_DNS, "https://1.1.1.1/dns-query")?.ifBlank { "https://1.1.1.1/dns-query" } ?: "https://1.1.1.1/dns-query",
            domesticDns = prefs.getString(KEY_DOMESTIC_DNS, "223.5.5.5")?.ifBlank { "223.5.5.5" } ?: "223.5.5.5",
            fakeDnsEnabled = prefs.getBoolean(KEY_FAKE_DNS, false),
            fragmentEnabled = prefs.getBoolean(KEY_FRAGMENT, false),
            muxEnabled = prefs.getBoolean(KEY_MUX, false),
            allowInsecureGlobal = prefs.getBoolean(KEY_ALLOW_INSECURE, false),
            directPackages = prefs.getStringSet(KEY_DIRECT_PACKAGES, emptySet())?.toSet() ?: emptySet(),
            allowLanEnabled = prefs.getBoolean(KEY_ALLOW_LAN, false),
            alwaysOnFirewallMode = prefs.getBoolean(KEY_ALWAYS_ON_FIREWALL, false),
            lastProxyMode = ProxyMode.fromKey(
                prefs.getString(KEY_LAST_PROXY_MODE, null),
                false
            ).takeIf { it != ProxyMode.DIRECT } ?: ProxyMode.BUILTIN_XRAY,
            lastServersGroupId = prefs.getLong(KEY_LAST_SERVERS_GROUP_ID, -1L)
        )
    }

    private fun update(block: android.content.SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
        _settings.value = read()
    }

    fun setLanguage(language: AppLanguage) = update {
        putString(KEY_LANGUAGE, language.code)
    }

    fun setThemeMode(mode: ThemeMode) = update {
        putString(KEY_THEME, mode.key)
    }

    fun setDynamicColor(enabled: Boolean) = update {
        putBoolean(KEY_DYNAMIC_COLOR, enabled)
    }

    fun setCalendarType(type: CalendarType) = update {
        putString(KEY_CALENDAR, type.key)
    }

    fun setCaptureMode(mode: CaptureMode) = update {
        putString(KEY_CAPTURE_MODE, mode.key)
    }

    fun setTargetApp(packageName: String?, appName: String?) = update {
        putString(KEY_TARGET_PKG, packageName)
        putString(KEY_TARGET_NAME, appName)
    }

    fun setRetentionDays(days: Int) = update {
        putInt(KEY_RETENTION_DAYS, days.coerceIn(1, 365))
    }

    fun setTlsInspectionEnabled(enabled: Boolean) = update {
        putBoolean(KEY_TLS_INSPECTION, enabled)
    }

    fun setInspectionPackages(packages: Set<String>) = update {
        putStringSet(KEY_INSPECTION_PACKAGES, packages.toSet())
    }

    fun toggleInspectionPackage(pkg: String) {
        val current = _settings.value.inspectionPackages.toMutableSet()
        if (!current.add(pkg)) {
            current.remove(pkg)
        }
        setInspectionPackages(current)
    }

    fun setMaskSensitiveHeaders(enabled: Boolean) = update {
        putBoolean(KEY_MASK_HEADERS, enabled)
    }

    fun setFirewallEnabled(enabled: Boolean) = update {
        putBoolean(KEY_FIREWALL_ENABLED, enabled)
    }

    fun setBlockTrackersEnabled(enabled: Boolean) {
        val current = _settings.value.blockedCategories.toMutableSet()
        if (enabled) {
            current.addAll(TRACKER_CATS)
        } else {
            current.removeAll(TRACKER_CATS)
        }
        update {
            putBoolean(KEY_BLOCK_TRACKERS, enabled)
            putStringSet(KEY_BLOCKED_CATEGORIES, current)
        }
    }

    fun setCategoryBlocked(categoryLabel: String, blocked: Boolean) {
        val current = _settings.value.blockedCategories.toMutableSet()
        if (blocked) current.add(categoryLabel) else current.remove(categoryLabel)
        update {
            putStringSet(KEY_BLOCKED_CATEGORIES, current)
            putBoolean(KEY_BLOCK_TRACKERS, TRACKER_CATS.all { it in current })
        }
    }

    fun toggleBlockedPackage(pkg: String) {
        val current = _settings.value.blockedPackages.toMutableSet()
        if (!current.add(pkg)) current.remove(pkg)
        update { putStringSet(KEY_BLOCKED_PACKAGES, current) }
    }

    fun setBlockedPackages(packages: Set<String>) = update {
        putStringSet(KEY_BLOCKED_PACKAGES, packages.toSet())
    }

    fun addBlockedDomain(domain: String) {
        val normalized = normalizeDomain(domain) ?: return
        val current = _settings.value.blockedDomains.toMutableSet()
        current.add(normalized)
        update { putStringSet(KEY_BLOCKED_DOMAINS, current) }
    }

    fun removeBlockedDomain(domain: String) {
        val normalized = domain.trim().lowercase()
        val current = _settings.value.blockedDomains.toMutableSet()
        current.remove(normalized)
        update { putStringSet(KEY_BLOCKED_DOMAINS, current) }
    }

    fun toggleBlockedDomain(domain: String): Boolean {
        val normalized = normalizeDomain(domain) ?: return false
        val current = _settings.value.blockedDomains.toMutableSet()
        val added = current.add(normalized)
        if (!added) current.remove(normalized)
        update { putStringSet(KEY_BLOCKED_DOMAINS, current) }
        return added
    }

    fun setUpstreamProxy(
        enabled: Boolean,
        host: String,
        port: Int,
        user: String,
        pass: String,
        appPackage: String?
    ) = update {
        putBoolean(KEY_UPSTREAM_ENABLED, enabled)
        putString(KEY_PROXY_MODE, if (enabled) ProxyMode.EXTERNAL_SOCKS5.key else ProxyMode.DIRECT.key)
        putString(KEY_UPSTREAM_HOST, host.trim().ifEmpty { "127.0.0.1" })
        putInt(KEY_UPSTREAM_PORT, port.coerceIn(1, 65535))
        putString(KEY_UPSTREAM_USER, user.trim())
        putString(KEY_UPSTREAM_PASS, pass)
        putString(KEY_UPSTREAM_APP_PKG, appPackage?.ifBlank { null })
    }

    fun setProxyMode(mode: ProxyMode) = update {
        putString(KEY_PROXY_MODE, mode.key)
        putBoolean(KEY_UPSTREAM_ENABLED, mode == ProxyMode.EXTERNAL_SOCKS5)
        if (mode != ProxyMode.DIRECT) {
            putString(KEY_LAST_PROXY_MODE, mode.key)
        }
    }

    fun setActiveProfileId(profileId: Long) = update {
        putLong(KEY_ACTIVE_PROFILE_ID, profileId)
    }

    fun setBuiltinSocksPort(port: Int) = update {
        putInt(KEY_BUILTIN_SOCKS_PORT, port.coerceIn(1024, 65535))
    }

    fun setAutoScrollConnections(enabled: Boolean) = update {
        putBoolean(KEY_AUTO_SCROLL_CONNECTIONS, enabled)
    }

    fun setTrafficLoggingEnabled(enabled: Boolean) = update {
        putBoolean(KEY_TRAFFIC_LOGGING, enabled)
    }

    fun setBypassLan(enabled: Boolean) = update {
        putBoolean(KEY_BYPASS_LAN, enabled)
    }

    fun setBypassIran(enabled: Boolean) = update {
        putBoolean(KEY_BYPASS_IRAN, enabled)
    }

    fun addRoutingRule(target: String, rule: String) {
        val clean = rule.trim().lowercase()
        if (clean.isEmpty() || clean.contains(' ')) return
        val key = when (target) {
            "direct" -> KEY_DIRECT_RULES
            "proxy" -> KEY_PROXY_RULES
            else -> KEY_BLOCK_RULES
        }
        val current = (prefs.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf())
        current.add(clean)
        update { putStringSet(key, current) }
    }

    fun removeRoutingRule(target: String, rule: String) {
        val key = when (target) {
            "direct" -> KEY_DIRECT_RULES
            "proxy" -> KEY_PROXY_RULES
            else -> KEY_BLOCK_RULES
        }
        val current = (prefs.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf())
        current.remove(rule)
        update { putStringSet(key, current) }
    }

    fun setDnsSettings(remoteDns: String, domesticDns: String, fakeDns: Boolean) = update {
        putString(KEY_REMOTE_DNS, remoteDns.trim().ifEmpty { "https://1.1.1.1/dns-query" })
        putString(KEY_DOMESTIC_DNS, domesticDns.trim().ifEmpty { "223.5.5.5" })
        putBoolean(KEY_FAKE_DNS, fakeDns)
    }

    fun setFragmentEnabled(enabled: Boolean) = update {
        putBoolean(KEY_FRAGMENT, enabled)
    }

    fun setMuxEnabled(enabled: Boolean) = update {
        putBoolean(KEY_MUX, enabled)
    }

    fun setAllowInsecureGlobal(enabled: Boolean) = update {
        putBoolean(KEY_ALLOW_INSECURE, enabled)
    }

    fun setDirectPackages(packages: Set<String>) = update {
        putStringSet(KEY_DIRECT_PACKAGES, packages.toSet())
    }

    fun setAllowLanEnabled(enabled: Boolean) = update {
        putBoolean(KEY_ALLOW_LAN, enabled)
    }

    fun setAlwaysOnFirewallMode(enabled: Boolean) = update {
        putBoolean(KEY_ALWAYS_ON_FIREWALL, enabled)
    }

    fun setLastServersGroupId(groupId: Long) = update {
        putLong(KEY_LAST_SERVERS_GROUP_ID, groupId)
    }

    private fun normalizeDomain(raw: String): String? {
        val clean = raw.trim().lowercase().removePrefix("*.").trimEnd('.')
        return clean.takeIf { it.isNotEmpty() && !it.contains(' ') }
    }

    companion object {
        private const val PREFS_NAME = "gatewatch_settings"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_CALENDAR = "calendar_type"
        private const val KEY_CAPTURE_MODE = "capture_mode"
        private const val KEY_TARGET_PKG = "target_package"
        private const val KEY_TARGET_NAME = "target_app_name"
        private const val KEY_RETENTION_DAYS = "retention_days"
        private const val KEY_TLS_INSPECTION = "tls_inspection_enabled"
        private const val KEY_INSPECTION_PACKAGES = "inspection_packages"
        private const val KEY_MASK_HEADERS = "mask_sensitive_headers"
        private const val KEY_FIREWALL_ENABLED = "firewall_enabled"
        private const val KEY_BLOCK_TRACKERS = "block_trackers_enabled"
        private const val KEY_BLOCKED_CATEGORIES = "blocked_categories"
        private const val KEY_BLOCKED_PACKAGES = "blocked_packages"
        private val TRACKER_CATS = setOf("ADS", "TRACKER", "TELEMETRY")
        private const val KEY_BLOCKED_DOMAINS = "blocked_domains"
        private const val KEY_PROXY_MODE = "proxy_mode"
        private const val KEY_ACTIVE_PROFILE_ID = "active_profile_id"
        private const val KEY_BUILTIN_SOCKS_PORT = "builtin_socks_port"
        private const val KEY_UPSTREAM_ENABLED = "upstream_proxy_enabled"
        private const val KEY_UPSTREAM_HOST = "upstream_proxy_host"
        private const val KEY_UPSTREAM_PORT = "upstream_proxy_port"
        private const val KEY_UPSTREAM_USER = "upstream_proxy_user"
        private const val KEY_UPSTREAM_PASS = "upstream_proxy_pass"
        private const val KEY_UPSTREAM_APP_PKG = "upstream_proxy_app_pkg"
        private const val KEY_AUTO_SCROLL_CONNECTIONS = "auto_scroll_connections"
        private const val KEY_TRAFFIC_LOGGING = "traffic_logging_enabled"
        private const val KEY_BYPASS_LAN = "routing_bypass_lan"
        private const val KEY_BYPASS_IRAN = "routing_bypass_iran"
        private const val KEY_DIRECT_RULES = "routing_direct_rules"
        private const val KEY_PROXY_RULES = "routing_proxy_rules"
        private const val KEY_BLOCK_RULES = "routing_block_rules"
        private const val KEY_REMOTE_DNS = "dns_remote"
        private const val KEY_DOMESTIC_DNS = "dns_domestic"
        private const val KEY_FAKE_DNS = "dns_fake"
        private const val KEY_FRAGMENT = "xray_fragment"
        private const val KEY_MUX = "xray_mux"
        private const val KEY_ALLOW_INSECURE = "xray_allow_insecure"
        private const val KEY_DIRECT_PACKAGES = "routing_direct_packages"
        private const val KEY_ALLOW_LAN = "xray_allow_lan"
        private const val KEY_ALWAYS_ON_FIREWALL = "always_on_firewall_mode"
        private const val KEY_LAST_PROXY_MODE = "last_proxy_mode"
        private const val KEY_LAST_SERVERS_GROUP_ID = "last_servers_group_id"
    }
}
