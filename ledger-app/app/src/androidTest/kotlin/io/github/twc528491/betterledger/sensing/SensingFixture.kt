package io.github.twc528491.betterledger.sensing

import android.content.Context
import androidx.room.Room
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
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.prediction.CategoryPredictor
import io.github.twc528491.betterledger.domain.sensing.PaymentEventMatcher
import io.github.twc528491.betterledger.domain.sensing.PaymentParser
import io.github.twc528491.betterledger.domain.sensing.RawPaymentSignal
import io.github.twc528491.betterledger.sensing.FormalSignalOutcome
import io.github.twc528491.betterledger.sensing.PaymentNotificationPresenter
import io.github.twc528491.betterledger.sensing.SampleCollector
import io.github.twc528491.betterledger.sensing.SensingCoordinator
import io.github.twc528491.betterledger.sensing.capsule.CapsuleHost
import io.github.twc528491.betterledger.sensing.capsule.CapsuleScreen
import io.github.twc528491.betterledger.sensing.capsule.PaymentCapsuleController
import io.github.twc528491.betterledger.util.TimeUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** 识别付款到记账的整条链路：真实数据库、替身悬浮窗。用完要 [tearDown]，会恢复改过的设置。 */
class SensingFixture(private val realHost: CapsuleHost? = null) {

    class FakeHost : CapsuleHost {
        var showable = true
        var controller: PaymentCapsuleController? = null
        override fun canShow() = showable
        override fun attach(controller: PaymentCapsuleController, from: CapsuleScreen?): Boolean {
            this.controller = controller
            return true
        }
        override fun detach(isImmediate: Boolean) = Unit
    }

    lateinit var db: AppDatabase
    lateinit var settings: SettingsRepository
    lateinit var transactions: TransactionRepository
    lateinit var pending: PendingPaymentRepository
    lateinit var coordinator: SensingCoordinator
    lateinit var ledgerId: String
    lateinit var foodId: String
    val host = FakeHost()
    private var before = Triple(false, false, 4)
    private var lastUsedAccount: String? = null
    private var currentLedger: String? = null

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

        val ledgers = LedgerRepository(db, settings)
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
            capsuleHost = realHost ?: host,
        )
    }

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

    suspend fun seedHistory() {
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

    suspend fun pay(text: String = "已支付¥22.00", key: String = "k1"): String {
        val now = TimeUtils.now()
        val outcome = coordinator.processFormalSignal(
            RawPaymentSignal(
                packageName = "com.tencent.mm", title = "微信支付", text = text,
                postTime = now, notificationKey = key,
            ),
        )
        return (outcome as FormalSignalOutcome.Created).paymentId
    }

    /** 同一笔付款的银行短信。 */
    suspend fun bankSms(amount: String): FormalSignalOutcome = coordinator.processFormalSignal(
        RawPaymentSignal(
            packageName = "com.android.mms", title = "95588",
            text = "您尾号1234卡消费支出人民币${amount}元，余额100.00元。【工商银行】",
            postTime = TimeUtils.now(), notificationKey = "sms",
        ),
    )
}
