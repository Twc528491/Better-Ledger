package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.data.repository.DefaultSeed
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryColorSlotsTest {
    private val expense = CategoryType.EXPENSE

    /** 测试里的分类：名称以种子键为准，[seed] 为 null 时是自建。 */
    private fun category(
        id: String, name: String = id, ledger: String = "l", type: CategoryType = expense, parent: String? = null, archived: Boolean = false,
    ) = Category(id, ledger, name, type, parent, 0, archived)

    private fun seed(key: String, name: String = key, ledger: String = "l", type: CategoryType = expense) =
        category(DefaultSeed.categoryId(ledger, type, key), name, ledger, type)

    private fun assign(categories: List<Category>, firstUsedAt: Map<String, Long>): Map<String, Int> {
        val keys = DefaultSeed.seedKeys(categories)
        return CategoryColorSlots.assign(categories, firstUsedAt, { keys[it.id] }, { CategoryNameKeys.keyFor(it.name, it.type) })
    }

    /** 按列出的先后依次第一次记账。 */
    private fun inOrder(vararg categories: Category): Map<String, Int> =
        assign(categories.toList(), categories.withIndex().associate { (i, c) -> c.id to i * 100L })

    private fun check(categories: List<Category>, vararg slots: Int) =
        assertEquals(slots.toList(), inOrder(*categories.toTypedArray()).let { all -> categories.map { all[it.id] } })

    @Test
    fun `预置固定，与先后无关`() = check(listOf(seed("居住"), seed("餐饮"), seed("其他")), 3, 0, 31)

    /** 0.3.0 之前建的账本，预置分类的 ID 是随机的。 */
    @Test
    fun `旧账本的预置分类按名称认，其他固定为灰且不占自建的颜色`() {
        check(listOf(category("r1", "其他"), category("r2", "餐饮"), category("x"), category("y")), 31, 0, 28, 10)
        check(listOf(category("r1", "其他收入", type = CategoryType.INCOME)), 31)
        check(listOf(category("r1", "Other"), category("r2", "Other income", type = CategoryType.INCOME), category("x")), 31, 31, 28)
        // 后来补充的预置分类有固定 ID，和按名称认的互不影响。
        check(listOf(category("r1", "其他"), seed("快递"), category("x")), 31, 28, 10)
    }

    @Test
    fun `按名称认预置分类时，名称要完全相同，只看一级和同一种收支`() {
        val income = CategoryType.INCOME
        val child = category("c", "其他", parent = "x")
        val all = listOf(
            category("x", "其他开销"), child, category("i", "其他", type = income), category("e", "其他收入"),
            category("l2", "其他", ledger = "l2"),
        )
        assertEquals(mapOf("l2" to "其他"), DefaultSeed.seedKeys(all))
        // 改过名的预置分类仍按 ID 认；另建的同名分类是自建的。
        val renamed = seed("其他", name = "杂项")
        assertEquals(mapOf(renamed.id to "其他"), DefaultSeed.seedKeys(listOf(category("n", "其他"), renamed)))
    }

    @Test
    fun `自建按先后取空闲色`() = check(listOf(seed("餐饮"), category("x"), category("y")), 0, 28, 10)

    @Test
    fun `自建按名称取同义预置的颜色，已在用时取空闲色`() {
        check(listOf(seed("餐饮"), category("x", "咖啡")), 0, 26)
        check(listOf(seed("餐饮"), category("x", "餐饮")), 0, 28)
    }

    @Test
    fun `预置后来才用到时占色的自建让位，其他不动`() =
        check(listOf(category("x"), category("y"), seed("快递"), category("z")), 15, 10, 28, 30)

    @Test
    fun `五个自建连续取色`() =
        check(listOf(seed("餐饮"), seed("交通")) + (1..5).map { category("x$it") }, 0, 1, 28, 10, 15, 30, 21)

    @Test
    fun `每个预置分类都有自己的颜色`() {
        val expenses = DefaultSeed.EXPENSE_CATEGORIES.map { seed(it) }
        val incomes = DefaultSeed.INCOME_CATEGORIES.map { seed(it, type = CategoryType.INCOME) }
        listOf(emptyMap(), (expenses + incomes).associate { it.id to 1L }).forEach { used ->
            val slots = assign(expenses + incomes, used)
            assertEquals((0..31).toSet(), expenses.map { slots[it.id] }.toSet())
            assertEquals(incomes.size, incomes.map { slots[it.id] }.toSet().size)
        }
    }

    @Test
    fun `二级的时间并入一级，二级跟随一级`() {
        val y1 = category("y1", parent = "y")
        val slots = assign(listOf(category("x"), category("y"), y1), mapOf("x" to 200L, "y1" to 100L, "y" to 300L))
        assertEquals(mapOf("y" to 28, "x" to 10, "y1" to 28), slots)
    }

    @Test
    fun `时间相同比 ID，没记过账的自建排在最后`() {
        assertEquals(mapOf("x" to 28, "y" to 10), assign(listOf(category("y"), category("x")), mapOf("y" to 100L, "x" to 100L)))
        assertEquals(mapOf("a" to 10, "y" to 28), assign(listOf(category("a"), category("y")), mapOf("y" to 100L)))
    }

    @Test
    fun `没用过的预置显示本色但不占位`() {
        val slots = assign(listOf(seed("快递"), category("x")), mapOf("x" to 1L))
        assertEquals(setOf(28), slots.values.toSet())
    }

    @Test
    fun `改名、归档和排序不影响颜色，各账本的餐饮同色`() {
        val before = listOf(seed("餐饮"), seed("购物"), category("x"))
        val after = listOf(seed("购物", "买买买"), category("x").copy(sortOrder = 9), seed("餐饮", "吃饭").copy(isArchived = true))
        val used = before.withIndex().associate { (i, c) -> c.id to i.toLong() }
        assertEquals(assign(before, used), assign(after, used))
        val other = seed("餐饮", "Food", ledger = "other")
        assertEquals(0, assign(before + other, used)[other.id])
    }

    @Test
    fun `账本与收支类型各自分配，父分类不存在时按一级处理`() {
        val list = listOf(category("a"), category("b", ledger = "m"), category("c", type = CategoryType.INCOME), category("d", parent = "missing"))
        val slots = assign(list, mapOf("a" to 1L, "b" to 1L, "c" to 1L, "d" to 2L))
        assertEquals(mapOf("a" to 28, "b" to 28, "c" to 28, "d" to 10), slots)
    }

    @Test
    fun `新用到一个预置分类最多一个自建换色`() {
        val customs = (1..8).map { category("x$it") }
        val used = customs.withIndex().associate { (i, c) -> c.id to i.toLong() }
        DefaultSeed.EXPENSE_CATEGORIES.map { seed(it) }.forEach { added ->
            val before = assign(customs + added, used)
            val after = assign(customs + added, used + (added.id to 100L))
            assertTrue(added.name, customs.count { before[it.id] != after[it.id] } <= 1)
            assertEquals(before[added.id], after[added.id])
        }
    }

    @Test
    fun `超过三十一个时取用得最少的颜色`() {
        val slots = inOrder(*(10..50).map { category("x$it") }.toTypedArray())
        assertTrue(slots.values.groupingBy { it }.eachCount().values.all { it in 1..2 })
        assertEquals(slots["x10"], slots["x41"])
        assertTrue(CategoryColorSlots.OTHER !in slots.values)
    }

    @Test
    fun `取空闲色的先后包含每种颜色各一次`() =
        assertEquals((0 until CategoryColorSlots.COUNT).toList(), CategoryColorSlots.CUSTOM_ORDER.sorted())
}
