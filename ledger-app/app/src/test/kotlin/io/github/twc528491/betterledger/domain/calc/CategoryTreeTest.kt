package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryTreeTest {

    /** 与数据库返回顺序一致：各级 sortOrder 都从 0 开始，一级与子分类交错。 */
    private val categories = listOf(
        category("food"),
        category("salary", type = CategoryType.INCOME),
        category("breakfast", parentId = "food"),
        category("transit"),
        category("lunch", parentId = "food"),
        category("metro", parentId = "transit"),
        category("oldRoot", archived = true),
        category("oldChild", parentId = "oldRoot", archived = true),
        category("snack", parentId = "food", archived = true),
    )

    private fun shape(type: CategoryType, keep: Set<String> = emptySet()) =
        CategoryTree.build(categories, type, keep).map { node -> node.root.id to node.children.map { it.id } }

    @Test
    fun childrenFollowTheirRootAndTypesAreSeparated() {
        assertEquals(
            listOf("food" to listOf("breakfast", "lunch"), "transit" to listOf("metro")),
            shape(CategoryType.EXPENSE),
        )
        assertEquals(listOf("salary" to emptyList<String>()), shape(CategoryType.INCOME))
    }

    @Test
    fun archivedCategoriesAppearOnlyWhenKept() {
        assertEquals(
            listOf(
                "food" to listOf("breakfast", "lunch", "snack"),
                "transit" to listOf("metro"),
                "oldRoot" to listOf("oldChild"),
            ),
            shape(CategoryType.EXPENSE, keep = setOf("snack", "oldChild")),
        )
    }

    @Test
    fun childWithMissingParentIsTreatedAsRoot() {
        val nodes = CategoryTree.build(listOf(category("lost", parentId = "missing")), CategoryType.EXPENSE)
        assertEquals(listOf("lost"), nodes.map { it.root.id })
    }

    private fun category(
        id: String,
        type: CategoryType = CategoryType.EXPENSE,
        parentId: String? = null,
        archived: Boolean = false,
    ) = Category(
        id = id, ledgerId = "l", name = id, type = type, parentId = parentId, sortOrder = 0, isArchived = archived,
    )
}
