package io.github.beppe2880.opencodemobile.feature.settings.usage

import kotlinx.datetime.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal actual fun formatShortDayName(date: LocalDate): String =
    DateTimeFormatter.ofPattern("EEE", Locale.getDefault())
        .format(java.time.LocalDate.of(date.year, date.monthNumber, date.dayOfMonth))
