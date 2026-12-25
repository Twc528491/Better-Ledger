package io.github.twc528491.betterledger.ui.quickadd

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.prediction.CategoryPredictor
import io.github.twc528491.betterledger.ui.transaction.CategorySelection

internal data class CategoryChoice(val category: Category, val label: String)

/** 面板上候选分类的内容（纯函数，可 JVM 测试）。 */
internal object QuickAddCategories {

    /** 预测给出的候选（一级或二级）；没有历史时用排在前面的一级分类，保证快选行不为空。 */
    fun candidates(categories: List<Category>, predictedIds: List<String>): List<Category> {
        val byId = categories.associateBy { it.id }
        return predictedIds.mapNotNull { byId[it] }
            .ifEmpty { CategorySelection.roots(categories).sortedBy { it.sortOrder } }
            .take(CategoryPredictor.MAX_CANDIDATES)
    }

    /**
     * 面板上的五个候选，只写末级名称，重名时写成“父 / 子”。
     * 选中的或之前从“全部分类”里选过的（[pinnedId]）不在候选里时，排在最前面。
     */
    fun firstRow(
        categories: List<Category>,
        candidates: List<Category>,
        pinnedId: String?,
        selectedId: String?,
    ): List<CategoryChoice> {
        val first = listOf(selectedId, pinnedId)
            .firstNotNullOfOrNull { id -> categories.firstOrNull { it.id == id && candidates.none { c -> c.id == id } } }
        val shown = (listOfNotNull(first) + candidates).take(CategoryPredictor.MAX_CANDIDATES)
        val repeated = shown.groupingBy { it.name }.eachCount().filterValues { it > 1 }.keys
        return shown.map { category ->
            val label = if (category.name in repeated) CategorySelection.label(categories, category.id) else null
            CategoryChoice(category, label ?: category.name)
        }
    }
}
