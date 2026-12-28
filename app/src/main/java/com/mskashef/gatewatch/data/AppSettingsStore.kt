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
    val maskSensitiveHeaders: Boolean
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
            maskSensitiveHeaders = prefs.getBoolean(KEY_MASK_HEADERS, true)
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
    }
}
