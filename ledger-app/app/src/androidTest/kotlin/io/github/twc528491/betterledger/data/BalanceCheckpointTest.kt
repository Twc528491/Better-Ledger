package io.github.twc528491.betterledger.data

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.backup.BackupRepository
import io.github.twc528491.betterledger.data.local.database.AppDatabase
import io.github.twc528491.betterledger.data.repository.AccountMergeRepository
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.BalanceCheckpointRepository
import io.github.twc528491.betterledger.data.repository.CalibrationRequest
import io.github.twc528491.betterledger.data.repository.InterestTarget
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.repository.PurgeRepository
import io.github.twc528491.betterledger.data.repository.TransactionDraft
import io.github.twc528491.betterledger.data.repository.TransactionRepository
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.domain.calc.CalibrationRules
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.UserFacingException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** v0.7.1 余额校准（仪器测试）：余额与差额由 SQL 计算，必须在真实 SQLite 上验证。 */
@RunWith(AndroidJUnit4::class)
class BalanceCheckpointTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var ledgerRepo: LedgerRepository
    private lateinit var accountRepo: AccountRepository
    private lateinit var txRepo: TransactionRepository
    private lateinit var checkpoints: BalanceCheckpointRepository

    /** 固定时间轴：账户从 T0 开始，校准在 T0 + 1 天。 */
    private val t0 = TimeUtils.now() - 40 * DAY
    private val calibratedAt = t0 + DAY

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settings = SettingsRepository(context)
        ledgerRepo = LedgerRepository(db.ledgerDao(), db.accountDao(), db.categoryDao(), settings)
        accountRepo = AccountRepository(db)
        txRepo = TransactionRepository(db)
        checkpoints = BalanceCheckpointRepository(db, txRepo)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun ledger(): String {
        ledgerRepo.ensureDefaultLedger()
        return db.ledgerDao().getAll().first().id
    }

    private suspend fun account(name: String, initial: Long = 0, currency: String = "CNY") =
        accountRepo.addAccount(name, AccountType.BANK, currency, initial, t0).getOrThrow()

    private suspend fun category(ledgerId: String, type: CategoryType) =
        db.categoryDao().getByLedgerAndType(ledgerId, type).first { it.parentId == null }.id

    private suspend fun expense(ledgerId: String, accountId: String, amount: Long, time: Long) = txRepo.add(
        TransactionDraft(
            ledgerId, TransactionType.EXPENSE, amount, "CNY", accountId,
            categoryId = category(ledgerId, CategoryType.EXPENSE), transactionTime = time,
        ),
    ).getOrThrow().id

    private suspend fun transfer(ledgerId: String, from: String, to: String, amount: Long, time: Long) = txRepo.add(
        TransactionDraft(
            ledgerId, TransactionType.TRANSFER, amount, "CNY", from, targetAccountId = to, transactionTime = time,
        ),
    ).getOrThrow().id

    private suspend fun calibrate(accountId: String, balance: Long, time: Long = calibratedAt) =
        checkpoints.calibrate(CalibrationRequest(accountId, balance, time = time)).getOrThrow()

    private suspend fun balanceOf(accountId: String): Long {
        val listed = accountRepo.observeWithBalances().first().first { it.account.id == accountId }.balance
        // 列表与详情必须来自同一个计算。
        assertEquals(listed, accountRepo.observeWithBalance(accountId).first()!!.balance)
        return listed
    }

    private suspend fun differences(accountId: String) =
        checkpoints.observeForAccount(accountId).first().map { it.difference }

    private fun code(result: Result<*>) = (result.exceptionOrNull() as UserFacingException).messageRes

    @Test
    fun backfillingAnOldBillKeepsBalanceAndClosesTheDifference() = runTest {
        val l = ledger()
        val a = account("卡", 10_000)
        expense(l, a.id, 1_000, t0 + 1)
        assertEquals(9_000L, balanceOf(a.id))

        calibrate(a.id, 5_350)
        assertEquals(5_350L, balanceOf(a.id))
        assertEquals(listOf(-3_650L), differences(a.id))

        val late = expense(l, a.id, 3_650, calibratedAt - 60_000)
        assertEquals(5_350L, balanceOf(a.id))
        assertEquals(listOf(0L), differences(a.id))

        // 进回收站的账单不计入差额；恢复后重新计入。
        txRepo.softDelete(late).getOrThrow()
        assertEquals(5_350L, balanceOf(a.id))
        assertEquals(listOf(-3_650L), differences(a.id))
    }

    @Test
    fun billsAfterCalibrationCountAndEqualTimeCountsAsBefore() = runTest {
        val l = ledger()
        val a = account("卡", 10_000)
        calibrate(a.id, 8_000)

        expense(l, a.id, 100, calibratedAt)
        assertEquals("时刻相等算校准之前", 8_000L, balanceOf(a.id))
        assertEquals(listOf(-1_900L), differences(a.id))

        expense(l, a.id, 300, calibratedAt + 1)
        assertEquals(7_700L, balanceOf(a.id))
        assertEquals(listOf(-1_900L), differences(a.id))
        assertEquals(calibratedAt, accountRepo.observeWithBalance(a.id).first()!!.lastCheckpointTime)
    }

    @Test
    fun transferWithOnlyOneSideCalibratedIsJudgedPerAccount() = runTest {
        val l = ledger()
        val calibrated = account("已校准", 10_000)
        val plain = account("未校准", 500)
        transfer(l, calibrated.id, plain.id, 2_000, t0 + 1)
        calibrate(calibrated.id, 7_000)
        assertEquals(7_000L, balanceOf(calibrated.id))
        assertEquals(2_500L, balanceOf(plain.id))

        // 校准之前的转账补记：只影响没校准过的一端。
        transfer(l, plain.id, calibrated.id, 300, calibratedAt - 1)
        assertEquals(7_000L, balanceOf(calibrated.id))
        assertEquals(2_200L, balanceOf(plain.id))
        assertEquals(listOf(7_000L - 8_300L), differences(calibrated.id))

        // 校准之后的转账两端都影响。
        transfer(l, plain.id, calibrated.id, 400, calibratedAt + 1)
        assertEquals(7_400L, balanceOf(calibrated.id))
        assertEquals(1_800L, balanceOf(plain.id))
    }

    @Test
    fun severalCheckpointsUseTheLatestAndDeletingRestores() = runTest {
        val l = ledger()
        val a = account("卡", 10_000)
        calibrate(a.id, 9_000)
        expense(l, a.id, 500, calibratedAt + 10)
        calibrate(a.id, 8_400, calibratedAt + DAY)
        expense(l, a.id, 50, calibratedAt + DAY + 1)
        assertEquals(8_350L, balanceOf(a.id))
        // 从新到旧：第二次的差额以第一次校准为基准。
        assertEquals(listOf(-100L, -1_000L), differences(a.id))

        val (newest, oldest) = checkpoints.observeForAccount(a.id).first()
        checkpoints.delete(newest.id).getOrThrow()
        assertEquals(9_000L - 550L, balanceOf(a.id))
        checkpoints.delete(oldest.id).getOrThrow()
        assertEquals(10_000L - 550L, balanceOf(a.id))
        assertEquals(R.string.err_checkpoint_not_found, code(checkpoints.delete(oldest.id)))
    }

    @Test
    fun sameInstantCheckpointsUseTheOneCreatedLast() = runTest {
        ledger()
        val a = account("卡", 100)
        calibrate(a.id, 200)
        Thread.sleep(5)
        calibrate(a.id, 300)
        assertEquals(300L, balanceOf(a.id))
        assertEquals(listOf(100L, 100L), differences(a.id))
    }

    /** 六个时刻一次查出的余额，与逐个时刻的账面余额一致：多个校准点、只有一端校准的转账、中途新增与归档的账户。 */
    @Test
    fun balancesAtSeveralTimesFollowTheSameRules() = runTest {
        val l = ledger()
        val a = account("a", initial = 1_000).id
        val b = account("b", initial = 500).id
        val late = accountRepo.addAccount("late", AccountType.CASH, "CNY", 300, t0 + 20 * DAY).getOrThrow().id
        expense(l, a, 100, t0 + DAY)
        transfer(l, a, b, 200, t0 + 5 * DAY)
        calibrate(a, 5_000, t0 + 10 * DAY)
        transfer(l, b, a, 50, t0 + 10 * DAY)
        transfer(l, a, b, 70, t0 + 12 * DAY)
        calibrate(a, 4_000, t0 + 25 * DAY)
        expense(l, late, 30, t0 + 26 * DAY)
        accountRepo.setArchived(b, true)

        val times = listOf(0L, 3L, 7L, 10L, 15L, 30L).map { t0 + it * DAY }
        val rows = db.balanceCheckpointDao()
            .observeBookBalancesAt(times[0], times[1], times[2], times[3], times[4], times[5]).first()
        fun series(id: String) = times.map { t -> rows.single { it.accountId == id && it.asOf == t }.balance }
        assertEquals(4 * 6, rows.size) // 含预置的“现金”账户
        assertEquals(listOf(1_000L, 900L, 700L, 5_000L, 4_930L, 4_000L), series(a))
        // 对方校准不影响这一端。
        assertEquals(listOf(500L, 500L, 700L, 650L, 720L, 720L), series(b))
        // 初始时间之前往前补初始余额。
        assertEquals(listOf(300L, 300L, 300L, 300L, 300L, 270L), series(late))
        for (id in listOf(a, b, late)) {
            assertEquals(times.map { checkpoints.bookBalance(id, it) }, series(id))
            assertEquals(balanceOf(id), series(id).last())
        }
    }

    @Test
    fun bookBalanceExcludesBillsAfterTheRequestedTime() = runTest {
        val l = ledger()
        val a = account("卡", 1_000)
        expense(l, a.id, 100, t0 + 1)
        expense(l, a.id, 200, TimeUtils.now() + DAY) // 日期在未来的账单
        assertEquals(900L, checkpoints.bookBalance(a.id))
        assertEquals(1_000L, checkpoints.bookBalance(a.id, t0))
        assertNull(checkpoints.bookBalance("missing"))

        calibrate(a.id, 950, TimeUtils.now())
        assertEquals(listOf(50L), differences(a.id))
        assertEquals(750L, balanceOf(a.id))
    }

    @Test
    fun calibratingOnlyLeavesStatisticsAloneAndInterestAddsIncomeOnce() = runTest {
        val l = ledger()
        val a = account("零钱通", 1_002_000)
        val income = category(l, CategoryType.INCOME)
        suspend fun totals() = txRepo.incomeExpenseBetween(l, t0, TimeUtils.now() + 1)

        calibrate(a.id, 1_002_100)
        assertEquals(0L to 0L, totals())
        assertTrue(db.transactionDao().getAll().isEmpty())

        val later = calibratedAt + 10 * DAY
        checkpoints.calibrate(
            CalibrationRequest(a.id, 1_002_441, InterestTarget(l, income), time = later),
        ).getOrThrow()
        assertEquals(341L to 0L, totals())
        assertEquals(1_002_441L, balanceOf(a.id))
        assertEquals(listOf(0L, 100L), differences(a.id))
        val bill = db.transactionDao().getAll().single()
        assertEquals(later - 1, bill.transactionTime)
        assertEquals(income, bill.categoryId)

        // 删除校准点：利息账单保留，余额由账单得出，仍是同一个数。
        checkpoints.delete(checkpoints.observeForAccount(a.id).first().first().id).getOrThrow()
        assertEquals(1_002_441L, balanceOf(a.id))
        assertEquals(341L to 0L, totals())
    }

    @Test
    fun rejectedInterestWritesNothing() = runTest {
        val l = ledger()
        val a = account("零钱通", 1_000)
        val income = category(l, CategoryType.INCOME)
        val expenseCategory = category(l, CategoryType.EXPENSE)

        val notPositive = checkpoints.calibrate(CalibrationRequest(a.id, 1_000, InterestTarget(l, income), calibratedAt))
        assertEquals(R.string.err_interest_not_positive, code(notPositive))
        val wrongCategory =
            checkpoints.calibrate(CalibrationRequest(a.id, 1_100, InterestTarget(l, expenseCategory), calibratedAt))
        assertEquals(R.string.err_category_type_mismatch, code(wrongCategory))

        // 逐个校准：任一账户失败则全部不生效。
        val b = account("卡", 50)
        val batch = checkpoints.calibrateAll(
            listOf(
                CalibrationRequest(b.id, 80, time = calibratedAt),
                CalibrationRequest(a.id, 900, InterestTarget(l, income), calibratedAt),
            ),
        )
        assertTrue(batch.isFailure)
        assertTrue(db.balanceCheckpointDao().getAll().isEmpty())
        assertTrue(db.transactionDao().getAll().isEmpty())
        assertEquals(50L, balanceOf(b.id))
    }

    @Test
    fun calibrationTimeAndAccountStateAreValidated() = runTest {
        ledger()
        val a = account("卡", 1_000)
        assertEquals(
            R.string.err_checkpoint_before_account_start,
            code(checkpoints.calibrate(CalibrationRequest(a.id, 1, time = t0 - 1))),
        )
        assertEquals(
            R.string.err_checkpoint_in_future,
            code(checkpoints.calibrate(CalibrationRequest(a.id, 1, time = TimeUtils.now() + DAY))),
        )
        assertTrue(checkpoints.calibrate(CalibrationRequest(a.id, 1, time = t0)).isSuccess)
        accountRepo.setArchived(a.id, true).getOrThrow()
        assertEquals(
            R.string.err_account_archived_unusable,
            code(checkpoints.calibrate(CalibrationRequest(a.id, 1))),
        )
    }

    @Test
    fun editingACalibratedAccount() = runTest {
        ledger()
        val a = account("卡", 1_000)
        calibrate(a.id, 700)
        // 初始余额只影响差额，不影响当前余额。
        accountRepo.updateAccount(a, a.name, a.type, 5_000, t0).getOrThrow()
        assertEquals(700L, balanceOf(a.id))
        assertEquals(listOf(-4_300L), differences(a.id))
        assertEquals(
            R.string.err_initial_time_after_checkpoint,
            code(accountRepo.updateAccount(a, a.name, a.type, 5_000, calibratedAt + 1)),
        )

        val interest = accountRepo.updateAccount(
            a, a.name, a.type, 5_000, t0, newIsInterestBearing = true, newAnnualRateBps = 185,
        ).getOrThrow()
        assertTrue(interest.isInterestBearing)
        assertEquals(185, interest.annualRateBps)
        assertEquals("估算不改变余额", 700L, balanceOf(a.id))
        assertEquals(
            R.string.err_annual_rate_invalid,
            code(accountRepo.updateAccount(interest, a.name, a.type, 5_000, t0, newAnnualRateBps = 10_001)),
        )
        val off = accountRepo.updateAccount(interest, a.name, a.type, 5_000, t0, newIsInterestBearing = false).getOrThrow()
        assertNull(off.annualRateBps)
    }

    @Test
    fun billsOnTheCalibrationDay_followTheirRealTimeOrCountAsAfter() = runTest {
        val l = ledger()
        val a = account("甲", 1_000)
        val b = account("乙", 1_000)
        val dayStart = TimeUtils.dayStartMs(calibratedAt)
        calibrate(a.id, 900, dayStart + 10 * HOUR)
        calibrate(a.id, 800, dayStart + 12 * HOUR)
        calibrate(b.id, 700, dayStart + 11 * HOUR)
        val billTime = dayStart + 20 * HOUR

        assertEquals(listOf(dayStart + 12 * HOUR), checkpoints.checkpointTimesOnDay(listOf(a.id), billTime))
        val both = checkpoints.checkpointTimesOnDay(listOf(a.id, b.id), billTime)
        assertEquals(setOf(dayStart + 11 * HOUR, dayStart + 12 * HOUR), both.toSet())
        assertTrue(checkpoints.checkpointTimesOnDay(listOf(a.id), billTime + DAY).isEmpty())

        // 付款通知带来的真实时间早于校准：余额不变。
        val early = dayStart + 8 * HOUR
        transfer(l, a.id, b.id, 50, CalibrationRules.billTime(early, both, isTimeKnown = true))
        assertEquals(800L, balanceOf(a.id))
        assertEquals(700L, balanceOf(b.id))
        // 手动新记的账单没有时分：即使此刻的时间更早，也算在两端的校准之后。
        transfer(l, a.id, b.id, 50, CalibrationRules.billTime(early, both, isTimeKnown = false))
        assertEquals(750L, balanceOf(a.id))
        assertEquals(750L, balanceOf(b.id))
    }

    @Test
    fun mergeKeepsTheSumOfCurrentBalances() = runTest {
        val l = ledger()
        val merge = AccountMergeRepository(db)
        val a = account("甲", 1_000)
        val b = account("乙", 2_000)
        val c = account("丙")
        expense(l, a.id, 100, t0 + 1)
        transfer(l, a.id, b.id, 300, t0 + 2)
        calibrate(a.id, 5_000)
        calibrate(a.id, 5_500, calibratedAt + 1)
        transfer(l, b.id, a.id, 40, calibratedAt + 2)
        transfer(l, a.id, c.id, 60, calibratedAt + 3)
        val total = balanceOf(a.id) + balanceOf(b.id)
        val other = balanceOf(c.id)

        val plan = merge.merge(a.id, b.id).getOrThrow()
        assertEquals(2, plan.removedCheckpoints)
        assertEquals(2, plan.selfTransfers)
        assertEquals(total, balanceOf(b.id))
        assertEquals(other, balanceOf(c.id))
        assertTrue(db.balanceCheckpointDao().getAll().isEmpty())

        // 目标账户校准过、源账户没有：同样保持。
        calibrate(b.id, 9_999, TimeUtils.now() - DAY)
        val secondTotal = balanceOf(b.id) + balanceOf(c.id)
        assertEquals(1, merge.merge(c.id, b.id).getOrThrow().removedCheckpoints)
        assertEquals(secondTotal, balanceOf(b.id))
    }

    @Test
    fun purgingAccountsAndLedgers() = runTest {
        val main = ledger()
        val old = ledgerRepo.createLedger("旧账本")
        val purge = PurgeRepository(db)
        val a = account("卡", 1_000)
        val b = account("另一张", 1_000)
        expense(old.id, a.id, 100, t0 + 1)
        expense(old.id, b.id, 100, t0 + 1)
        calibrate(a.id, 600)
        expense(main, a.id, 10, calibratedAt + 1)

        ledgerRepo.setLedgerArchived(old.id, true)
        assertEquals("校准之前的账单消失不影响余额", 1, purge.ledgerCounts(old.id).affectedAccounts)
        purge.purgeLedger(old.id).getOrThrow()
        assertEquals(590L, balanceOf(a.id))
        assertEquals(1_000L, balanceOf(b.id))

        accountRepo.setArchived(a.id, true).getOrThrow()
        purge.purgeAccount(a.id).getOrThrow()
        assertTrue(db.balanceCheckpointDao().getAll().isEmpty())
    }

    @Test
    fun jsonBackupRoundTripsCheckpointsAndInterestSettings() = runTest {
        val l = ledger()
        val a = account("零钱通", 1_000)
        accountRepo.updateAccount(a, a.name, a.type, 1_000, t0, newIsInterestBearing = true, newAnnualRateBps = 200)
            .getOrThrow()
        calibrate(a.id, 1_500)
        expense(l, a.id, 20, calibratedAt + 5)
        val backup = BackupRepository(context, db, settings)
        val bytes = backup.buildBackupJson()

        checkpoints.delete(db.balanceCheckpointDao().getAll().single().id).getOrThrow()
        accountRepo.updateAccount(a, a.name, a.type, 1_000, t0, newIsInterestBearing = false).getOrThrow()
        assertEquals(980L, balanceOf(a.id))

        backup.restoreJson(bytes).getOrThrow()
        assertEquals(1_480L, balanceOf(a.id))
        assertEquals(listOf(500L), differences(a.id))
        val restored = accountRepo.getAccount(a.id)!!
        assertTrue(restored.isInterestBearing)
        assertEquals(200, restored.annualRateBps)

        val orphan = bytes.toString(Charsets.UTF_8).replace("\"accountId\": \"${a.id}\",\n                \"balance\"", "\"accountId\": \"gone\",\n                \"balance\"")
        val result = backup.restoreJson(orphan.toByteArray())
        assertEquals(R.string.err_backup_checkpoint_account, code(result))
        assertEquals("恢复被拒绝时数据不变", 1_480L, balanceOf(a.id))
    }

    /** v1–v6 备份都能导入，余额按旧规则（初始余额 + 全部账单）得出。 */
    @Test
    fun olderJsonBackupsStillImport() = runTest {
        val backup = BackupRepository(context, db, settings)
        (1..6).forEach { version ->
            val owner = if (version < 5) """"ledgerId":"l1",""" else ""
            val icon = if (version >= 4) ""","iconKey":null""" else ""
            val extra = buildString {
                if (version >= 2) append(""","recurringCharges":[],"recurringOccurrences":[]""")
                if (version >= 3) append(""","merchantCategories":[{"merchantId":"m1","categoryId":"c1"}]""")
                if (version >= 6) {
                    append(""","merchantAliases":[],"channelAccountMappings":[""")
                    append("""{"channelKey":"wechat_pay","currency":"CNY","accountId":"a1","updatedAt":1}]""")
                }
            }
            val json = """
                {"backupFormatVersion":$version,"exportedAt":1,"appVersion":"old","data":{
                  "ledgers":[{"id":"l1","name":"账本","baseCurrency":"CNY","createdAt":1,"updatedAt":1,"isArchived":false}],
                  "accounts":[
                    {"id":"a1",$owner"name":"现金","type":"CASH","currency":"CNY","initialBalance":1000,
                     "initialBalanceTime":1,"createdAt":1,"updatedAt":1,"isArchived":false},
                    {"id":"a2",$owner"name":"银行卡","type":"BANK","currency":"CNY","initialBalance":-200,
                     "initialBalanceTime":1,"createdAt":2,"updatedAt":2,"isArchived":false}],
                  "categories":[{"id":"c1","ledgerId":"l1","name":"餐饮","type":"EXPENSE","parentId":null,
                    "sortOrder":0,"isArchived":false$icon}],
                  "merchants":[{"id":"m1","ledgerId":"l1","name":"小店","createdAt":1,"isArchived":false}],
                  "transactions":[
                    {"id":"t1","ledgerId":"l1","type":"EXPENSE","amount":150,"currency":"CNY","accountId":"a1",
                     "categoryId":"c1","merchantId":"m1","transactionTime":10,"createdAt":10,"updatedAt":10,"isDeleted":false},
                    {"id":"t2","ledgerId":"l1","type":"TRANSFER","amount":300,"currency":"CNY","accountId":"a1",
                     "targetAccountId":"a2","transactionTime":11,"createdAt":11,"updatedAt":11,"isDeleted":false}]
                  $extra}}
            """.trimIndent()
            backup.restoreJson(json.toByteArray()).getOrThrow()
            assertEquals("v$version", 550L, balanceOf("a1"))
            assertEquals("v$version", 100L, balanceOf("a2"))
            assertTrue(db.balanceCheckpointDao().getAll().isEmpty())
            assertTrue(db.accountDao().getAll().none { it.isInterestBearing || it.annualRateBps != null })
            assertEquals("v$version", 1, db.merchantCategoryDao().getAll().size)
        }
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
    }

    @Test
    fun interestGoesToTheInterestCategoryOfAMatchingLedger() = runTest {
        val l = ledger()
        val found = checkpoints.interestDestination("CNY", l)!!
        assertEquals(l, found.ledger.id)
        val interest = found.categories.first { it.id == found.defaultCategoryId }
        assertEquals("利息", interest.name)
        assertTrue(found.categories.all { it.type == CategoryType.INCOME && !it.isArchived })

        // 改名后仍认得预置分类；归档后没有默认，由用户选择
        db.categoryDao().update(db.categoryDao().getById(interest.id)!!.copy(name = "零钱收益"))
        assertEquals(interest.id, checkpoints.interestDestination("CNY", l)!!.defaultCategoryId)
        db.categoryDao().update(db.categoryDao().getById(interest.id)!!.copy(isArchived = true))
        val none = checkpoints.interestDestination("CNY", l)!!
        assertNull(none.defaultCategoryId)
        assertTrue(none.categories.isNotEmpty())

        assertNull(checkpoints.interestDestination("USD", l))
    }

    @Test
    fun knowsWhetherAnEarlierBillCanStillChangeTheBalance() = runTest {
        val a = account("甲")
        val b = account("乙")
        calibrate(a.id, 100)
        assertTrue(accountRepo.areCalibratedAfter(listOf(a.id), calibratedAt))
        assertTrue(!accountRepo.areCalibratedAfter(listOf(a.id), calibratedAt + 1))
        assertTrue(!accountRepo.areCalibratedAfter(listOf(a.id, b.id), calibratedAt - 1))
    }
}
