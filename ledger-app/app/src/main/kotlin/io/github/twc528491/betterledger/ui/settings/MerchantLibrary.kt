package io.github.twc528491.betterledger.ui.settings

import androidx.compose.runtime.Immutable
import io.github.twc528491.betterledger.data.local.entity.MerchantCategoryEntity
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Merchant

/** 商家页的数据：商家、一级分类和两者的关联。 */
@Immutable
internal data class MerchantLibrary(
    val active: List<Merchant> = emptyList(),
    val deleted: List<Merchant> = emptyList(),
    /** 使用中的一级分类：先支出后收入，各按用户的排序。 */
    val roots: List<Category> = emptyList(),
    private val links: Map<String, List<Category>> = emptyMap(),
) {
    /** 商家关联的分类：使用中的在前，已删除的在后。 */
    fun linksOf(merchant: Merchant): List<Category> = links[merchant.id].orEmpty()

    fun mainCategoryOf(merchant: Merchant): Category? = linksOf(merchant).firstOrNull()

    private fun isLinkedTo(merchant: Merchant, categoryId: String) = linksOf(merchant).any { it.id == categoryId }

    private fun isUnlinked(merchant: Merchant) = linksOf(merchant).none { !it.isArchived }

    /** 筛选条：只列有商家的分类。 */
    val filters: List<Category> = roots.filter { root -> active.any { isLinkedTo(it, root.id) } }

    /** 没有关联到任何使用中的分类。 */
    val hasUnlinked: Boolean = active.any(::isUnlinked)

    /** [query] 非空时在全部商家里按名称找，不受筛选限制。 */
    fun shown(filter: String?, query: String?): List<Merchant> = when {
        query != null -> active.filter { it.name.contains(query.trim(), ignoreCase = true) }
        filter == null -> active
        roots.none { it.id == filter } -> active.filter(::isUnlinked)
        else -> active.filter { isLinkedTo(it, filter) }
    }

    /** 编辑面板默认列出的分类：排序最靠前的 [count] 个支出分类，加上已经选中的。 */
    fun shortList(selected: Set<String>, count: Int): List<Category> {
        val first = roots.filter { it.type == CategoryType.EXPENSE }.take(count).map { it.id }.toSet()
        return roots.filter { it.id in first || it.id in selected }
    }

    companion object {
        fun of(merchants: List<Merchant>, categories: List<Category>, links: List<MerchantCategoryEntity>): MerchantLibrary {
            val ordered = categories.filter { it.parentId == null }
                .sortedWith(compareBy({ it.isArchived }, { it.type != CategoryType.EXPENSE }, { it.sortOrder }))
            val rank = ordered.withIndex().associate { (index, category) -> category.id to index }
            return MerchantLibrary(
                active = merchants.filterNot { it.isArchived },
                deleted = merchants.filter { it.isArchived },
                roots = ordered.filterNot { it.isArchived },
                links = links.filter { it.categoryId in rank }.groupBy({ it.merchantId }, { rank.getValue(it.categoryId) })
                    .mapValues { (_, ranks) -> ranks.sorted().map(ordered::get) },
            )
        }
    }
}
