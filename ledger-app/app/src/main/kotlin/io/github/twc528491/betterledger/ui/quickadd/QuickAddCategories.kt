package io.github.twc528491.betterledger.ui.quickadd

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.prediction.CategoryPredictor
import io.github.twc528491.betterledger.ui.transaction.CategorySelection

internal data class CategoryChoice(val category: Category, val label: String)

/** 小窗两行分类快选的内容（纯函数，可 JVM 测试）。 */
internal object QuickAddCategories {

    /** 预测给出的候选（一级或二级）；没有历史时用排在前面的一级分类，保证快选行不为空。 */
    fun candidates(categories: List<Category>, predictedIds: List<String>): List<Category> {
        val byId = categories.associateBy { it.id }
        return predictedIds.mapNotNull { byId[it] }
            .ifEmpty { CategorySelection.roots(categories).sortedBy { it.sortOrder } }
            .take(CategoryPredictor.MAX_CANDIDATES)
    }

    /**
     * 第一行：候选分类，只写末级名称，重名时写成“父 / 子”。
     * 选中的分类两行都没有时（例如从完整分类里选的）补到最前面。
     */
    fun firstRow(
        categories: List<Category>,
        candidates: List<Category>,
        secondaryPicks: List<Category>,
        selectedId: String?,
    ): List<CategoryChoice> {
        val selected = categories.firstOrNull { it.id == selectedId }
        val shownElsewhere = selected == null || candidates.any { it.id == selected.id } ||
            secondaryPicks.any { it.id == selected.id || it.parentId == selected.id }
        val shown = if (shownElsewhere) candidates
            else (listOfNotNull(selected) + candidates).take(CategoryPredictor.MAX_CANDIDATES)
        val repeated = shown.groupingBy { it.name }.eachCount().filterValues { it > 1 }.keys
        return shown.map { category ->
            val label = if (category.name in repeated) CategorySelection.label(categories, category.id) else null
            CategoryChoice(category, label ?: category.name)
        }
    }

    /** 第二行：所选一级分类下、第一行还没有的二级分类。 */
    fun secondRow(candidates: List<Category>, secondaryPicks: List<Category>): List<Category> {
        val shown = candidates.mapTo(mutableSetOf()) { it.id }
        return secondaryPicks.filter { it.id !in shown }
    }
}
