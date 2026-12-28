package com.mskashef.gatewatch.core

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

enum class AppLanguage(val code: String) {
    PERSIAN("fa"),
    ENGLISH("en");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}

object LocaleManager {
    fun resolveInitialLanguage(context: Context): AppLanguage {
        val sysLang = context.resources.configuration.locales[0]?.language ?: "en"
        return if (sysLang.startsWith("fa", ignoreCase = true)) AppLanguage.PERSIAN else AppLanguage.ENGLISH
    }

    fun wrapContext(base: Context, language: AppLanguage): Context {
        val locale = if (language == AppLanguage.PERSIAN) Locale("fa", "IR") else Locale("en", "US")
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
