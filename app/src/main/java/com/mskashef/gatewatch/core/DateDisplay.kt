package com.mskashef.gatewatch.core

import android.icu.text.DateFormat
import android.icu.util.ULocale
import java.util.Date

enum class CalendarType(val key: String) {
    GREGORIAN("gregorian"),
    SOLAR_HIJRI("persian");

    companion object {
        fun fromKey(key: String?): CalendarType =
            entries.firstOrNull { it.key == key } ?: GREGORIAN
    }
}

/** Presentation-only date formatter. Stored timestamps always remain epoch millis. */
object DateDisplay {
    private fun uLocale(language: AppLanguage, calendar: CalendarType): ULocale {
        val langTag = if (language == AppLanguage.PERSIAN) "fa_IR" else "en_US"
        return ULocale("$langTag@calendar=${calendar.key}")
    }

    fun formatDateTime(
        epochMs: Long,
        language: AppLanguage,
        calendar: CalendarType,
        includeSeconds: Boolean = true
    ): String {
        if (epochMs <= 0L) return "—"
        val timeStyle = if (includeSeconds) DateFormat.MEDIUM else DateFormat.SHORT
        return DateFormat
            .getDateTimeInstance(DateFormat.MEDIUM, timeStyle, uLocale(language, calendar))
            .format(Date(epochMs))
    }

    fun formatDate(
        epochMs: Long,
        language: AppLanguage,
        calendar: CalendarType
    ): String {
        if (epochMs <= 0L) return "—"
        return DateFormat
            .getDateInstance(DateFormat.MEDIUM, uLocale(language, calendar))
            .format(Date(epochMs))
    }

    fun formatTime(
        epochMs: Long,
        language: AppLanguage,
        calendar: CalendarType,
        includeSeconds: Boolean = true
    ): String {
        if (epochMs <= 0L) return "—"
        val timeStyle = if (includeSeconds) DateFormat.MEDIUM else DateFormat.SHORT
        return DateFormat
            .getTimeInstance(timeStyle, uLocale(language, calendar))
            .format(Date(epochMs))
    }
}
