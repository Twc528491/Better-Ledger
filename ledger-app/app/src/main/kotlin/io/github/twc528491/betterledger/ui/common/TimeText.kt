package io.github.twc528491.betterledger.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.util.DateLabels
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val ClockFormat = DateTimeFormatter.ofPattern("HH:mm")

/** “今天 21:23”“昨天 21:23”“12月3日 21:23”，不是今年的带年份。 */
@Composable
fun recentTimeText(epochMs: Long): String {
    val zone = ZoneId.systemDefault()
    val at = Instant.ofEpochMilli(epochMs).atZone(zone)
    val today = LocalDate.now(zone)
    val day = when (at.toLocalDate()) {
        today -> stringResource(R.string.label_today)
        today.minusDays(1) -> stringResource(R.string.label_yesterday)
        else -> DateLabels.shortDate(at.toLocalDate(), today, LocalConfiguration.current.locales[0])
    }
    return day + " " + ClockFormat.format(at)
}

/** “2026年10月15日 09:00”；[zone] 与手机不同时在后面写出时区。 */
@Composable
fun dateTimeText(at: ZonedDateTime, withTime: Boolean = true): String {
    val locale = LocalConfiguration.current.locales[0]
    val date = DateLabels.shortDate(at.toLocalDate(), LocalDate.now(at.zone), locale)
    val text = if (withTime) date + " " + ClockFormat.format(at) else date
    return if (at.zone == ZoneId.systemDefault()) text else stringResource(R.string.text_with_zone, text, at.zone.id)
}
