package io.github.twc528491.betterledger.ui.quickadd

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickAddCategoriesTest {

    private fun category(id: String, name: String, parent: String? = null, order: Int = 0) =
        Category(id, "l", name, CategoryType.EXPENSE, parent, order, false)

    private val food = category("food", "餐饮", order = 2)
    private val lunch = category("lunch", "午餐", "food")
    private val dinner = category("dinner", "晚餐", "food")
    private val travel = category("travel", "旅行", order = 1)
    private val travelLunch = category("travelLunch", "午餐", "travel")
    private val roots = (3..8).map { category("r$it", "分类$it", order = it) }
    private val all = listOf(food, lunch, dinner, travel, travelLunch) + roots

    private fun labels(candidates: List<Category>, pinned: String?, selected: String?) =
        QuickAddCategories.firstRow(all, candidates, pinned, selected).map { it.label }

    @Test
    fun `候选按预测顺序，最多五个，失效的跳过`() {
        val ids = listOf("lunch", "gone", "food", "r3", "r4", "r5", "r6")
        assertEquals(listOf("lunch", "food", "r3", "r4", "r5"), QuickAddCategories.candidates(all, ids).map { it.id })
    }

    @Test
    fun `没有预测候选时用排在前面的一级分类`() {
        assertEquals(
            listOf("travel", "food", "r3", "r4", "r5"),
            QuickAddCategories.candidates(all, emptyList()).map { it.id },
        )
    }

    @Test
    fun `只写末级名称，重名时写出父级`() {
        assertEquals(listOf("午餐", "餐饮"), labels(listOf(lunch, food), null, "lunch"))
        assertEquals(
            listOf("餐饮 / 午餐", "旅行 / 午餐", "餐饮"),
            labels(listOf(lunch, travelLunch, food), null, "lunch"),
        )
    }

    @Test
    fun `从全部分类里选的排到最前面，改选别的之后也留着`() {
        val candidates = listOf(food, travel, roots[0], roots[1], roots[2])
        val withPicked = listOf("分类8", "餐饮", "旅行", "分类3", "分类4")
        assertEquals(withPicked, labels(candidates, null, "r8"))
        assertEquals(withPicked, labels(candidates, "r8", "r8"))
        assertEquals(withPicked, labels(candidates, "r8", "food"))
        // 又选了一个候选里没有的：换成新的那个，不会越排越多。
        assertEquals("晚餐", labels(candidates, "r8", "dinner").first())
        assertEquals(5, labels(candidates, "r8", "dinner").size)
    }

    @Test
    fun `选中的已在候选里时顺序不变`() {
        assertEquals(listOf("餐饮", "旅行"), labels(listOf(food, travel), null, "travel"))
        assertEquals(listOf("餐饮", "旅行"), labels(listOf(food, travel), "travel", null))
    }
}
