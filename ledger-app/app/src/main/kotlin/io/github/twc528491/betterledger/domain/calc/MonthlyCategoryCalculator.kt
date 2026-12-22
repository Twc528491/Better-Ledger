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

    /** 本月之前若干个有记录的月份的平均支出。 */
    data class PreviousAverage(val amount: Long, val months: Int)

    /**
     * [months] 除最后一个（本月）外、最近 [count] 个有记录的月份的平均支出，四舍五入到分。
     * [whole] 为同样这些月份的整月数据，用来判断有没有记录：只算到几号时，月底才记账的月份也算有记录。
     * 有记录的不足两个月时没有平均可言，返回 null。
     */
    fun previousAverage(months: List<Month>, whole: List<Month>, count: Int = 5): PreviousAverage? {
        val recorded = months.zip(whole).dropLast(1).filter { (_, full) -> !full.isEmpty }.takeLast(count).map { it.first.expense }
        if (recorded.size < 2) return null
        return PreviousAverage((recorded.sum() + recorded.size / 2) / recorded.size, recorded.size)
    }

    /** 整月柱子的三段：收入以内的支出、超出收入的部分、结余。没有收入时全部按支出画，不算超出。 */
    data class BarParts(val within: Long, val over: Long, val surplus: Long)

    fun barParts(income: Long, expense: Long): BarParts = when {
        income <= 0L -> BarParts(expense, 0L, 0L)
        expense > income -> BarParts(income, expense - income, 0L)
        else -> BarParts(expense, 0L, income - expense)
    }
}
