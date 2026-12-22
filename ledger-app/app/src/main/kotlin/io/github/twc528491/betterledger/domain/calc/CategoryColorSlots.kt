package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Category

/**
 * 分类取色（纯函数）：只决定用第几种颜色，色值在界面层。
 *
 * 同一账本、同一收支类型的一级分类（含已归档）按 ID 顺序取色：先按 ID 哈希得到首选颜色，被占用时
 * 顺延到下一个空闲颜色，因此前 [COUNT] 个互不重复；子分类跟随所属一级。预置分类就有二十多个，
 * 所以记过账的分类先取，从没用过的后取：图表里会同时出现的分类才真正不撞色。
 *
 * 结果与名称、排序和所看的月份无关；新增分类、或第一次用某个分类，只会影响少数与它撞色的分类。
 */
object CategoryColorSlots {

    const val COUNT = 12

    /** 不知道其他分类时的取色，也是分配时的首选。 */
    fun preferred(id: String): Int = Math.floorMod(id.hashCode(), COUNT)

    /** [categories] 可以包含多个账本与收支类型；[usedIds] 为记过账的分类。返回分类 ID → 颜色序号。 */
    fun assign(categories: List<Category>, usedIds: Set<String> = emptySet()): Map<String, Int> {
        val parentOf = categories.associate { it.id to it.parentId }
        val rootOf = categories.associate { it.id to CategoryBreakdownCalculator.rootOf(parentOf, it.id) }
        val usedRoots = usedIds.mapNotNullTo(HashSet()) { rootOf[it] }
        val slots = HashMap<String, Int>()
        categories.filter { rootOf[it.id] == it.id }
            .groupBy { it.ledgerId to it.type }
            .values
            .forEach { roots ->
                val uses = IntArray(COUNT)
                val (used, unused) = roots.map { it.id }.sorted().partition { it in usedRoots }
                assignInOrder(used, uses, slots)
                assignInOrder(unused, uses, slots)
            }
        categories.forEach { slots.getOrPut(it.id) { slots.getValue(rootOf.getValue(it.id)) } }
        return slots
    }

    private fun assignInOrder(ids: List<String>, uses: IntArray, slots: MutableMap<String, Int>) {
        fun take(id: String, slot: Int) {
            uses[slot]++
            slots[id] = slot
        }
        // 先让首选颜色空着的直接取走，再安排撞色的：没撞色的分类不会被别人的顺延挤走。
        val colliding = ids.filter { id -> (uses[preferred(id)] > 0).also { if (!it) take(id, preferred(id)) } }
        // 十二种都用过以后，取用得最少的一种。
        colliding.forEach { id -> take(id, (0 until COUNT).map { (preferred(id) + it) % COUNT }.minBy { uses[it] }) }
    }
}
