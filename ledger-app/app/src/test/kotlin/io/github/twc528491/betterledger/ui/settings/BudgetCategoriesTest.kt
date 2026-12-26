package io.github.twc528491.betterledger.ui.settings

import io.github.twc528491.betterledger.domain.calc.CategoryTree
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import org.junit.Assert.assertEquals
import org.junit.Test

class BudgetCategoriesTest {

    private fun category(id: String, parent: String? = null, archived: Boolean = false) =
        Category(id = id, ledgerId = "l", name = id, type = CategoryType.EXPENSE, parentId = parent, sortOrder = 0, isArchived = archived)

    private val nodes = listOf(
        CategoryTree.Node(category("food"), listOf(category("lunch", "food"), category("snack", "food", archived = true))),
        CategoryTree.Node(category("closed", archived = true), listOf(category("inside", "closed"))),
    ) + (1..12).map { CategoryTree.Node(category("root$it"), emptyList()) }

    @Test
    fun theShortListHasTenRootsWithoutABudget() {
        val short = addableCategories(nodes, setOf(null, "food"), all = false)
        assertEquals((1..10).map { "root$it" }, short.map { it.first.id })
    }

    @Test
    fun theFullListPutsSubcategoriesAfterTheirRootAndSkipsDeletedOnes() {
        val all = addableCategories(nodes, setOf("food"), all = true)
        assertEquals("lunch" to "food", all.first().let { it.first.id to it.second?.id })
        assertEquals(13, all.size)
    }
}
