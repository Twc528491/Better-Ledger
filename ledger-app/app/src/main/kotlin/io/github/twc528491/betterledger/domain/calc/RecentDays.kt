package io.github.twc528491.betterledger.domain.calc

import java.time.LocalDate

/** 首页最近账单：最近几天、若干笔以内，按天分组（纯函数）。 */
object RecentDays {

    const val MAX_DAYS = 5
    const val MAX_COUNT = 20

    /** 读取上限：多于 [MAX_COUNT]，这样最早一天是否完整才看得出来。 */
    const val FETCH_LIMIT = 200

    /**
     * [items] 按时间从新到旧。每一天要么整天显示，要么不显示，否则当天合计与明细对不上；
     * 最近一天即使超过 [MAX_COUNT] 笔也完整显示。
     */
    fun <T> select(items: List<T>, fetchLimit: Int = FETCH_LIMIT, dateOf: (T) -> LocalDate): List<Pair<LocalDate, List<T>>> {
        var days = items.groupBy(dateOf).entries.sortedByDescending { it.key }.map { it.key to it.value }
        // 读满上限时，最早一天可能被截断。
        if (items.size >= fetchLimit && days.size > 1) days = days.dropLast(1)
        val shown = ArrayList<Pair<LocalDate, List<T>>>()
        var count = 0
        for (day in days.take(MAX_DAYS)) {
            if (shown.isNotEmpty() && count + day.second.size > MAX_COUNT) break
            shown += day
            count += day.second.size
        }
        return shown
    }
}
