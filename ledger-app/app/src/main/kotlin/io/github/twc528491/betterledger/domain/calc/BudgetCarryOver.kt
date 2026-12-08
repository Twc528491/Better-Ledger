package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Budget

/**
 * 沿用以前的预算（纯函数）：预算按月独立保存，新的月份还没有任何预算时，
 * 可以一次复制最近一个设置过预算的月份。
 */
object BudgetCarryOver {

    data class Source(val month: String, val budgets: List<Budget>)

    /**
     * [all]：账本的全部预算；[month]：目标月份（yyyy-MM，可按字符串比较先后）；
     * [activeCategoryIds]：未归档分类，已归档分类的预算不再沿用。
     * 目标月份已有预算、或之前没有可沿用的预算时返回 null。
     */
    fun sourceFor(all: List<Budget>, month: String, activeCategoryIds: Set<String>): Source? {
        if (all.any { it.month == month }) return null
        val usable = all.filter {
            it.month < month && (it.categoryId == null || it.categoryId in activeCategoryIds)
        }
        val latest = usable.maxOfOrNull { it.month } ?: return null
        return Source(latest, usable.filter { it.month == latest })
    }
}
