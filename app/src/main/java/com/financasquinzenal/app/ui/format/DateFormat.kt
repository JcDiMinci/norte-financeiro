package com.financasquinzenal.app.ui.format

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SHORT_DAY_MONTH_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT)

fun formatShortDayMonth(dataIso: String): String {
    val parsed = runCatching { LocalDate.parse(dataIso.trim().take(10)) }.getOrNull() ?: return dataIso
    return parsed.format(SHORT_DAY_MONTH_FORMATTER)
}

fun formatShortDay(dataIso: String): String {
    val parsed = runCatching { LocalDate.parse(dataIso.trim().take(10)) }.getOrNull() ?: return dataIso
    return parsed.dayOfMonth.toString().padStart(2, '0')
}
