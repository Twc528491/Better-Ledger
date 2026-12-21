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

    private fun labels(candidates: List<Category>, picks: List<Category>, selected: String?) =
        QuickAddCategories.firstRow(all, candidates, picks, selected).map { it.label }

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
        assertEquals(listOf("午餐", "餐饮"), labels(listOf(lunch, food), emptyList(), "lunch"))
        assertEquals(
            listOf("餐饮 / 午餐", "旅行 / 午餐", "餐饮"),
            labels(listOf(lunch, travelLunch, food), emptyList(), "lunch"),
        )
    }

    @Test
    fun `选中的分类两行都没有时补到最前面`() {
        val candidates = listOf(food, travel, roots[0], roots[1], roots[2])
        assertEquals(listOf("分类8", "餐饮", "旅行", "分类3", "分类4"), labels(candidates, emptyList(), "r8"))
        // 二级行里已经能看到选中的分类，第一行不变
        assertEquals("餐饮", labels(candidates, listOf(lunch, dinner), "lunch").first())
        // 选中的一级分类由二级行的“直接记入”表示
        assertEquals("旅行", labels(listOf(travel), listOf(lunch, dinner), "food").first())
    }

    @Test
    fun `二级行不重复第一行已有的分类`() {
        assertEquals(listOf(dinner), QuickAddCategories.secondRow(listOf(food, lunch), listOf(lunch, dinner)))
    }
}
