package io.github.twc528491.betterledger.domain.calc

/**
 * 统计页按一级分类统计：分类占比、分类环比与“完整分类明细”都把按记账分类汇总的金额折叠到一级分类。
 *
 * - 一级分类金额 = 直接记入该一级的金额 + 所有子分类金额（与预算的父分类汇总规则一致）。
 * - [group] 另外保留子分类明细：只要有子分类金额，就列出各子分类；直接记入父类的部分单列一项（[Part.isDirect]）。
 * - 只有直接记入父类、没有子分类金额时明细为空，界面不提供展开。
 * - 父分类不在分类表中的分类按一级处理（[rootOf]），各处口径一致。
 */
object CategoryBreakdownCalculator {

    /** [id] 所属的一级分类：父分类存在于 [parentOf] 时为父分类，否则为自身。 */
    fun rootOf(parentOf: Map<String, String?>, id: String): String {
        val parent = parentOf[id]
        return if (parent != null && parentOf.containsKey(parent)) parent else id
    }

    /** 把按记账分类汇总的金额折叠为一级分类 ID → 金额；非正数忽略。 */
    fun rollUpToRoots(parentOf: Map<String, String?>, amounts: Map<String, Long>): Map<String, Long> {
        val result = HashMap<String, Long>()
        amounts.forEach { (id, amount) ->
            if (amount <= 0L) return@forEach
            val root = rootOf(parentOf, id)
            result[root] = (result[root] ?: 0L) + amount
        }
        return result
    }

    data class Part(
        val categoryId: String,
        val amount: Long,
        /** true 表示直接记入一级分类本身（categoryId 即一级分类 ID）。 */
        val isDirect: Boolean,
    )

    data class Group(
        val rootId: String,
        val amount: Long,
        /** 按金额降序（同额按 ID）；没有子分类金额时为空。 */
        val parts: List<Part>,
    )

    /**
     * [parentOf]：分类 ID → 父分类 ID（一级为 null）。父分类不在表中时，该分类按一级处理。
     * [amounts]：按记账分类汇总的金额；非正数忽略。
     * 结果按一级分类金额降序（同额按 ID），保证顺序稳定。
     */
    fun group(parentOf: Map<String, String?>, amounts: Map<String, Long>): List<Group> {
        val direct = HashMap<String, Long>()
        val children = HashMap<String, MutableMap<String, Long>>()
        amounts.forEach { (id, amount) ->
            if (amount <= 0L) return@forEach
            val root = rootOf(parentOf, id)
            if (root != id) {
                val byChild = children.getOrPut(root) { HashMap() }
                byChild[id] = (byChild[id] ?: 0L) + amount
            } else {
                direct[id] = (direct[id] ?: 0L) + amount
            }
        }
        return (direct.keys + children.keys).map { rootId ->
            val directAmount = direct[rootId] ?: 0L
            val childAmounts = children[rootId].orEmpty()
            val parts = if (childAmounts.isEmpty()) {
                emptyList()
            } else {
                buildList {
                    childAmounts.forEach { (id, amount) -> add(Part(id, amount, isDirect = false)) }
                    if (directAmount > 0L) add(Part(rootId, directAmount, isDirect = true))
                }.sortedWith(compareByDescending<Part> { it.amount }.thenBy { it.categoryId })
            }
            Group(
                rootId = rootId,
                amount = directAmount + childAmounts.values.sum(),
                parts = parts,
            )
        }.sortedWith(compareByDescending<Group> { it.amount }.thenBy { it.rootId })
    }
}
