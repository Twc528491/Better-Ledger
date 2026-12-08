package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType

/** 分类列表按层级整理（纯函数）：一级分类在前，子分类跟在所属一级之后；同级保持传入顺序。 */
object CategoryTree {

    data class Node(val root: Category, val children: List<Category>)

    /**
     * 某收支类型的分类树。已归档分类只在 [keepIds] 中（仍被引用或已选中）时保留；
     * 保留子分类时，其一级分类一并保留。父分类不在列表中的分类按一级处理。
     */
    fun build(categories: List<Category>, type: CategoryType, keepIds: Set<String> = emptySet()): List<Node> {
        val ofType = categories.filter { it.type == type }
        val ids = ofType.mapTo(HashSet()) { it.id }
        val childrenOf = ofType.filter { it.parentId in ids }.groupBy { it.parentId }
        return ofType.filter { it.parentId !in ids }.mapNotNull { root ->
            val children = childrenOf[root.id].orEmpty().filter { !it.isArchived || it.id in keepIds }
            val keep = !root.isArchived || root.id in keepIds || children.any { it.id in keepIds }
            if (keep) Node(root, children) else null
        }
    }
}
