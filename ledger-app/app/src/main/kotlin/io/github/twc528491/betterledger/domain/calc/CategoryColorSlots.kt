package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Category

/**
 * 分类取色（纯函数）：只决定用第几种颜色，色值在界面层。
 *
 * 同一账本、同一收支类型的一级分类（含已归档）按 ID 顺序依次取色：先按 ID 哈希得到首选颜色，被占用时
 * 顺延到下一个空闲颜色，因此前 [COUNT] 个互不重复；用完后回到各自的首选颜色。子分类跟随所属一级。
 * 结果只取决于有哪些 ID，与名称、排序和所看的月份无关；新增分类只会影响少数与它撞色的分类。
 */
object CategoryColorSlots {

    const val COUNT = 12

    /** 不知道其他分类时的取色，也是分配时的首选。 */
    fun preferred(id: String): Int = Math.floorMod(id.hashCode(), COUNT)

    /** [categories] 可以包含多个账本与收支类型；返回分类 ID → 颜色序号。 */
    fun assign(categories: List<Category>): Map<String, Int> {
        val parentOf = categories.associate { it.id to it.parentId }
        val slots = HashMap<String, Int>()
        categories.filter { CategoryBreakdownCalculator.rootOf(parentOf, it.id) == it.id }
            .groupBy { it.ledgerId to it.type }
            .values
            .forEach { roots ->
                val taken = BooleanArray(COUNT)
                // 先让各首选颜色归最靠前的 ID，再安排撞色的：没撞色的分类不会被别人的顺延挤走。
                val (first, colliding) = roots.map { it.id }.sorted().partition { id ->
                    !taken[preferred(id)].also { taken[preferred(id)] = true }
                }
                first.forEach { slots[it] = preferred(it) }
                colliding.forEach { id ->
                    val slot = (1 until COUNT).map { (preferred(id) + it) % COUNT }.firstOrNull { !taken[it] } ?: preferred(id)
                    taken[slot] = true
                    slots[id] = slot
                }
            }
        categories.forEach { category ->
            if (category.id !in slots) {
                slots[category.id] = slots.getValue(CategoryBreakdownCalculator.rootOf(parentOf, category.id))
            }
        }
        return slots
    }
}
