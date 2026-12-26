package io.github.twc528491.betterledger.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.local.database.AppDatabase
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.BudgetRepository
import io.github.twc528491.betterledger.data.repository.CategoryRepository
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.repository.MerchantRepository
import io.github.twc528491.betterledger.data.repository.TagRepository
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.util.UserFacingException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 分类、商家、标签、账本的编辑、重名和撤销：撤销只还原当时的那一批，保存要么都成功要么都不变。 */
@RunWith(AndroidJUnit4::class)
class OptionEditTest {
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var ledgers: LedgerRepository
    private lateinit var categories: CategoryRepository
    private lateinit var merchants: MerchantRepository
    private lateinit var tags: TagRepository
    private lateinit var ledgerId: String
    private var previousLedger: String? = null

    @Before
    fun setUp() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        settings = SettingsRepository(context)
        previousLedger = settings.currentLedgerId.first()
        ledgers = LedgerRepository(db, settings)
        categories = CategoryRepository(db)
        merchants = MerchantRepository(db)
        tags = TagRepository(db)
        ledgerId = ledgers.createLedger("日常").id
    }

    @After
    fun tearDown() = runBlocking {
        settings.setCurrentLedgerId(previousLedger)
        db.close()
    }

    private suspend fun archivedCategories() = db.categoryDao().getByLedger(ledgerId).filter { it.isArchived }.map { it.id }.toSet()

    private fun Result<*>.reason(): Int = (exceptionOrNull() as UserFacingException).messageRes

    @Test
    fun undoingACategoryDeletionLeavesEarlierDeletionsAlone() = runBlocking {
        val root = categories.addCategory(ledgerId, "手作", CategoryType.EXPENSE).getOrThrow().id
        val kept = categories.addCategory(ledgerId, "布料", CategoryType.EXPENSE, root).getOrThrow().id
        val earlier = categories.addCategory(ledgerId, "毛线", CategoryType.EXPENSE, root).getOrThrow().id
        assertEquals(listOf(earlier), categories.delete(earlier).getOrThrow())

        val changed = categories.delete(root).getOrThrow()
        assertEquals(setOf(root, kept), changed.toSet())
        assertEquals(emptyList<String>(), categories.delete(root).getOrThrow())
        assertEquals(setOf(root, kept, earlier), archivedCategories())
        categories.setArchived(changed, false).getOrThrow()
        assertEquals(setOf(earlier), archivedCategories())
    }

    @Test
    fun restoringAChildBringsItsRootAndUndoPutsBothBack() = runBlocking {
        val root = categories.addCategory(ledgerId, "手作", CategoryType.EXPENSE).getOrThrow().id
        val child = categories.addCategory(ledgerId, "布料", CategoryType.EXPENSE, root).getOrThrow().id
        val other = categories.addCategory(ledgerId, "毛线", CategoryType.EXPENSE, root).getOrThrow().id
        categories.delete(root).getOrThrow()

        val restored = categories.restore(child).getOrThrow()
        assertEquals(setOf(root, child), restored.toSet())
        // 连点两次“恢复”：第二次什么都没改，返回空列表，界面据此不再提示。
        assertEquals(emptyList<String>(), categories.restore(child).getOrThrow())
        assertEquals(setOf(other), archivedCategories())
        categories.setArchived(restored, true).getOrThrow()
        assertEquals(setOf(root, child, other), archivedCategories())

        // 恢复一级只恢复它自己。
        assertEquals(listOf(root), categories.restore(root).getOrThrow())
        assertEquals(setOf(child, other), archivedCategories())

        // 撤销时，期间新加的二级也一起归档，不留下看不见父级的。
        val added = categories.addCategory(ledgerId, "针线", CategoryType.EXPENSE, root).getOrThrow().id
        categories.setArchived(listOf(root), true).getOrThrow()
        assertEquals(setOf(root, child, other, added), archivedCategories())
    }

    @Test
    fun savingACategoryChangesNameAndIconTogetherOrNotAtAll() = runBlocking {
        val category = categories.addCategory(ledgerId, "手作", CategoryType.EXPENSE, iconKey = "gift").getOrThrow()
        assertTrue(categories.save(category.id, "编织", "x".repeat(100)).isFailure)
        assertEquals("手作", categories.getById(category.id)!!.name)
        assertEquals(R.string.err_category_duplicate, categories.save(category.id, "餐饮", null).reason())
        assertEquals("gift", categories.getById(category.id)!!.iconKey)

        val deleted = categories.addCategory(ledgerId, "陶艺", CategoryType.EXPENSE).getOrThrow().id
        categories.delete(deleted).getOrThrow()
        assertEquals(R.string.err_duplicate_deleted, categories.save(category.id, " 陶艺 ", null).reason())

        categories.save(category.id, " 编织 ", null).getOrThrow()
        assertEquals("编织", categories.getById(category.id)!!.name)
        assertEquals(null, categories.getById(category.id)!!.iconKey)
    }

    @Test
    fun savingAMerchantChangesNameAndCategoriesTogetherOrNotAtAll() = runBlocking {
        val food = db.categoryDao().getByLedger(ledgerId).first { it.name == "餐饮" }.id
        val transit = db.categoryDao().getByLedger(ledgerId).first { it.name == "交通" }.id
        val shop = merchants.addMerchant(ledgerId, "街角面馆", setOf(food)).getOrThrow()
        assertTrue(merchants.save(shop.id, "面馆", setOf("missing")).isFailure)
        assertEquals("街角面馆", merchants.getByLedger(ledgerId).single().name)
        assertEquals(setOf(food), merchants.getCategoryIdsByMerchant(shop.id))

        merchants.save(shop.id, " 面馆 ", setOf(transit)).getOrThrow()
        assertEquals("面馆", merchants.getByLedger(ledgerId).single().name)
        assertEquals(setOf(transit), merchants.getCategoryIdsByMerchant(shop.id))

        // 删除和撤销不动名称和关联。
        merchants.delete(shop.id).getOrThrow()
        merchants.setArchived(shop.id, false).getOrThrow()
        assertEquals(setOf(transit), merchants.getCategoryIdsByMerchant(shop.id))
        assertFalse(merchants.getByLedger(ledgerId).single().isArchived)
    }

    @Test
    fun undoingABudgetDeletionGoesBackToItsOwnMonthAndNeverOverwrites() = runBlocking {
        val budgets = BudgetRepository(db, categories)
        val food = db.categoryDao().getByLedger(ledgerId).first { it.name == "餐饮" }.id
        budgets.setBudget(ledgerId, "2026-11", food, 80_000, "CNY").getOrThrow()
        budgets.setBudget(ledgerId, "2026-11", null, 500_000, "CNY").getOrThrow()
        val removed = budgets.getByMonth(ledgerId, "2026-11").first { it.categoryId == food }
        budgets.deleteBudget(removed.ledgerId, removed.month, removed.categoryId).getOrThrow()

        // 期间切换了账本，仍写回原来的账本和月份。
        val other = ledgers.createLedger("旅行").id
        assertTrue(budgets.restoreBudget(removed).getOrThrow())
        assertTrue(budgets.getByMonth(other, "2026-11").isEmpty())
        assertEquals(setOf(null to 500_000L, food to 80_000L), budgets.getByMonth(ledgerId, "2026-11").map { it.categoryId to it.amount }.toSet())

        // 已经重新设过就不覆盖。
        budgets.deleteBudget(ledgerId, "2026-11", food).getOrThrow()
        budgets.setBudget(ledgerId, "2026-11", food, 90_000, "CNY").getOrThrow()
        assertFalse(budgets.restoreBudget(removed).getOrThrow())
        assertEquals(90_000L, budgets.getByMonth(ledgerId, "2026-11").first { it.categoryId == food }.amount)
    }

    @Test
    fun tagNamesStayUniqueAndTheReasonSaysWhereTheOtherOneIs() = runBlocking {
        val trip = tags.addTag(ledgerId, " 出差 ").getOrThrow()
        val home = tags.addTag(ledgerId, "家庭").getOrThrow()
        assertEquals(R.string.err_tag_duplicate, tags.addTag(ledgerId, "出差").reason())
        assertEquals(R.string.err_tag_duplicate, tags.rename(home.id, "出差").reason())
        tags.setArchived(trip.id, true).getOrThrow()
        assertEquals(R.string.err_duplicate_deleted, tags.addTag(ledgerId, "出差").reason())
        assertEquals(R.string.err_duplicate_deleted, tags.rename(home.id, " 出差").reason())
        assertEquals(R.string.err_name_empty, tags.rename(home.id, "  ").reason())
        tags.rename(home.id, " 家庭 ").getOrThrow()
        tags.rename(home.id, "家人").getOrThrow()
        // 撤销删除，只还原这一个。
        tags.setArchived(trip.id, false).getOrThrow()
        assertEquals(listOf("出差" to false, "家人" to false), tags.getByLedger(ledgerId).map { it.name to it.isArchived })
        // 别的账本可以有同名标签。
        assertTrue(tags.addTag(ledgers.createLedger("旅行").id, "出差").isSuccess)
    }

    @Test
    fun ledgerNamesStayUniqueButOldDuplicatesKeepWorking() = runBlocking {
        val travel = ledgers.createLedger("旅行")
        fun createReason() = runCatching { runBlocking { ledgers.createLedger("旅行") } }.reason()
        assertEquals(R.string.err_ledger_duplicate, createReason())
        ledgers.setLedgerArchived(travel.id, true).getOrThrow()
        assertEquals(R.string.err_duplicate_archived, createReason())
        assertEquals(R.string.err_duplicate_archived, ledgers.renameLedger(ledgerId, "旅行").reason())
        ledgers.setLedgerArchived(travel.id, false).getOrThrow()
        assertFalse(ledgers.getLedger(travel.id)!!.isArchived)

        // 以前已经同名的：名称没改就不查。
        db.ledgerDao().update(db.ledgerDao().getById(travel.id)!!.copy(name = "日常"))
        ledgers.renameLedger(travel.id, "日常").getOrThrow()
        ledgers.renameLedger(travel.id, "旅行").getOrThrow()
        assertEquals("旅行", ledgers.getLedger(travel.id)!!.name)
    }

    @Test
    fun theLedgerInUseIsNeverArchived() = runBlocking {
        val travel = ledgers.createLedger("旅行")
        ledgers.archiveLedger(travel.id).getOrThrow()
        ledgers.setLedgerArchived(travel.id, false).getOrThrow()
        // 恢复后又切换了过去：撤销“恢复”会被拒绝，当前账本不变。
        ledgers.setCurrentLedger(travel.id)
        assertEquals(R.string.err_archive_current_ledger, ledgers.archiveLedger(travel.id).reason())
        assertEquals(travel.id, ledgers.currentLedger.first()!!.id)
        assertFalse(ledgers.getLedger(travel.id)!!.isArchived)
    }

    @Test
    fun archivingAnAccountCanBeUndoneAndEditingNeverUnarchives() = runBlocking {
        val accounts = AccountRepository(db)
        val card = accounts.addAccount("旅行卡", AccountType.BANK, "CNY", 0, 1_000).getOrThrow()
        accounts.setArchived(card.id, true).getOrThrow()
        // 编辑面板拿着归档前的快照保存，不会把账户改回未归档。
        assertTrue(accounts.updateAccount(card, "备用卡", card.type, 0, 1_000).getOrThrow().isArchived)
        accounts.setArchived(card.id, false).getOrThrow()
        val restored = accounts.getAccount(card.id)!!
        assertFalse(restored.isArchived)
        assertEquals("备用卡", restored.name)
    }

    @Test
    fun newAccountChecksItsInterestRate() = runBlocking {
        val accounts = AccountRepository(db)
        val rejected = accounts.addAccount("理财", AccountType.INVESTMENT, "CNY", 0, 1_000, isInterestBearing = true, annualRateBps = 10_001)
        assertEquals(R.string.err_annual_rate_invalid, rejected.reason())
        assertTrue(accounts.observeAll().first().none { it.name == "理财" })

        val saved = accounts.addAccount("理财", AccountType.INVESTMENT, "CNY", 0, 1_000, isInterestBearing = true, annualRateBps = 185).getOrThrow()
        assertEquals(185, accounts.getAccount(saved.id)!!.annualRateBps)
        // 没打开“会产生利息”时，留下的利率不保存。
        val plain = accounts.addAccount("现金", AccountType.CASH, "CNY", 0, 1_000, annualRateBps = 185).getOrThrow()
        assertEquals(null, accounts.getAccount(plain.id)!!.annualRateBps)
    }
}
