package io.github.twc528491.betterledger.ui.quickadd

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelLayoutTest {

    @Test
    fun `月历周一在最左，每行七格，日期齐全`() {
        val december = MonthGrid.weeks(YearMonth.of(2026, 12))
        assertEquals(listOf(null, LocalDate.of(2026, 12, 1)), december.first().take(2))
        var month = YearMonth.of(2024, 1)
        repeat(36) {
            val weeks = MonthGrid.weeks(month)
            assertTrue(weeks.all { it.size == 7 } && weeks.size in 4..6)
            assertEquals((1..month.lengthOfMonth()).map(month::atDay), weeks.flatten().filterNotNull())
            weeks.forEach { week ->
                week.forEachIndexed { index, date -> if (date != null) assertEquals(DayOfWeek.of(index + 1), date.dayOfWeek) }
            }
            month = month.plusMonths(1)
        }
    }

    private fun category(id: String, parent: String? = null, order: Int = 0, archived: Boolean = false) =
        Category(id, "l", id, CategoryType.EXPENSE, parent, order, archived)

    @Test
    fun `全部分类按用户的顺序，没有二级的连续几个排在一起`() {
        val rows = categoryRows(
            listOf(
                category("医疗", order = 2), category("餐饮", order = 0), category("日用", order = 3),
                category("晚餐", "餐饮", 1), category("午餐", "餐饮", 0), category("旧的", "医疗", archived = true),
                category("交通", order = 4), category("地铁", "交通"), category("其他", order = 5),
            ),
        )
        val shown = rows.map { row ->
            when (row) {
                is CategoryRow.Group -> row.root.id + ":" + row.children.joinToString("/") { it.id }
                is CategoryRow.Singles -> row.roots.joinToString("+") { it.id }
            }
        }
        assertEquals(listOf("餐饮:午餐/晚餐", "医疗+日用", "交通:地铁", "其他"), shown)
    }

    @Test
    fun `长名称占两列，一行最多三列`() {
        val rows = packThreeColumns(listOf("a", "长长", "b", "c", "长长长", "长长")) { it.length > 1 }
        assertEquals(listOf(listOf("a", "长长"), listOf("b", "c"), listOf("长长长"), listOf("长长")), rows.map { r -> r.map { it.first } })
        assertTrue(rows.all { row -> row.sumOf { it.second } <= 3 })
        assertEquals(emptyList<Any>(), packThreeColumns(emptyList<String>()) { true })
    }
}
