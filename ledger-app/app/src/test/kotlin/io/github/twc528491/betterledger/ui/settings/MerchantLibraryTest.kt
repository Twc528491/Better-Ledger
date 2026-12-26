package io.github.twc528491.betterledger.ui.settings

import io.github.twc528491.betterledger.data.local.entity.MerchantCategoryEntity
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Merchant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MerchantLibraryTest {

    private fun category(id: String, sort: Int, type: CategoryType = CategoryType.EXPENSE, archived: Boolean = false, parent: String? = null) =
        Category(id = id, ledgerId = "l", name = id, type = type, parentId = parent, sortOrder = sort, isArchived = archived)

    private fun merchant(id: String, archived: Boolean = false) =
        Merchant(id = id, ledgerId = "l", name = id, createdAt = 0, isArchived = archived)

    private val library = MerchantLibrary.of(
        merchants = listOf(merchant("cafe"), merchant("shop"), merchant("old"), merchant("gone", archived = true)),
        categories = listOf(
            category("salary", 0, CategoryType.INCOME), category("bus", 1), category("food", 0), category("closed", 2, archived = true),
            category("lunch", 0, parent = "food"),
        ),
        links = listOf(
            MerchantCategoryEntity("cafe", "salary"), MerchantCategoryEntity("cafe", "food"),
            MerchantCategoryEntity("old", "closed"), MerchantCategoryEntity("gone", "bus"),
        ),
    )

    @Test
    fun filtersOnlyListCategoriesThatHaveMerchantsExpensesFirst() {
        assertEquals(listOf("food", "salary"), library.filters.map { it.id })
        assertTrue(library.hasUnlinked)
        assertEquals(listOf("cafe"), library.shown("salary", null).map { it.id })
        assertEquals(listOf("shop", "old"), library.shown("unlinked", null).map { it.id })
    }

    @Test
    fun searchLooksThroughEveryMerchantInUse() {
        assertEquals(listOf("shop"), library.shown("food", " SH ").map { it.id })
        assertEquals(emptyList<String>(), library.shown(null, "gone").map { it.id })
        assertEquals(3, library.shown(null, "").size)
    }

    @Test
    fun theShortListKeepsWhatIsAlreadyChosen() {
        assertEquals(listOf("food", "salary"), library.shortList(setOf("salary"), 1).map { it.id })
        assertEquals("food", library.mainCategoryOf(merchant("cafe"))?.id)
        assertEquals(listOf("closed"), library.linksOf(merchant("old")).map { it.id })
    }
}
