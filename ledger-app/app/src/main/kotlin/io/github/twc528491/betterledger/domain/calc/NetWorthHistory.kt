package io.github.twc528491.betterledger.domain.calc

import java.time.YearMonth

/**
 * 近六个月净资产（纯函数）。各月末的余额由 `BalanceCheckpointDao` 查出，这里只负责选账户、合计与裁剪。
 */
object NetWorthHistory {

    /** 曲线最多显示的月数，含本月。 */
    const val MONTHS = 6

    data class AccountInfo(val id: String, val currency: String, val isArchived: Boolean, val startMonth: YearMonth)

    data class Point(
        val month: YearMonth,
        /** 月末净资产；最后一个点是现在的净资产。 */
        val amount: Long,
        /** 上一个月末的净资产；那时还没有任何账户时为 null。 */
        val previous: Long?,
    )

    /** 需要查询的月末：曲线上除本月外的各月，再往前一个月供第一个点比较。 */
    fun monthEnds(current: YearMonth): List<YearMonth> = (MONTHS downTo 1).map { current.minusMonths(it.toLong()) }

    /**
     * [balances] 为月份 → 账户 ID → 月末余额；[netWorth] 为页面顶部的净资产，作为最后一个点。
     * 账户范围与净资产一致：未归档、币种为 [currency]。曲线从这些账户中最早的起始月份开始。
     */
    fun build(
        accounts: List<AccountInfo>,
        balances: Map<YearMonth, Map<String, Long>>,
        currency: String,
        netWorth: Long,
        current: YearMonth,
    ): List<Point> {
        val included = accounts.filter { !it.isArchived && it.currency == currency }
        val start = included.minOfOrNull { it.startMonth } ?: return emptyList()
        fun at(month: YearMonth): Long? {
            if (month < start) return null
            val byAccount = balances[month] ?: return null
            return included.sumOf { byAccount[it.id] ?: 0L }
        }
        val past = monthEnds(current).drop(1).mapNotNull { month ->
            at(month)?.let { Point(month, it, at(month.minusMonths(1))) }
        }
        return past + Point(current, netWorth, at(current.minusMonths(1)))
    }
}
