package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.calc.MonthlyCategoryCalculator.TxInput
import io.github.twc528491.betterledger.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class MonthlyCategoryCalculatorTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val parentOf = mapOf("food" to null, "lunch" to "food", "home" to null)

    private fun tx(date: String, amount: Long, category: String? = "food", type: TransactionType = TransactionType.EXPENSE) =
        TxInput(type, amount, LocalDate.parse(date).atTime(23, 30).atZone(zone).toInstant().toEpochMilli(), category)

    private val transactions = listOf(
        tx("2026-10-05", 100), tx("2026-10-31", 50, "home"),
        tx("2026-11-22", 200, "lunch"), tx("2026-11-23", 400), tx("2026-11-10", 1_000, null, TransactionType.INCOME),
        tx("2026-12-22", 30, "lunch"), tx("2026-12-22", 7), tx("2026-12-01", 5, null), tx("2026-12-02", 3, "gone"),
        tx("2026-12-28", 900), tx("2026-12-03", 10_000, null, TransactionType.TRANSFER),
    )

    private fun compute(throughDay: Int?) =
        MonthlyCategoryCalculator.compute(transactions, parentOf, YearMonth.of(2026, 12), 3, throughDay, zone)

    @Test
    fun `同期只算到同一天`() {
        val (october, november, december) = compute(22)
        assertEquals(100L, october.expense)
        assertEquals(200L, november.expense)
        assertEquals(1_000L, november.income)
        assertEquals(45L, december.expense)
    }

    @Test
    fun `整月包含全部日期且不含转账`() {
        assertEquals(listOf(150L, 600L, 945L), compute(null).map { it.expense })
        assertEquals(listOf(0L, 1_000L, 0L), compute(null).map { it.income })
    }

    @Test
    fun `短的月份算到月底`() {
        val result = MonthlyCategoryCalculator.compute(
            listOf(tx("2027-02-28", 10), tx("2027-03-30", 20), tx("2027-03-31", 40)),
            parentOf, YearMonth.of(2027, 3), 2, throughDay = 30, zone = zone,
        )
        assertEquals(listOf(10L, 20L), result.map { it.expense })
    }

    @Test
    fun `子分类并入一级，各分类之和等于当月支出`() {
        val december = compute(22).last()
        assertEquals(mapOf("food" to 37L, null to 8L), december.expenseByRoot)
        (compute(22) + compute(null)).forEach { assertEquals(it.expense, it.expenseByRoot.values.sum()) }
    }

    @Test
    fun `月均不计没有记录的月份`() {
        val months = MonthlyCategoryCalculator.compute(transactions, parentOf, YearMonth.of(2026, 12), 6, null, zone)
        assertTrue(months.first().isEmpty)
        assertEquals((150L + 600 + 945 + 1) / 3, MonthlyCategoryCalculator.averageExpense(months))
        assertEquals(0L, MonthlyCategoryCalculator.averageExpense(emptyList()))
    }
}
