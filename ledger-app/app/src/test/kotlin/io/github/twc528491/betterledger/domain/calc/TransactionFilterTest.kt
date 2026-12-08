package io.github.twc528491.betterledger.domain.calc

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionFilterTest {

    private val lookup = TransactionFilter.Lookup(
        parentOf = mapOf("food" to null, "breakfast" to "food", "transit" to null, "salary" to null),
        categoryNames = mapOf("food" to "餐饮", "breakfast" to "早餐", "transit" to "交通", "salary" to "工资"),
        merchantNames = mapOf("m1" to "Luckin 咖啡"),
        tagIdsOf = mapOf("t1" to listOf("trip")),
    )

    private val categories = listOf(
        category("food", CategoryType.EXPENSE),
        category("breakfast", CategoryType.EXPENSE, parentId = "food"),
        category("salary", CategoryType.INCOME),
    )

    @Test
    fun rootCategoryIncludesItsChildren() {
        val filter = TransactionFilter(categoryId = "food")
        assertTrue(filter.matches(tx(categoryId = "food"), lookup))
        assertTrue(filter.matches(tx(categoryId = "breakfast"), lookup))
        assertFalse(filter.matches(tx(categoryId = "transit"), lookup))
        assertFalse(filter.matches(tx(type = TransactionType.TRANSFER, categoryId = null), lookup))
    }

    @Test
    fun childCategoryExcludesParentAndSiblings() {
        val filter = TransactionFilter(categoryId = "breakfast")
        assertTrue(filter.matches(tx(categoryId = "breakfast"), lookup))
        assertFalse(filter.matches(tx(categoryId = "food"), lookup))
    }

    @Test
    fun accountMatchesEitherSideOfTransfer() {
        val transfer = tx(type = TransactionType.TRANSFER, accountId = "a", targetAccountId = "b", categoryId = null)
        assertTrue(TransactionFilter(accountId = "a").matches(transfer, lookup))
        assertTrue(TransactionFilter(accountId = "b").matches(transfer, lookup))
        assertFalse(TransactionFilter(accountId = "c").matches(transfer, lookup))
    }

    @Test
    fun conditionsCombine() {
        val filter = TransactionFilter(type = TransactionType.EXPENSE, categoryId = "food", tagId = "trip", query = "聚餐")
        assertTrue(filter.matches(tx(id = "t1", categoryId = "breakfast", note = "同事聚餐"), lookup))
        assertFalse(filter.matches(tx(id = "t2", categoryId = "breakfast", note = "同事聚餐"), lookup))
        assertFalse(filter.matches(tx(id = "t1", categoryId = "breakfast", note = "一个人"), lookup))
    }

    @Test
    fun queryMatchesNoteMerchantCategoryAndParentName() {
        fun search(query: String, tx: Transaction) = TransactionFilter(query = query).matches(tx, lookup)
        assertTrue(search(" 聚餐 ", tx(note = "同事聚餐")))
        assertTrue(search("luckin", tx(merchantId = "m1")))
        assertTrue(search("早餐", tx(categoryId = "breakfast")))
        assertTrue(search("餐饮", tx(categoryId = "breakfast")))
        assertFalse(search("餐饮", tx(categoryId = "transit")))
    }

    @Test
    fun queryMatchesAmount() {
        assertTrue(TransactionFilter.matchesAmount(3553, "35"))
        assertTrue(TransactionFilter.matchesAmount(3553, "35.5"))
        assertTrue(TransactionFilter.matchesAmount(3553, "¥35.53"))
        // 中文输入法的全角符号
        assertTrue(TransactionFilter.matchesAmount(3553, "￥35。5"))
        assertTrue(TransactionFilter.matchesAmount(123456, "1，234。56"))
        assertTrue(TransactionFilter.matchesAmount(123456, "1,234"))
        assertFalse(TransactionFilter.matchesAmount(13553, "35"))
        assertFalse(TransactionFilter.matchesAmount(35000, "35"))
        assertFalse(TransactionFilter.matchesAmount(3553, "35.6"))
        assertFalse(TransactionFilter.matchesAmount(3553, "咖啡"))
        assertFalse(TransactionFilter.matchesAmount(3553, "."))
    }

    @Test
    fun blankQueryIsNotASearch() {
        assertFalse(TransactionFilter(query = "  ").isSearching)
        assertFalse(TransactionFilter(query = "  ").isActive)
        assertTrue(TransactionFilter(query = "  ").matches(tx(), lookup))
    }

    @Test
    fun switchingTypeDropsIncompatibleCategoryOnly() {
        val food = TransactionFilter(categoryId = "breakfast")
        assertEquals("breakfast", food.withType(TransactionType.EXPENSE, categories).categoryId)
        assertNull(food.withType(TransactionType.INCOME, categories).categoryId)
        assertNull(food.withType(TransactionType.TRANSFER, categories).categoryId)
        assertEquals("breakfast", food.withType(null, categories).categoryId)
    }

    @Test
    fun conditionsThatNoLongerExistAreDropped() {
        val filter = TransactionFilter(
            type = TransactionType.EXPENSE, categoryId = "gone", accountId = "a", tagId = "gone", query = "x",
        ).retainExisting(setOf("food"), setOf("a"), emptySet())
        assertEquals(TransactionFilter(type = TransactionType.EXPENSE, accountId = "a", query = "x"), filter)
    }

    @Test
    fun clearingConditionsKeepsSearch() {
        val cleared = TransactionFilter(type = TransactionType.INCOME, accountId = "a", query = "咖啡").withoutConditions()
        assertEquals(TransactionFilter(query = "咖啡"), cleared)
    }

    private fun category(id: String, type: CategoryType, parentId: String? = null) =
        Category(id = id, ledgerId = "l", name = id, type = type, parentId = parentId, sortOrder = 0, isArchived = false)

    private fun tx(
        id: String = "t",
        type: TransactionType = TransactionType.EXPENSE,
        accountId: String = "a",
        targetAccountId: String? = null,
        categoryId: String? = "food",
        merchantId: String? = null,
        note: String? = null,
    ) = Transaction(
        id = id, ledgerId = "l", type = type, amount = 999_999_00L, currency = "CNY", accountId = accountId,
        targetAccountId = targetAccountId, categoryId = categoryId, merchantId = merchantId, note = note,
        transactionTime = 0L, createdAt = 0L, updatedAt = 0L, isDeleted = false,
    )
}
