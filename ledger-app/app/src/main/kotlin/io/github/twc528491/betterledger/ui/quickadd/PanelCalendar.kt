package io.github.twc528491.betterledger.ui.quickadd

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.twc528491.betterledger.util.DateLabels
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** 月历的格子（纯计算）：周一在最左，月初前面补空格，按整周返回。 */
internal object MonthGrid {
    fun weeks(month: YearMonth): List<List<LocalDate?>> {
        val lead = month.atDay(1).dayOfWeek.value - 1
        val days = List(lead) { null } + (1..month.lengthOfMonth()).map(month::atDay)
        return days.chunked(7).map { week -> week + List(7 - week.size) { null } }
    }
}

/** 面板里的月历；月份由上方标题行切换。周数不同时总高不变，换月不会跳。 */
@Composable
internal fun MonthCalendar(
    month: YearMonth,
    selected: LocalDate,
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val colors = MaterialTheme.colorScheme
    val weeks = remember(month) { MonthGrid.weeks(month) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // 第一列日期的左边与面板其他内容对齐：格子比 40 的底块宽，多出来的一半伸到页边里。
        val side = (24.dp - (maxWidth - 48.dp - 280.dp) / 12).let { if (it < 0.dp) 0.dp else it }
        Column(Modifier.padding(horizontal = side)) {
            Row(Modifier.clearAndSetSemantics {}) {
                DayOfWeek.entries.forEach { day ->
                    Text(
                        DateLabels.weekday(day, locale).removePrefix("周"),
                        Modifier.weight(1f).height(scaledDp(16f, 12f)).padding(top = 6.dp),
                        style = panelText(12, color = colors.onSurfaceVariant),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Column(Modifier.height(GRID_HEIGHT).selectableGroup()) {
                weeks.forEach { week ->
                    Row(Modifier.weight(1f)) {
                        week.forEach { date ->
                            if (date == null) {
                                Box(Modifier.weight(1f))
                            } else {
                                DayCell(date, date == selected, date == today, today, onPick, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    isSelected: Boolean,
    isToday: Boolean,
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val spoken = DateLabels.shortDate(date, today, LocalConfiguration.current.locales[0])
    Box(
        modifier
            .fillMaxHeight()
            .selectable(isSelected, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { onPick(date) }
            .semantics { contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .background(if (isSelected) colors.primaryContainer else Color.Transparent, RoundedCornerShape(14.dp))
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${date.dayOfMonth}",
                style = panelText(
                    16,
                    if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                    if (isSelected) colors.onPrimaryContainer else colors.onSurface,
                ),
            )
        }
    }
}

private val GRID_HEIGHT = 264.dp
