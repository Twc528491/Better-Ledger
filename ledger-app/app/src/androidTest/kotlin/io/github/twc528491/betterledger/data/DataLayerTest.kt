package io.github.twc528491.betterledger.data

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.local.database.AppDatabase
import io.github.twc528491.betterledger.data.local.entity.CategoryEntity
import io.github.twc528491.betterledger.data.local.entity.LedgerEntity
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.BudgetRepository
import io.github.twc528491.betterledger.data.repository.CategoryRepository
import io.github.twc528491.betterledger.data.repository.DefaultSeed
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.repository.MerchantRepository
import io.github.twc528491.betterledger.data.repository.TagRepository
import io.github.twc528491.betterledger.data.repository.TransactionDraft
import io.github.twc528491.betterledger.data.repository.TransactionRepository
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.UserFacingException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.YearMonth
import java.util.UUID

/**
 * 数据层端到端测试（仪器测试，在真机 / 模拟器上运行 Room + Repository）。
 * 覆盖 MVP.md 完成标准中的核心逻辑：余额、收支、预算、转账、归档、软删除。
 */
@RunWith(AndroidJUnit4::class)
class DataLayerTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var ledgerRepo: LedgerRepository
    private lateinit var accountRepo: AccountRepository
    private lateinit var categoryRepo: CategoryRepository
    private lateinit var txRepo: TransactionRepository
    private lateinit var budgetRepo: BudgetRepository
    private lateinit var merchantRepo: MerchantRepository
    private lateinit var tagRepo: TagRepository

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settings = SettingsRepository(context)
        ledgerRepo = LedgerRepository(db, settings)
        accountRepo = AccountRepository(db)
        categoryRepo = CategoryRepository(db)
        txRepo = TransactionRepository(db)
        budgetRepo = BudgetRepository(db, categoryRepo)
        merchantRepo = MerchantRepository(db)
        tagRepo = TagRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun seededLedgerId(): String {
        ledgerRepo.ensureDefaultLedger()
        return db.ledgerDao().getAll().first().id
    }

    @Test
    fun `首次启动创建默认账本与种子数据`() = runTest {
        ledgerRepo.ensureDefaultLedger()
        val ledgers = db.ledgerDao().getAll()
        assertEquals(1, ledgers.size)
        assertEquals(DefaultSeed.LEDGER_NAME_KEY, ledgers[0].name)
        assertEquals("CNY", ledgers[0].baseCurrency)
        // 固定种子规模，防止新增类别漏接到新账本初始化。
        assertEquals(32, DefaultSeed.EXPENSE_CATEGORIES.size)
        assertEquals(17, DefaultSeed.INCOME_CATEGORIES.size)
        assertEquals(
            DefaultSeed.EXPENSE_CATEGORIES.size + DefaultSeed.INCOME_CATEGORIES.size,
            db.categoryDao().getAll().size,
        )
        assertEquals(
            DefaultSeed.EXPENSE_CATEGORIES.size,
            db.categoryDao().getByLedgerAndType(ledgers[0].id, CategoryType.EXPENSE).size,
        )
        assertEquals(
            DefaultSeed.INCOME_CATEGORIES.size,
            db.categoryDao().getByLedgerAndType(ledgers[0].id, CategoryType.INCOME).size,
        )
        // 种子现金账户
        assertEquals(1, db.accountDao().getAll().size)
        assertEquals(ledgers[0].id, settings.currentLedgerId.first())
        // 幂等
        ledgerRepo.ensureDefaultLedger()
        assertEquals(1, db.ledgerDao().getAll().size)
    }

    @Test
    fun `支出收入与转账的余额计算`() = runTest {
        val ledgerId = seededLedgerId()
        val cashId = db.accountDao().getAll().first().id
        accountRepo.addAccount("银行卡", AccountType.BANK, "CNY", 0L, TimeUtils.now())
        val bankId = db.accountDao().getAll().first { it.name == "银行卡" }.id
        val foodId = db.categoryDao().getByLedgerAndType(ledgerId, CategoryType.EXPENSE).first().id
        val salaryId = db.categoryDao().getByLedgerAndType(ledgerId, CategoryType.INCOME).first().id

        // 支出 25.00、收入 3000.00
        txRepo.add(TransactionDraft(ledgerId, TransactionType.EXPENSE, 2500, "CNY", cashId, categoryId = foodId, transactionTime = TimeUtils.now()))
        txRepo.add(TransactionDraft(ledgerId, TransactionType.INCOME, 300000, "CNY", cashId, categoryId = salaryId, transactionTime = TimeUtils.now()))

        val balances = accountRepo.observeWithBalances().first()
        assertEquals(297500L, balances.first { it.account.id == cashId }.balance)

        // 转账 100.00 现金 → 银行卡：不影响收支、余额方向正确
        txRepo.add(TransactionDraft(ledgerId, TransactionType.TRANSFER, 10000, "CNY", cashId, targetAccountId = bankId, transactionTime = TimeUtils.now()))
        val balances2 = accountRepo.observeWithBalances().first()
        assertEquals(287500L, balances2.first { it.account.id == cashId }.balance)
        assertEquals(10000L, balances2.first { it.account.id == bankId }.balance)

        // 收支合计不受转账影响
        val start = TimeUtils.monthStartMs(YearMonth.now())
        val end = TimeUtils.monthEndMs(YearMonth.now())
        val (income, expense) = txRepo.incomeExpenseBetween(ledgerId, start, end)
        assertEquals(300000L, income)
        assertEquals(2500L, expense)
    }

    @Test
    fun `交易约束全部生效`() = runTest {
        val ledgerId = seededLedgerId()
        val cashId = db.accountDao().getAll().first().id
        val foodId = db.categoryDao().getByLedgerAndType(ledgerId, CategoryType.EXPENSE).first().id
        val salaryId = db.categoryDao().getByLedgerAndType(ledgerId, CategoryType.INCOME).first().id
        val now = TimeUtils.now()

        fun msgOf(result: Result<*>) = (result.exceptionOrNull() as? UserFacingException)?.messageRes

        // 金额必须为正
        assertEquals(R.string.err_amount_positive, msgOf(txRepo.add(TransactionDraft(ledgerId, TransactionType.EXPENSE, 0, "CNY", cashId, categoryId = foodId, transactionTime = now))))
        // 支出不能关联收入分类
        assertEquals(R.string.err_category_type_mismatch, msgOf(txRepo.add(TransactionDraft(ledgerId, TransactionType.EXPENSE, 100, "CNY", cashId, categoryId = salaryId, transactionTime = now))))
        // 支出必须填分类
        assertEquals(R.string.err_select_category, msgOf(txRepo.add(TransactionDraft(ledgerId, TransactionType.EXPENSE, 100, "CNY", cashId, transactionTime = now))))
        // 转账必须有转入账户且不能相同
        assertEquals(R.string.err_select_target_account, msgOf(txRepo.add(TransactionDraft(ledgerId, TransactionType.TRANSFER, 100, "CNY", cashId, transactionTime = now))))
        assertEquals(R.string.err_same_transfer_accounts, msgOf(txRepo.add(TransactionDraft(ledgerId, TransactionType.TRANSFER, 100, "CNY", cashId, targetAccountId = cashId, transactionTime = now))))
        // 转账不设置分类
        assertEquals(R.string.err_transfer_no_category, msgOf(txRepo.add(TransactionDraft(ledgerId, TransactionType.TRANSFER, 100, "CNY", cashId, targetAccountId = "other", categoryId = foodId, transactionTime = now))))
        // 时间不能早于账户初始时间
        val early = now - 1000
        assertEquals(R.string.err_time_before_account_start, msgOf(txRepo.add(TransactionDraft(ledgerId, TransactionType.EXPENSE, 100, "CNY", cashId, categoryId = foodId, transactionTime = early))))
        // 币种必须与账本一致
        assertEquals(R.string.err_currency_mismatch, msgOf(txRepo.add(TransactionDraft(ledgerId, TransactionType.EXPENSE, 100, "USD", cashId, categoryId = foodId, transactionTime = now))))
    }

    @Test
    fun `分类第一次记账的时刻不受补记旧账和回收站影响，换色规则接到数据库`() = runTest {
        val ledgerId = seededLedgerId()
        val cashId = db.accountDao().getAll().first().id
        val food = db.categoryDao().getByLedgerAndType(ledgerId, CategoryType.EXPENSE).first { it.name == "餐饮" }
        val custom = categoryRepo.addCategory(ledgerId, "手作收藏", CategoryType.EXPENSE).getOrThrow()
        suspend fun row(id: String) = db.transactionDao().observeCategoryFirstUse().first().first { it.categoryId == id }.firstUsedAt
        val start = db.accountDao().getAll().first().initialBalanceTime
        val first = txRepo.add(TransactionDraft(ledgerId, TransactionType.EXPENSE, 100, "CNY", cashId, categoryId = custom.id, transactionTime = TimeUtils.now())).getOrThrow()
        val usedAt = row(custom.id)
        txRepo.add(
            TransactionDraft(ledgerId, TransactionType.EXPENSE, 200, "CNY", cashId, categoryId = custom.id, transactionTime = start - 86_400_000L),
            moveAccountStart = true,
        ).getOrThrow()
        assertEquals(usedAt, row(custom.id))
        txRepo.softDelete(first.id).getOrThrow()
        assertEquals(usedAt, row(custom.id))

        categoryRepo.save(food.id, "吃的", food.iconKey).getOrThrow()
        val slots = categoryRepo.colorSlots.first()
        assertEquals(0, slots[food.id])
        assertEquals(28, slots[custom.id])
    }

    @Test
    fun `交易关联实体必须属于同一账本且失败不留半条交易`() = runTest {
        val ledgerId = seededLedgerId()
        val otherLedger = ledgerRepo.createLedger("其他账本")
        val cashId = db.accountDao().getAll().first().id
        val foodId = db.categoryDao().getByLedgerAndType(ledgerId, CategoryType.EXPENSE).first().id
        val otherTag = tagRepo.addTag(otherLedger.id, "其他账本标签").getOrThrow()
        val otherMerchant = merchantRepo.addMerchant(otherLedger.id, "其他账本商家").getOrThrow()

        val invalidTag = txRepo.add(
            TransactionDraft(
                ledgerId,
                TransactionType.EXPENSE,
                100,
                "CNY",
                cashId,
                categoryId = foodId,
                tagIds = listOf(otherTag.id),
                transactionTime = TimeUtils.now(),
            )
        )
        assertTrue(invalidTag.isFailure)
        assertEquals(0, db.transactionDao().getAll().size)

        val invalidMerchant = txRepo.add(
            TransactionDraft(
                ledgerId,
                TransactionType.EXPENSE,
                100,
                "CNY",
                cashId,
                categoryId = foodId,
                merchantId = otherMerchant.id,
                transactionTime = TimeUtils.now(),
            )
        )
        assertTrue(invalidMerchant.isFailure)
        assertEquals(0, db.transactionDao().getAll().size)
    }

    @Test
    fun `转入账户的初始时间不能越过已有转账`() = runTest {
        val ledgerId = seededLedgerId()
        val cash = accountRepo.observeAll().first().first()
        val baseTime = cash.initialBalanceTime
        val bank = accountRepo.addAccount(
            "银行卡",
            AccountType.BANK,
            "CNY",
            0L,
            baseTime,
        ).getOrThrow()
        val transferTime = baseTime + 1_000
        txRepo.add(
            TransactionDraft(
                ledgerId,
                TransactionType.TRANSFER,
                100,
                "CNY",
                cash.id,
                targetAccountId = bank.id,
                transactionTime = transferTime,
            )
        ).getOrThrow()

        val result = accountRepo.updateAccount(
            bank,
            bank.name,
            bank.type,
            bank.initialBalance,
            transferTime + 1,
        )
        assertTrue(result.isFailure)
    }

    @Test
    fun `软删除进回收站并可恢复`() = runTest {
        val ledgerId = seededLedgerId()
        val cashId = db.accountDao().getAll().first().id
        val foodId = db.categoryDao().getByLedgerAndType(ledgerId, CategoryType.EXPENSE).first().id
        val tx = txRepo.add(TransactionDraft(ledgerId, TransactionType.EXPENSE, 500, "CNY", cashId, categoryId = foodId, transactionTime = TimeUtils.now())).getOrThrow()

        txRepo.softDelete(tx.id)
        assertTrue(txRepo.observeByLedger(ledgerId).first().isEmpty())
        assertEquals(1, txRepo.observeRecycleBin(ledgerId).first().size)

        txRepo.restore(tx.id)
        assertEquals(1, txRepo.observeByLedger(ledgerId).first().size)
        assertTrue(txRepo.observeRecycleBin(ledgerId).first().isEmpty())
    }

    @Test
    fun `商家与分类删除仅软归档并保留交易引用`() = runTest {
        val ledgerId = seededLedgerId()
        val cashId = db.accountDao().getAll().first().id
        val category = categoryRepo.getByLedger(ledgerId)
            .first { it.type == CategoryType.EXPENSE && !it.isArchived }
        val merchant = merchantRepo.addMerchant(ledgerId, "测试商家").getOrThrow()
        val tx = txRepo.add(
            TransactionDraft(
                ledgerId,
                TransactionType.EXPENSE,
                100,
                "CNY",
                cashId,
                categoryId = category.id,
                merchantId = merchant.id,
                transactionTime = TimeUtils.now(),
            ),
        ).getOrThrow()

        assertTrue(categoryRepo.delete(category.id).isSuccess)
        assertTrue(merchantRepo.delete(merchant.id).isSuccess)

        assertTrue(db.categoryDao().getById(category.id)!!.isArchived)
        assertTrue(db.merchantDao().getById(merchant.id)!!.isArchived)
        val preserved = txRepo.getById(tx.id)!!
        assertEquals(category.id, preserved.categoryId)
        assertEquals(merchant.id, preserved.merchantId)
        assertEquals(1, txRepo.observeByLedger(ledgerId).first().size)
    }

    @Test
    fun `补记早于账户初始时间的账单可确认后提前初始时间`() = runTest {
        val ledgerId = seededLedgerId()
        val cash = accountRepo.observeAll().first().first()
        val foodId = db.categoryDao().getByLedgerAndType(ledgerId, CategoryType.EXPENSE).first().id
        val yesterday = cash.initialBalanceTime - 24 * 3_600_000L
        val draft = TransactionDraft(
            ledgerId, TransactionType.EXPENSE, 500, "CNY", cash.id, categoryId = foodId, transactionTime = yesterday,
        )
        val error = txRepo.add(draft).exceptionOrNull() as UserFacingException
        assertEquals(R.string.err_time_before_account_start, error.messageRes)

        // 其他校验不通过时整体回滚，初始时间不变。
        assertTrue(txRepo.add(draft.copy(categoryId = null), moveAccountStart = true).isFailure)
        assertEquals(cash.initialBalanceTime, accountRepo.getAccount(cash.id)!!.initialBalanceTime)

        txRepo.add(draft, moveAccountStart = true).getOrThrow()
        val moved = accountRepo.getAccount(cash.id)!!
        assertEquals(TimeUtils.dayStartMs(yesterday), moved.initialBalanceTime)
        assertEquals(cash.initialBalance, moved.initialBalance)
        assertEquals(cash.initialBalance - 500, accountRepo.observeWithBalances().first().first().balance)
        // 同一天更早的账单不再需要确认。
        txRepo.add(draft.copy(transactionTime = moved.initialBalanceTime)).getOrThrow()
    }

    @Test
    fun `转账只提前初始时间晚于账单的那一侧`() = runTest {
        val ledgerId = seededLedgerId()
        val cash = accountRepo.observeAll().first().first()
        val transferTime = cash.initialBalanceTime - 24 * 3_600_000L
        val bank = accountRepo.addAccount("银行卡", AccountType.BANK, "CNY", 0L, transferTime - 1_000).getOrThrow()
        txRepo.add(
            TransactionDraft(
                ledgerId, TransactionType.TRANSFER, 100, "CNY", bank.id,
                targetAccountId = cash.id, transactionTime = transferTime,
            ),
            moveAccountStart = true,
        ).getOrThrow()
        assertEquals(bank.initialBalanceTime, accountRepo.getAccount(bank.id)!!.initialBalanceTime)
        assertEquals(TimeUtils.dayStartMs(transferTime), accountRepo.getAccount(cash.id)!!.initialBalanceTime)
    }

    @Test
    fun `沿用预算复制最近月份且不覆盖已有预算`() = runTest {
        val ledgerId = seededLedgerId()
        val (foodId, otherId) = db.categoryDao().getByLedgerAndType(ledgerId, CategoryType.EXPENSE).map { it.id }
        budgetRepo.setBudget(ledgerId, "2026-10", null, 999, "CNY").getOrThrow()
        budgetRepo.setBudget(ledgerId, "2026-11", null, 100000, "CNY").getOrThrow()
        budgetRepo.setBudget(ledgerId, "2026-11", foodId, 20000, "CNY").getOrThrow()
        budgetRepo.setBudget(ledgerId, "2026-11", otherId, 30000, "CNY").getOrThrow()
        categoryRepo.setArchived(listOf(otherId), true).getOrThrow()

        assertEquals(2, budgetRepo.carryOver(ledgerId, "2026-12").getOrThrow())
        assertEquals(
            mapOf(null to 100000L, foodId to 20000L),
            budgetRepo.getByMonth(ledgerId, "2026-12").associate { it.categoryId to it.amount },
        )
        // 已有预算的月份不再复制；原月份不受影响。
        assertEquals(0, budgetRepo.carryOver(ledgerId, "2026-12").getOrThrow())
        assertEquals(3, budgetRepo.getByMonth(ledgerId, "2026-11").size)
    }

    @Test
    fun `预算唯一性父分类汇总与类型限制`() = runTest {
        val ledgerId = seededLedgerId()
        val cashId = db.accountDao().getAll().first().id
        val foodId = db.categoryDao().getByLedgerAndType(ledgerId, CategoryType.EXPENSE).first().id
        val salaryId = db.categoryDao().getByLedgerAndType(ledgerId, CategoryType.INCOME).first().id
        val month = TimeUtils.currentMonthKey()
        val now = TimeUtils.now()

        // 总预算
        budgetRepo.setBudget(ledgerId, month, null, 100000, "CNY").getOrThrow()
        // 重复设置总预算 → 更新而不是重复记录
        budgetRepo.setBudget(ledgerId, month, null, 120000, "CNY").getOrThrow()
        assertEquals(1, budgetRepo.getByMonth(ledgerId, month).size)
        // 分类预算只能关联支出分类
        assertTrue(budgetRepo.setBudget(ledgerId, month, salaryId, 1000, "CNY").isFailure)
        // 父分类预算
        val child = categoryRepo.addCategory(ledgerId, "早餐", CategoryType.EXPENSE, foodId).getOrThrow()
        budgetRepo.setBudget(ledgerId, month, foodId, 10000, "CNY").getOrThrow()

        txRepo.add(TransactionDraft(ledgerId, TransactionType.EXPENSE, 2000, "CNY", cashId, categoryId = foodId, transactionTime = now))
        txRepo.add(TransactionDraft(ledgerId, TransactionType.EXPENSE, 500, "CNY", cashId, categoryId = child.id, transactionTime = now))

        val progress = budgetRepo.progressForMonth(ledgerId, YearMonth.parse(month))
        val total = progress.first { it.budget.categoryId == null }
        val parent = progress.first { it.budget.categoryId == foodId }
        assertEquals(2500L, total.spent) // 总预算 = 全部支出
        assertEquals(2500L, parent.spent) // 父分类预算包含子分类
        assertEquals(20, total.permille) // 2500 / 120000 = 20‰（即 2%）
        assertEquals(250, parent.permille) // 2500 / 10000 = 250‰（即 25%）
    }

    @Test
    fun `分类唯一性与重命名不误报自身`() = runTest {
        val ledgerId = seededLedgerId()
        // 默认种子已含一级分类“餐饮”：再建同名一级分类应被拒绝
        assertTrue(categoryRepo.addCategory(ledgerId, "餐饮", CategoryType.EXPENSE).isFailure)
        // 不在种子中的新名称可建，再建同名拒绝
        assertTrue(categoryRepo.addCategory(ledgerId, "夜宵", CategoryType.EXPENSE).isSuccess)
        assertTrue(categoryRepo.addCategory(ledgerId, "夜宵", CategoryType.EXPENSE).isFailure)
        val child = categoryRepo.addCategory(ledgerId, "外卖", CategoryType.EXPENSE, db.categoryDao().getByLedger(ledgerId).first { it.name == "餐饮" }.id).getOrThrow()
        assertTrue(categoryRepo.addCategory(ledgerId, "外卖", CategoryType.EXPENSE, child.parentId).isFailure) // 同级同名拒绝
        // 重命名为原名（排除自身）应成功
        assertTrue(categoryRepo.save(child.id, "外卖", child.iconKey).isSuccess)
    }

    @Test
    fun `分类图标可在新建时选择并可更换或恢复自动`() = runTest {
        val ledgerId = seededLedgerId()
        // 默认种子分类不带自选图标。
        assertTrue(db.categoryDao().getByLedger(ledgerId).all { it.iconKey == null })
        val pets = categoryRepo.addCategory(ledgerId, "猫粮", CategoryType.EXPENSE, iconKey = "pets").getOrThrow()
        assertEquals("pets", db.categoryDao().getById(pets.id)?.iconKey)
        assertTrue(categoryRepo.addCategory(ledgerId, "空图标", CategoryType.EXPENSE, iconKey = " ").isFailure)
        assertTrue(db.categoryDao().getByLedger(ledgerId).none { it.name == "空图标" })

        categoryRepo.save(pets.id, pets.name, "gift").getOrThrow()
        assertEquals("gift", db.categoryDao().getById(pets.id)?.iconKey)
        categoryRepo.save(pets.id, pets.name, null).getOrThrow()
        assertEquals(null, db.categoryDao().getById(pets.id)?.iconKey)
        assertTrue(categoryRepo.save(pets.id, pets.name, "x".repeat(100)).isFailure)
        assertTrue(categoryRepo.save("missing", "宠物", "pets").isFailure)
        // 更换图标不改变名称与排序。
        val after = db.categoryDao().getById(pets.id)!!
        assertEquals("猫粮", after.name)
        assertEquals(pets.sortOrder, after.sortOrder)
    }

    @Test
    fun `标签唯一而同名商家复用已有记录`() = runTest {
        val ledgerId = seededLedgerId()
        assertTrue(tagRepo.addTag(ledgerId, "日常").isSuccess)
        assertTrue(tagRepo.addTag(ledgerId, "日常").isFailure)
        val first = merchantRepo.addMerchant(ledgerId, "永辉").getOrThrow()
        val second = merchantRepo.addMerchant(ledgerId, " 永辉 ").getOrThrow()
        assertEquals(first.id, second.id)
        assertEquals(1, merchantRepo.getByLedger(ledgerId).count { it.name == "永辉" })
        // 交易带标签
        val cashId = db.accountDao().getAll().first().id
        val foodId = db.categoryDao().getByLedgerAndType(ledgerId, CategoryType.EXPENSE).first().id
        val tagId = db.tagDao().getAll().first().id
        val tx = txRepo.add(
            TransactionDraft(ledgerId, TransactionType.EXPENSE, 100, "CNY", cashId, categoryId = foodId, tagIds = listOf(tagId), transactionTime = TimeUtils.now()),
        ).getOrThrow()
        assertEquals(listOf(tagId), txRepo.getTagIds(tx.id))
    }

    @Test
    fun `归档当前账本自动回退到有效账本`() = runTest {
        ledgerRepo.ensureDefaultLedger()
        val first = db.ledgerDao().getAll().first()
        val second = ledgerRepo.createLedger("第二账本")
        ledgerRepo.setCurrentLedger(first.id)

        ledgerRepo.setLedgerArchived(first.id, true)
        val current = ledgerRepo.currentLedger.first()
        assertNotNull(current)
        assertEquals(second.id, current!!.id)
        // 新账本同样有种子分类；账户全局共享，已有 CNY 账户时不再新建现金账户
        assertEquals(
            DefaultSeed.EXPENSE_CATEGORIES.size + DefaultSeed.INCOME_CATEGORIES.size,
            db.categoryDao().getByLedger(second.id).size,
        )
        assertEquals(1, db.accountDao().getAll().size)

        // 已归档的账本不能设为当前账本：否则会悄悄落到另一个账本。
        ledgerRepo.setCurrentLedger(second.id)
        ledgerRepo.setCurrentLedger(first.id)
        assertEquals(second.id, settings.currentLedgerId.first())
    }

    @Test
    fun supplement_old_categories_without_reviving_deleted_or_renamed_entries() = runTest {
        val ledgerId = UUID.randomUUID().toString()
        val now = TimeUtils.now()
        db.ledgerDao().insert(
            LedgerEntity(
                id = ledgerId,
                name = "旧账本",
                baseCurrency = "CNY",
                createdAt = now,
                updatedAt = now,
                isArchived = false,
            ),
        )
        listOf("餐饮", "交通", "购物", "居住", "娱乐", "医疗", "其他").forEachIndexed { index, name ->
            db.categoryDao().insert(
                CategoryEntity(
                    id = UUID.randomUUID().toString(),
                    ledgerId = ledgerId,
                    name = name,
                    type = CategoryType.EXPENSE,
                    parentId = null,
                    sortOrder = index,
                    isArchived = false,
                ),
            )
        }
        listOf("工资", "其他收入").forEachIndexed { index, name ->
            db.categoryDao().insert(
                CategoryEntity(
                    id = UUID.randomUUID().toString(),
                    ledgerId = ledgerId,
                    name = name,
                    type = CategoryType.INCOME,
                    parentId = null,
                    sortOrder = index,
                    isArchived = false,
                ),
            )
        }

        val oldCategories = categoryRepo.getByLedger(ledgerId)
        val renamed = oldCategories.first { it.name == "餐饮" }
        val deletedLegacy = oldCategories.first { it.name == "交通" }
        categoryRepo.save(renamed.id, "家常菜", renamed.iconKey).getOrThrow()
        categoryRepo.delete(deletedLegacy.id).getOrThrow()

        val deletedAddition = categoryRepo.addCategory(
            ledgerId,
            "日用",
            CategoryType.EXPENSE,
        ).getOrThrow()
        categoryRepo.delete(deletedAddition.id).getOrThrow()

        assertTrue(categoryRepo.supplementCommonCategories(ledgerId).getOrThrow() > 0)
        val supplemented = categoryRepo.getByLedger(ledgerId)
        assertEquals("家常菜", supplemented.first { it.id == renamed.id }.name)
        assertFalse(supplemented.any { it.name == "餐饮" && !it.isArchived })
        assertTrue(supplemented.first { it.id == deletedLegacy.id }.isArchived)
        assertFalse(supplemented.any { it.name == "交通" && !it.isArchived })
        assertTrue(supplemented.first { it.id == deletedAddition.id }.isArchived)
        assertFalse(supplemented.any { it.name == "日用" && !it.isArchived })
        assertTrue(supplemented.any { it.name == "服饰" && !it.isArchived })
        assertEquals(0, categoryRepo.supplementCommonCategories(ledgerId).getOrThrow())
    }
}
