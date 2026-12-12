package io.github.beppe2880.opencodemobile.core.ui.text

import androidx.compose.runtime.Composable
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

actual fun formatInteger(value: Long): String = NumberFormat.getIntegerInstance().format(value)

/**
 * Abbreviated relative spans like Android's `DateUtils` with a minute resolution
 * ("5 min ago", "in 2 hours"). Long forms are not localized on desktop yet.
 */
internal actual fun formatRelativeTime(timestamp: Long, now: Long): String {
    val diffMinutes = (now - timestamp) / 60_000L
    val past = diffMinutes >= 0
    val minutes = abs(diffMinutes)
    val (value, unit) = when {
        minutes < 60 -> minutes to "min"
        minutes < 60 * 24 -> (minutes / 60) to if (minutes / 60 == 1L) "hour" else "hours"
        else -> (minutes / (60 * 24)) to if (minutes / (60 * 24) == 1L) "day" else "days"
    }
    val span = if (unit.contains("hour") || unit.contains("day")) {
        if (value == 1L) "1 $unit" else "$value $unit"
    } else {
        "$value $unit"
    }
    return if (past) "$span ago" else "in $span"
}

@Composable
actual fun formatFileSize(bytes: Long): String {
    if (bytes < 1000) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1000.0
    var unit = units[0]
    for (next in units) {
        unit = next
        if (value < 1000.0) break
        value /= 1000.0
    }
    val format = NumberFormat.getNumberInstance(Locale.getDefault()).apply {
        maximumFractionDigits = 1
        minimumFractionDigits = 0
    }
    return "${format.format(value)} $unit"
}
