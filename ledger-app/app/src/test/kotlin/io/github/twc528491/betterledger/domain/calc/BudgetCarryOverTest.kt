package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Budget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BudgetCarryOverTest {

    private val active = setOf("food", "transit")

    @Test
    fun usesMostRecentEarlierMonth() {
        val all = listOf(budget("2026-09", null), budget("2026-11", null), budget("2026-11", "food"), budget("2027-02", null))
        val source = BudgetCarryOver.sourceFor(all, "2027-01", active)!!
        assertEquals("2026-11", source.month)
        assertEquals(listOf(null, "food"), source.budgets.map { it.categoryId })
    }

    @Test
    fun nothingToOfferWhenMonthAlreadyHasBudgetOrNoEarlierOne() {
        assertNull(BudgetCarryOver.sourceFor(listOf(budget("2026-11", null), budget("2026-12", "food")), "2026-12", active))
        assertNull(BudgetCarryOver.sourceFor(listOf(budget("2027-01", null)), "2026-12", active))
        assertNull(BudgetCarryOver.sourceFor(emptyList(), "2026-12", active))
    }

    @Test
    fun archivedCategoriesAreSkipped() {
        val all = listOf(budget("2026-10", "food"), budget("2026-11", "archived"))
        assertEquals("2026-10", BudgetCarryOver.sourceFor(all, "2026-12", active)!!.month)
    }

    private fun budget(month: String, categoryId: String?) = Budget(
        id = "$month-$categoryId", ledgerId = "l", month = month, categoryId = categoryId, amount = 100L,
        currency = "CNY", createdAt = 0L, updatedAt = 0L,
    )
}
