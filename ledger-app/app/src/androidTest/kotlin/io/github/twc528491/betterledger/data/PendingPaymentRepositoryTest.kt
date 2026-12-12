package io.github.twc528491.betterledger.data

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.data.backup.BackupRepository
import io.github.twc528491.betterledger.data.local.database.AppDatabase
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.CategoryRepository
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.repository.MerchantRepository
import io.github.twc528491.betterledger.data.repository.PendingPaymentDraft
import io.github.twc528491.betterledger.data.repository.PendingPaymentRepository
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.PendingPaymentFlags
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.domain.model.TransactionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * PendingPaymentRepository、merchant_alias、channel_account_mapping 与 v6 备份恢复仪器测试。
 */
@RunWith(AndroidJUnit4::class)
class PendingPaymentRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var ledgerRepo: LedgerRepository
    private lateinit var accountRepo: AccountRepository
    private lateinit var categoryRepo: CategoryRepository
    private lateinit var merchantRepo: MerchantRepository
    private lateinit var pendingRepo: PendingPaymentRepository

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settings = SettingsRepository(context)
        ledgerRepo = LedgerRepository(db.ledgerDao(), db.accountDao(), db.categoryDao(), settings)
        accountRepo = AccountRepository(db.accountDao(), db.transactionDao())
        categoryRepo = CategoryRepository(db)
        merchantRepo = MerchantRepository(db)
        pendingRepo = PendingPaymentRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun crudFlowsFingerprintQueriesAndSevenDayCleanup() = runTest {
        ledgerRepo.ensureDefaultLedger()
        val ledgerId = db.ledgerDao().getAll().first().id
        val day = PendingPaymentRepository.MILLIS_PER_DAY
        val now = 30L * day

        val pPendingOld = pendingRepo.add(
            PendingPaymentDraft(
                id = "p-pending-old",
                ledgerId = ledgerId,
                channelKey = "wechat_pay",
                rawMerchant = "瑞幸咖啡",
                predictedType = TransactionType.EXPENSE,
                amount = 1590L,
                currency = "CNY",
                flags = setOf(PendingPaymentFlags.SUSPECTED_DUPLICATE),
                dedupFingerprint = "fp-1",
                occurredAt = now - 10L * day,
            ),
            now = now - 10L * day,
        ).getOrThrow()

        val pConfirmedOld = pendingRepo.add(
            PendingPaymentDraft(
                id = "p-confirmed-old",
                ledgerId = ledgerId,
                channelKey = "alipay",
                rawMerchant = "美团",
                predictedType = TransactionType.EXPENSE,
                amount = 2800L,
                currency = "CNY",
                dedupFingerprint = "fp-2",
                occurredAt = now - 9L * day,
            ),
            now = now - 9L * day,
        ).getOrThrow()
        pendingRepo.markConfirmed(pConfirmedOld.id, now = now - 8L * day).getOrThrow()

        val pDismissedRecent = pendingRepo.add(
            PendingPaymentDraft(
                id = "p-dismissed-recent",
                ledgerId = ledgerId,
                channelKey = "wechat_pay",
                rawMerchant = "便利店",
                predictedType = TransactionType.EXPENSE,
                amount = 990L,
                currency = "CNY",
                dedupFingerprint = "fp-1",
                occurredAt = now - 2L * day,
            ),
            now = now - 2L * day,
        ).getOrThrow()
        pendingRepo.markDismissed(pDismissedRecent.id, now = now - 2L * day).getOrThrow()

        assertEquals(1, pendingRepo.observePendingCount().first())
        assertEquals(listOf(pPendingOld.id), pendingRepo.observePending().first().map { it.id })
        assertEquals(
            listOf(pDismissedRecent.id),
            pendingRepo.findByFingerprintSince("fp-1", now - 3L * day).map { it.id },
        )

        val cleaned = pendingRepo.cleanupExpiredProcessed(now = now)
        assertEquals(1, cleaned)
        assertNull(pendingRepo.getById(pConfirmedOld.id))
        assertNotNull(pendingRepo.getById(pDismissedRecent.id))
        // PENDING 永不被自动清理
        assertNotNull(pendingRepo.getById(pPendingOld.id))
    }

    @Test
    fun realtimeValidationFallsBackStaleLedgerAccountAndClearsArchivedRefs() = runTest {
        ledgerRepo.ensureDefaultLedger()
        val mainLedger = db.ledgerDao().getAll().first()
        val secondLedger = ledgerRepo.createLedger("副账本", "CNY")
        val cash = db.accountDao().getByCurrency("CNY").first()
        val wechat = accountRepo.addAccount("微信零钱", AccountType.WECHAT, "CNY", 0, 1000L).getOrThrow()
        val bank = accountRepo.addAccount("招行卡", AccountType.BANK, "CNY", 0, 5000L).getOrThrow()

        val food = db.categoryDao().getByLedgerAndType(mainLedger.id, CategoryType.EXPENSE).first { it.parentId == null }
        val coffee = categoryRepo.addCategory(mainLedger.id, "咖啡", CategoryType.EXPENSE, food.id).getOrThrow()
        val merchant = merchantRepo.addMerchant(mainLedger.id, "瑞幸", setOf(food.id)).getOrThrow()

        pendingRepo.upsertChannelAccountMapping("wechat_pay", "CNY", wechat.id, now = 100L).getOrThrow()

        // 归档主账本、银行卡与商家；二级分类仍在旧账本中，切账本后应被置空
        val payment = pendingRepo.add(
            PendingPaymentDraft(
                id = "p-validate",
                ledgerId = mainLedger.id,
                channelKey = "wechat_pay",
                rawMerchant = "瑞幸咖啡",
                predictedType = TransactionType.EXPENSE,
                amount = 1800L,
                currency = "CNY",
                predictedAccountId = bank.id,
                predictedCategoryId = coffee.id,
                predictedMerchantId = merchant.id,
                confidenceLevel = "HIGH",
                dedupFingerprint = "fp-val",
                occurredAt = 2000L,
            ),
            now = 2000L,
        ).getOrThrow()

        ledgerRepo.setLedgerArchived(mainLedger.id, true)
        accountRepo.setArchived(bank.id, true).getOrThrow()
        merchantRepo.setArchived(merchant.id, true).getOrThrow()

        val result = pendingRepo.validateForReview(payment.id, lastUsedAccountId = cash.id)!!

        assertTrue(result.ledgerAvailable)
        assertTrue(result.ledgerFallbackApplied)
        assertTrue(result.currencyMatchesLedger)
        assertEquals(secondLedger.id, result.payment.ledgerId)
        // bank 已归档，优先回退到 wechat_pay 的有效渠道映射
        assertTrue(result.accountFallbackApplied)
        assertEquals(wechat.id, result.payment.predictedAccountId)
        // 切换账本后旧账本分类与已归档商家被置空
        assertTrue(result.categoryCleared)
        assertNull(result.payment.predictedCategoryId)
        assertTrue(result.merchantCleared)
        assertNull(result.payment.predictedMerchantId)
        assertFalse(result.requiresEarlyTimeConfirmation)
        assertFalse(result.canAutoConfirm)

        // 转账：目标账户与源账户相同时应置空，且转账不保留分类与商家
        val secondFood = db.categoryDao().getByLedgerAndType(secondLedger.id, CategoryType.EXPENSE)
            .first { it.parentId == null }
        val activeMerchant = merchantRepo.addMerchant(secondLedger.id, "有效商家", setOf(secondFood.id)).getOrThrow()
        val transfer = pendingRepo.add(
            PendingPaymentDraft(
                id = "p-transfer",
                ledgerId = secondLedger.id,
                channelKey = "wechat_pay",
                predictedType = TransactionType.TRANSFER,
                amount = 10000L,
                currency = "CNY",
                predictedAccountId = wechat.id,
                predictedTargetAccountId = wechat.id,
                predictedCategoryId = secondFood.id,
                predictedMerchantId = activeMerchant.id,
                dedupFingerprint = "fp-tr",
                occurredAt = 500L, // 早于 wechat.initialBalanceTime (1000L)
            ),
            now = 2000L,
        ).getOrThrow()

        val transferValidation = pendingRepo.validate(transfer)
        assertTrue(transferValidation.targetAccountCleared)
        assertNull(transferValidation.payment.predictedTargetAccountId)
        assertTrue(transferValidation.categoryCleared)
        assertNull(transferValidation.payment.predictedCategoryId)
        assertTrue(transferValidation.merchantCleared)
        assertNull(transferValidation.payment.predictedMerchantId)
        assertTrue(transferValidation.requiresEarlyTimeConfirmation)
        assertFalse(transferValidation.canAutoConfirm)
    }

    @Test
    fun merchantAliasAndChannelMappingUpsertAndBackupV6RestoreClearsPending() = runTest {
        ledgerRepo.ensureDefaultLedger()
        val ledgerId = db.ledgerDao().getAll().first().id
        val cash = db.accountDao().getByCurrency("CNY").first()
        val food = db.categoryDao().getByLedgerAndType(ledgerId, CategoryType.EXPENSE).first { it.parentId == null }
        val m1 = merchantRepo.addMerchant(ledgerId, "瑞幸咖啡", setOf(food.id)).getOrThrow()
        val m2 = merchantRepo.addMerchant(ledgerId, "星巴克", setOf(food.id)).getOrThrow()

        val first = pendingRepo.upsertMerchantAlias(ledgerId, "  Luckin  Coffee ", "瑞幸咖啡(A店)", m1.id, now = 100L)
            .getOrThrow()
        assertEquals("luckin coffee", first.patternKey)
        assertEquals(1, first.hitCount)

        val second = pendingRepo.upsertMerchantAlias(ledgerId, "LUCKIN COFFEE", "瑞幸咖啡(B店)", m1.id, now = 200L)
            .getOrThrow()
        assertEquals(first.id, second.id)
        assertEquals(2, second.hitCount)
        assertEquals("瑞幸咖啡(B店)", second.rawSample)

        // 改绑到不同商家时重置 hitCount
        val remapped = pendingRepo.upsertMerchantAlias(ledgerId, "luckin coffee", "星巴克", m2.id, now = 300L)
            .getOrThrow()
        assertEquals(m2.id, remapped.merchantId)
        assertEquals(1, remapped.hitCount)

        pendingRepo.upsertChannelAccountMapping("wechat_pay", "CNY", cash.id, now = 400L).getOrThrow()
        assertEquals(cash.id, pendingRepo.findValidMappedAccountId("wechat_pay", "CNY"))

        // 添加一条待确认记录（不纳入备份，且恢复前必须清空）
        pendingRepo.add(
            PendingPaymentDraft(
                id = "pp-transient",
                ledgerId = ledgerId,
                channelKey = "wechat_pay",
                predictedType = TransactionType.EXPENSE,
                amount = 100L,
                currency = "CNY",
                dedupFingerprint = "fp-transient",
                occurredAt = 500L,
            ),
            now = 500L,
        ).getOrThrow()

        val backupRepo = BackupRepository(context, db, settings)
        val jsonBytes = backupRepo.buildBackupJson()
        val jsonText = jsonBytes.toString(Charsets.UTF_8)
        assertTrue(jsonText.contains("luckin coffee"))
        assertTrue(jsonText.contains("wechat_pay"))
        assertFalse(jsonText.contains("pp-transient"))

        // 恢复后 pending_payment 被清空，但 merchant_alias 与 channel_account_mapping 完整恢复
        backupRepo.restoreJson(jsonBytes).getOrThrow()
        assertTrue(db.pendingPaymentDao().getAll().isEmpty())
        assertEquals(m2.id, pendingRepo.findMerchantAlias(ledgerId, "luckin coffee")?.merchantId)
        assertEquals(cash.id, pendingRepo.findChannelAccountMapping("wechat_pay", "CNY")?.accountId)
    }
}
