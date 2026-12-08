package io.github.twc528491.betterledger.viewmodel

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.LocalDate
import java.time.YearMonth

/**
 * 按月浏览页面的月份选择。没有手动切换过、或已切回本月时跟随系统日期，跨月后自动进入新的月份；
 * 用户选定的其他月份保持不变。
 */
class MonthSelection(private val currentMonth: () -> YearMonth = { YearMonth.now() }) {

    /** null 表示跟随本月。 */
    private val picked = MutableStateFlow<YearMonth?>(null)

    fun observe(today: Flow<LocalDate>): Flow<YearMonth> =
        combine(picked, today) { month, date -> month ?: YearMonth.from(date) }.distinctUntilChanged()

    fun select(month: YearMonth) {
        picked.value = month.takeIf { it != currentMonth() }
    }

    fun shift(months: Long) = select((picked.value ?: currentMonth()).plusMonths(months))
}
