package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.calc.CategoryBreakdownCalculator.Part
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryBreakdownCalculatorTest {

    private val parentOf = mapOf(
        "food" to null,
        "breakfast" to "food",
        "lunch" to "food",
        "transit" to null,
        "metro" to "transit",
        "shopping" to null,
    )

    @Test
    fun childrenRollUpIntoTopLevelGroup() {
        val groups = CategoryBreakdownCalculator.group(
            parentOf,
            mapOf("breakfast" to 1500L, "lunch" to 3000L, "food" to 500L, "shopping" to 2000L),
        )
        assertEquals(listOf("food", "shopping"), groups.map { it.rootId })
        val food = groups.first()
        assertEquals(5000L, food.amount)
        assertEquals(
            listOf(
                Part("lunch", 3000L, isDirect = false),
                Part("breakfast", 1500L, isDirect = false),
                Part("food", 500L, isDirect = true),
            ),
            food.parts,
        )
        assertEquals(food.amount, food.parts.sumOf { it.amount })
    }

    @Test
    fun topLevelWithOnlyDirectAmountHasNoParts() {
        val groups = CategoryBreakdownCalculator.group(parentOf, mapOf("shopping" to 800L))
        assertEquals(1, groups.size)
        assertEquals(800L, groups[0].amount)
        assertTrue(groups[0].parts.isEmpty())
    }

    @Test
    fun singleChildWithoutDirectAmountStillListsTheChild() {
        val groups = CategoryBreakdownCalculator.group(parentOf, mapOf("metro" to 300L))
        assertEquals("transit", groups.single().rootId)
        assertEquals(listOf(Part("metro", 300L, isDirect = false)), groups.single().parts)
    }

    @Test
    fun orphanChildIsTreatedAsTopLevelAndNonPositiveAmountsAreIgnored() {
        val groups = CategoryBreakdownCalculator.group(
            parentOf + ("ghostChild" to "missingParent"),
            mapOf("ghostChild" to 100L, "lunch" to 0L, "breakfast" to -5L),
        )
        assertEquals(listOf("ghostChild"), groups.map { it.rootId })
        assertTrue(groups.single().parts.isEmpty())
    }

    @Test
    fun rootOfResolvesChildrenToTheirTopLevelCategory() {
        assertEquals("food", CategoryBreakdownCalculator.rootOf(parentOf, "breakfast"))
        assertEquals("food", CategoryBreakdownCalculator.rootOf(parentOf, "food"))
        assertEquals("unknown", CategoryBreakdownCalculator.rootOf(parentOf, "unknown"))
        val withOrphan = parentOf + ("ghostChild" to "missingParent")
        assertEquals("ghostChild", CategoryBreakdownCalculator.rootOf(withOrphan, "ghostChild"))
    }

    @Test
    fun rollUpToRootsMergesChildrenAndMatchesGroupTotals() {
        val amounts = mapOf("breakfast" to 1500L, "lunch" to 3000L, "food" to 500L, "metro" to 300L, "shopping" to 0L)
        val rolled = CategoryBreakdownCalculator.rollUpToRoots(parentOf, amounts)
        assertEquals(mapOf("food" to 5000L, "transit" to 300L), rolled)
        val groups = CategoryBreakdownCalculator.group(parentOf, amounts)
        assertEquals(groups.associate { it.rootId to it.amount }, rolled)
    }

    @Test
    fun rolledUpMonthsCompareAtTopLevel() {
        // 本月早餐多、午餐少，但餐饮整体只多 200；分类环比按一级分类只出现“餐饮”一行。
        val current = CategoryBreakdownCalculator.rollUpToRoots(parentOf, mapOf("breakfast" to 1200L, "lunch" to 1000L))
        val previous = CategoryBreakdownCalculator.rollUpToRoots(parentOf, mapOf("breakfast" to 200L, "lunch" to 1800L))
        val changes = CategoryChangeCalculator.compare(current, previous)
        assertEquals(1, changes.size)
        assertEquals("food", changes.single().categoryId)
        assertEquals(200L, changes.single().delta)
    }

    @Test
    fun equalAmountsAreOrderedById() {
        val groups = CategoryBreakdownCalculator.group(
            parentOf,
            mapOf("transit" to 100L, "shopping" to 100L, "breakfast" to 50L, "lunch" to 50L),
        )
        assertEquals(listOf("food", "shopping", "transit"), groups.map { it.rootId })
        assertEquals(listOf("breakfast", "lunch"), groups.first().parts.map { it.categoryId })
    }
}
