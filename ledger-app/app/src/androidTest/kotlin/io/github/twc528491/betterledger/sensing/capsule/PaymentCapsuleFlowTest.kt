package io.github.twc528491.betterledger.sensing.capsule

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.data.local.database.AppDatabase
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.CategoryRepository
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.repository.MerchantRepository
import io.github.twc528491.betterledger.data.repository.PendingPaymentRepository
import io.github.twc528491.betterledger.data.repository.TransactionDraft
import io.github.twc528491.betterledger.data.repository.TransactionRepository
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.prediction.CategoryPredictor
import io.github.twc528491.betterledger.domain.sensing.PaymentEventMatcher
import io.github.twc528491.betterledger.domain.sensing.PaymentParser
import io.github.twc528491.betterledger.domain.sensing.RawPaymentSignal
import io.github.twc528491.betterledger.sensing.FormalSignalOutcome
import io.github.twc528491.betterledger.sensing.PaymentNotificationKind
import io.github.twc528491.betterledger.sensing.PaymentNotificationPresenter
import io.github.twc528491.betterledger.sensing.SampleCollector
import io.github.twc528491.betterledger.sensing.SensingCoordinator
import io.github.twc528491.betterledger.util.TimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 从识别付款到胶囊记账、撤销的整条路径，使用真实数据库，窗口用替身。 */
@RunWith(AndroidJUnit4::class)
class PaymentCapsuleFlowTest {

    private class FakeHost : CapsuleHost {
        var showable = true
        var controller: PaymentCapsuleController? = null
        override fun canShow() = showable
        override fun attach(controller: PaymentCapsuleController): Boolean {
            this.controller = controller
            return true
        }
        override fun detach() = Unit
    }

    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var transactions: TransactionRepository
    private lateinit var pending: PendingPaymentRepository
    private lateinit var coordinator: SensingCoordinator
    private lateinit var ledgerId: String
    private lateinit var foodId: String
    private val host = FakeHost()
    private var before = Triple(false, false, 4)
    private var lastUsedAccount: String? = null
    private var currentLedger: String? = null

    @Before
    fun setUp() = runBlocking {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        settings = SettingsRepository(context)
        before = Triple(
            settings.autoBookkeepingEnabled.first(),
            settings.paymentCapsuleEnabled.first(),
            settings.paymentBannerDelaySeconds.first(),
        )
        lastUsedAccount = settings.lastUsedAccountId.first()
        currentLedger = settings.currentLedgerId.first()
        settings.setAutoBookkeepingEnabled(true)
        settings.setPaymentCapsuleEnabled(true)
        settings.setPaymentBannerDelaySeconds(0)
        settings.setLastUsedAccountId(null)

        val ledgers = LedgerRepository(db.ledgerDao(), db.accountDao(), db.categoryDao(), settings)
        transactions = TransactionRepository(db)
        pending = PendingPaymentRepository(db)
        ledgers.ensureDefaultLedger()
        ledgerId = db.ledgerDao().getAll().first().id
        settings.setCurrentLedgerId(ledgerId)
        foodId = db.categoryDao().getByLedger(ledgerId).first { it.name == "餐饮" && it.parentId == null }.id
        coordinator = SensingCoordinator(
            context = context,
            settings = settings,
            sampleCollector = SampleCollector.fromContext(context),
            database = db,
            ledgerRepository = ledgers,
            accountRepository = AccountRepository(db),
            categoryRepository = CategoryRepository(db),
            merchantRepository = MerchantRepository(db),
            transactionRepository = transactions,
            pendingPaymentRepository = pending,
            paymentParser = PaymentParser.Default,
            paymentEventMatcher = PaymentEventMatcher(),
            categoryPredictor = CategoryPredictor,
            paymentNotificationPresenter = PaymentNotificationPresenter(context),
            capsuleHost = host,
        )
    }

    @After
    fun tearDown() = runBlocking {
        settings.setAutoBookkeepingEnabled(before.first)
        settings.setPaymentCapsuleEnabled(before.second)
        settings.setPaymentBannerDelaySeconds(before.third)
        settings.setLastUsedAccountId(lastUsedAccount)
        settings.setCurrentLedgerId(currentLedger)
        val presenter = PaymentNotificationPresenter(InstrumentationRegistry.getInstrumentation().targetContext)
        presenter.cancelAll(pending.getPending().map { it.id })
        db.close()
    }

    private suspend fun seedHistory() {
        val account = db.accountDao().getAll().first()
        db.accountDao().update(account.copy(initialBalanceTime = 0))
        repeat(3) {
            transactions.add(
                TransactionDraft(
                    ledgerId, TransactionType.EXPENSE, 2_200, "CNY", account.id, categoryId = foodId,
                    transactionTime = TimeUtils.now() - (it + 1) * 86_400_000L,
                ),
            ).getOrThrow()
        }
    }

    private suspend fun pay(text: String = "已支付¥22.00", key: String = "k1"): String {
        val now = TimeUtils.now()
        val outcome = coordinator.processFormalSignal(
            RawPaymentSignal(
                packageName = "com.tencent.mm", title = "微信支付", text = text,
                postTime = now, notificationKey = key,
            ),
        )
        return (outcome as FormalSignalOutcome.Created).paymentId
    }

    private suspend fun onMain(block: PaymentCapsuleController.() -> Unit) =
        withContext(Dispatchers.Main) { host.controller!!.block() }

    private suspend fun awaitState(predicate: (CapsuleState?) -> Boolean): CapsuleState? =
        withTimeout(5_000) { host.controller!!.state.first(predicate) }

    private suspend fun statusOf(id: String) = pending.getById(id)!!.status

    @Test
    fun recordingAndUndoingFromTheCapsule() = runBlocking {
        seedHistory()
        val id = pay()
        val shown = awaitState { it != null }!!
        assertEquals(PaymentNotificationKind.CONFIRM, shown.item.kind)
        assertEquals(foodId, shown.selectedId)
        assertTrue(shown.isPredicted)

        val other = shown.item.choices.first { it.category.id != foodId }.category.id
        onMain { expand(); select(other); record() }
        val recorded = awaitState { it?.phase is CapsulePhase.Recorded }!!
        val transactionId = (recorded.phase as CapsulePhase.Recorded).transactionId
        assertEquals(other, transactions.getById(transactionId)!!.categoryId)
        assertEquals(PendingPaymentStatus.CONFIRMED, statusOf(id))

        onMain { undo() }
        awaitState { it?.phase == CapsulePhase.Collapsed }
        assertTrue(transactions.getById(transactionId)!!.isDeleted)
        assertEquals(PendingPaymentStatus.PENDING, statusOf(id))

        // 撤销后可以重新记账，且只留下一笔正常账单
        onMain { expand(); record() }
        awaitState { it?.phase is CapsulePhase.Recorded }
        assertEquals(PendingPaymentStatus.CONFIRMED, statusOf(id))
        assertEquals(4, transactions.observeByLedger(ledgerId).first().count { !it.isDeleted })
    }

    @Test
    fun dismissingTheCapsuleKeepsThePaymentPending() = runBlocking {
        seedHistory()
        val id = pay()
        awaitState { it != null }
        onMain { swipeAway() }
        awaitState { it == null }
        assertEquals(PendingPaymentStatus.PENDING, statusOf(id))
        assertEquals(3, transactions.observeByLedger(ledgerId).first().size)
    }

    @Test
    fun ignoringElsewhereClosesTheCapsule() = runBlocking {
        seedHistory()
        val id = pay()
        awaitState { it != null }
        coordinator.handleDismissAction(id)
        awaitState { it == null }
        assertEquals(PendingPaymentStatus.DISMISSED, statusOf(id))
    }

    @Test
    fun suspectedDuplicateCannotBeRecordedDirectly() = runBlocking {
        seedHistory()
        pay(key = "k1")
        awaitState { it != null }
        onMain { swipeAway() }
        val second = pay(key = "k2")
        val shown = awaitState { it?.item?.paymentId == second }!!
        assertTrue(shown.needsReview)
        assertFalse(shown.canRecord)
        onMain { expand(); record() }
        assertEquals(PendingPaymentStatus.PENDING, statusOf(second))
    }

    @Test
    fun withoutAHostTheCapsuleIsNotUsed() = runBlocking {
        host.showable = false
        val id = pay()
        assertNull(host.controller)
        assertEquals(PendingPaymentStatus.PENDING, statusOf(id))
    }

    @Test
    fun turnedOffMeansNoCapsule() = runBlocking {
        settings.setPaymentCapsuleEnabled(false)
        pay()
        assertNull(host.controller)
    }
}
