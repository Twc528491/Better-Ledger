package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import java.math.BigDecimal

/**
 * 账单页的筛选条件与搜索词（纯规则，可 JVM 测试）。
 * 分类条件选一级分类时包含其全部子分类，与统计、预算的汇总口径一致。
 */
data class TransactionFilter(
    val type: TransactionType? = null,
    val categoryId: String? = null,
    val accountId: String? = null,
    val tagId: String? = null,
    val query: String = "",
) {
    /** 有搜索词：搜索范围为全部月份。 */
    val isSearching: Boolean get() = query.isNotBlank()

    /** 筛选面板中的条件（不含搜索词）。 */
    val hasConditions: Boolean
        get() = type != null || categoryId != null || accountId != null || tagId != null

    val isActive: Boolean get() = isSearching || hasConditions

    /** 切换类型；已选分类不属于新类型时一并清除。 */
    fun withType(newType: TransactionType?, categories: List<Category>): TransactionFilter {
        val categoryType = categories.firstOrNull { it.id == categoryId }?.type
        val keepCategory = newType == null || categoryType?.let { it.transactionType == newType } == true
        return copy(type = newType, categoryId = categoryId.takeIf { keepCategory })
    }

    fun withoutConditions(): TransactionFilter = TransactionFilter(query = query)

    /** 去掉已不存在的条件（切换账本、彻底删除后），避免看不见的条件把列表筛空。 */
    fun retainExisting(
        categoryIds: Set<String>,
        accountIds: Set<String>,
        tagIds: Set<String>,
    ): TransactionFilter = copy(
        categoryId = categoryId.takeIf { it in categoryIds },
        accountId = accountId.takeIf { it in accountIds },
        tagId = tagId.takeIf { it in tagIds },
    )

    /** 判断账单是否符合条件所需的名称与关联。 */
    class Lookup(
        val parentOf: Map<String, String?>,
        val categoryNames: Map<String, String>,
        val merchantNames: Map<String, String>,
        val tagIdsOf: Map<String, List<String>>,
    )

    fun matches(tx: Transaction, lookup: Lookup): Boolean =
        (type == null || tx.type == type) &&
            (accountId == null || tx.accountId == accountId || tx.targetAccountId == accountId) &&
            (categoryId == null || matchesCategory(tx.categoryId, lookup)) &&
            (tagId == null || tagId in lookup.tagIdsOf[tx.id].orEmpty()) &&
            (!isSearching || matchesQuery(tx, lookup))

    private fun matchesCategory(txCategoryId: String?, lookup: Lookup): Boolean =
        txCategoryId != null &&
            (txCategoryId == categoryId || lookup.parentOf[txCategoryId] == categoryId)

    private fun matchesQuery(tx: Transaction, lookup: Lookup): Boolean {
        val needle = query.trim()
        fun String?.hit() = this?.contains(needle, ignoreCase = true) == true
        return tx.note.hit() ||
            tx.merchantId?.let { lookup.merchantNames[it] }.hit() ||
            tx.categoryId?.let { lookup.categoryNames[it] }.hit() ||
            tx.categoryId?.let { lookup.parentOf[it] }?.let { lookup.categoryNames[it] }.hit() ||
            matchesAmount(tx.amount, needle)
    }

    companion object {
        private val AMOUNT = Regex("""\d+(\.\d{0,2})?""")

        /**
         * 搜索金额：只输入整数时匹配整数部分（35 → 35.00 ~ 35.99），带小数点时按前缀匹配（35.5 → 35.50 ~ 35.59）。
         * 中文输入法常把小数点、逗号和 ¥ 打成全角，一并接受。
         */
        internal fun matchesAmount(amountMinor: Long, query: String): Boolean {
            val text = query.trimStart('¥', '￥').replace("[,，]".toRegex(), "").replace('。', '.').trim()
            if (!AMOUNT.matches(text)) return false
            val amount = BigDecimal.valueOf(amountMinor, 2).toPlainString()
            return if ('.' in text) amount.startsWith(text) else amount.substringBefore('.') == text
        }
    }
}

/** 分类类型对应的交易类型。 */
val CategoryType.transactionType: TransactionType
    get() = when (this) {
        CategoryType.EXPENSE -> TransactionType.EXPENSE
        CategoryType.INCOME -> TransactionType.INCOME
    }
