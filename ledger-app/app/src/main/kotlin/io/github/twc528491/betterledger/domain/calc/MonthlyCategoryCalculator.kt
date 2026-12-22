package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.TransactionType
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * 纯函数：近 N 个月 × 一级分类的收支（统计页“趋势”）。转账不计入。
 *
 * [compute] 的 throughDay 为 null 时按整月；否则每个月都只算到这一天（“同期”），短的月份算到月底，
 * 这样还没过完的本月才能和以前的月份比较。
 */
object MonthlyCategoryCalculator {

    data class TxInput(val type: TransactionType, val amount: Long, val time: Long, val categoryId: String?)

    data class Month(
        val month: YearMonth,
        val income: Long,
        val expense: Long,
        /** 一级分类 ID → 支出；没有分类或分类已不存在的支出在 null 下。各项之和等于 [expense]。 */
        val expenseByRoot: Map<String?, Long>,
    ) {
        val isEmpty: Boolean get() = income == 0L && expense == 0L
    }

    /** 截至 [end]（含）的最近 [count] 个月，按月升序。 */
    fun compute(
        transactions: List<TxInput>,
        parentOf: Map<String, String?>,
        end: YearMonth,
        count: Int,
        throughDay: Int? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Month> {
        val months = (count - 1 downTo 0).map { end.minusMonths(it.toLong()) }
        val income = LongArray(count)
        val expense = LongArray(count)
        val byRoot = List(count) { HashMap<String?, Long>() }
        val indexOf = months.withIndex().associate { it.value to it.index }
        transactions.forEach { tx ->
            if (tx.type == TransactionType.TRANSFER) return@forEach
            val date = Instant.ofEpochMilli(tx.time).atZone(zone).toLocalDate()
            val index = indexOf[YearMonth.from(date)] ?: return@forEach
            if (throughDay != null && date.dayOfMonth > throughDay) return@forEach
            if (tx.type == TransactionType.INCOME) {
                income[index] += tx.amount
            } else {
                expense[index] += tx.amount
                val root = tx.categoryId?.takeIf { it in parentOf }?.let { CategoryBreakdownCalculator.rootOf(parentOf, it) }
                byRoot[index][root] = (byRoot[index][root] ?: 0L) + tx.amount
            }
        }
        return months.mapIndexed { i, month -> Month(month, income[i], expense[i], byRoot[i]) }
    }

    /** 月均支出：只算有收支记录的月份，避免开始记账前的空月份拉低均值；四舍五入到分。 */
    fun averageExpense(months: List<Month>): Long {
        val active = months.filter { !it.isEmpty }
        return if (active.isEmpty()) 0L else (active.sumOf { it.expense } + active.size / 2) / active.size
    }
}
