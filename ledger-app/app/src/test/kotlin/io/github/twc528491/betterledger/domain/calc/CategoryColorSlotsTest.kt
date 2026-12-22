package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryColorSlotsTest {
    private fun root(id: String, ledger: String = "l", type: CategoryType = CategoryType.EXPENSE, archived: Boolean = false) =
        Category(id, ledger, "名称$id", type, null, 0, archived)

    private val twelve = (1..12).map { root("category-$it", archived = it % 5 == 0) }

    @Test
    fun `前十二个一级分类颜色互不重复`() {
        assertEquals((0 until 12).toSet(), CategoryColorSlots.assign(twelve).values.toSet())
    }

    @Test
    fun `分类超过十二种时，记过账的先取，仍互不重复`() {
        val many = (1..30).map { root("many-$it") } + root("child").copy(parentId = "many-30")
        val used = setOf("many-2", "many-9", "many-14", "many-21", "many-26", "child")
        val slots = CategoryColorSlots.assign(many, used)
        assertEquals(6, slots.filterKeys { it in used }.values.toSet().size)
        assertTrue(slots.filterKeys { it != "child" }.values.groupingBy { it }.eachCount().values.all { it in 2..3 })
    }

    @Test
    fun `改名、排序和归档不影响颜色`() {
        val changed = twelve.shuffled().mapIndexed { i, c -> c.copy(name = "新$i", sortOrder = i, isArchived = !c.isArchived) }
        assertEquals(CategoryColorSlots.assign(twelve), CategoryColorSlots.assign(changed))
    }

    @Test
    fun `子分类跟随一级，父分类不存在时按一级处理`() {
        val child = root("child").copy(parentId = "category-3")
        val orphan = root("orphan").copy(parentId = "missing")
        val slots = CategoryColorSlots.assign(twelve + child + orphan)
        assertEquals(slots["category-3"], slots["child"])
        assertTrue("orphan" in slots)
    }

    @Test
    fun `账本与收支类型各自分配`() {
        val alone = CategoryColorSlots.assign(twelve)
        val others = twelve.map { it.copy(id = "x" + it.id, ledgerId = "other") } + root("salary", type = CategoryType.INCOME)
        val together = CategoryColorSlots.assign(twelve + others)
        assertEquals(alone, together.filterKeys { it in alone })
        assertEquals(CategoryColorSlots.preferred("salary"), together["salary"])
    }

    @Test
    fun `新增分类最多让撞色的几个顺延`() {
        val before = CategoryColorSlots.assign(twelve.take(7))
        val after = CategoryColorSlots.assign(twelve.take(7) + root("another"))
        val moved = before.count { (id, slot) -> after[id] != slot }
        assertTrue("$moved 个分类换了颜色", moved <= 3)
    }
}
