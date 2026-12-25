package io.github.twc528491.betterledger.data

import android.content.Context
import io.github.twc528491.betterledger.data.backup.BackupRepository
import io.github.twc528491.betterledger.data.local.database.AppDatabase
import io.github.twc528491.betterledger.data.repository.AccountMergeRepository
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.BalanceCheckpointRepository
import io.github.twc528491.betterledger.data.repository.BudgetRepository
import io.github.twc528491.betterledger.data.repository.CategoryRepository
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.repository.MerchantRepository
import io.github.twc528491.betterledger.data.repository.PendingPaymentRepository
import io.github.twc528491.betterledger.data.repository.PurgeRepository
import io.github.twc528491.betterledger.data.repository.RecurringChargeRepository
import io.github.twc528491.betterledger.data.repository.TagRepository
import io.github.twc528491.betterledger.data.repository.TransactionRepository
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.data.update.UpdateRepository
import io.github.twc528491.betterledger.domain.prediction.CategoryPredictor
import io.github.twc528491.betterledger.domain.sensing.PaymentEventMatcher
import io.github.twc528491.betterledger.domain.sensing.PaymentParser
import io.github.twc528491.betterledger.navigation.MainPage
import io.github.twc528491.betterledger.sensing.PaymentNotificationPresenter
import io.github.twc528491.betterledger.sensing.SampleCollector
import io.github.twc528491.betterledger.sensing.SensingCoordinator
import io.github.twc528491.betterledger.sensing.capsule.OverlayCapsuleHost
import io.github.twc528491.betterledger.ui.theme.Appearance
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/**
 * 手动依赖容器（V1 不引入 Hilt / Dagger）。
 * 由 [io.github.twc528491.betterledger.LedgerApplication] 持有。
 */
class AppContainer(context: Context) {

    val database: AppDatabase = AppDatabase.getInstance(context)
    val settings: SettingsRepository = SettingsRepository(context)

    /** 预置数据 / 生成文本按创建时的应用语言解析。 */
    val textResolver: TextResolver = TextResolver.of(context)

    val categoryRepository = CategoryRepository(database, textResolver)
    /** 主界面、记账小窗与悬浮胶囊共用的外观设置。 */
    val appearance: Flow<Appearance> =
        combine(settings.themeMode, settings.colorPalette, categoryRepository.colorSlots, settings.uiStyle, ::Appearance)

    /** 其他界面要求主界面打开的页面；打开后清空。 */
    val requestedPage = MutableStateFlow<MainPage?>(null)

    /** 从悬浮窗或记账小窗打开应用的某个主页面。 */
    fun openMainPage(context: Context, page: MainPage) {
        requestedPage.value = page
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let(context::startActivity)
    }

    val merchantRepository = MerchantRepository(database)
    val tagRepository = TagRepository(database.tagDao())
    val accountRepository = AccountRepository(database)
    val transactionRepository = TransactionRepository(database)
    val balanceCheckpointRepository = BalanceCheckpointRepository(database, transactionRepository)
    val recurringChargeRepository = RecurringChargeRepository(database, transactionRepository, textResolver)
    val budgetRepository = BudgetRepository(
        database = database,
        categoryRepository = categoryRepository,
    )
    val ledgerRepository = LedgerRepository(
        ledgerDao = database.ledgerDao(),
        accountDao = database.accountDao(),
        categoryDao = database.categoryDao(),
        settings = settings,
        text = textResolver,
    )
    val purgeRepository = PurgeRepository(database)
    val accountMergeRepository = AccountMergeRepository(database, settings)
    val backupRepository = BackupRepository(
        context = context.applicationContext,
        database = database,
        settings = settings,
    )
    val updateRepository = UpdateRepository(
        context = context.applicationContext,
        settings = settings,
    )
    val pendingPaymentRepository = PendingPaymentRepository(database)
    val paymentParser: PaymentParser = PaymentParser.Default
    val paymentEventMatcher: PaymentEventMatcher = PaymentEventMatcher()
    val categoryPredictor: CategoryPredictor = CategoryPredictor
    val paymentNotificationPresenter: PaymentNotificationPresenter =
        PaymentNotificationPresenter(context.applicationContext)
    val sampleCollector: SampleCollector = SampleCollector.fromContext(context.applicationContext)
    val sensingCoordinator: SensingCoordinator = SensingCoordinator(
        context = context.applicationContext,
        settings = settings,
        sampleCollector = sampleCollector,
        database = database,
        ledgerRepository = ledgerRepository,
        accountRepository = accountRepository,
        categoryRepository = categoryRepository,
        merchantRepository = merchantRepository,
        transactionRepository = transactionRepository,
        pendingPaymentRepository = pendingPaymentRepository,
        paymentParser = paymentParser,
        paymentEventMatcher = paymentEventMatcher,
        categoryPredictor = categoryPredictor,
        paymentNotificationPresenter = paymentNotificationPresenter,
        tagRepository = tagRepository,
        balanceCheckpointRepository = balanceCheckpointRepository,
        capsuleHost = OverlayCapsuleHost(context.applicationContext, appearance) { openMainPage(context.applicationContext, MainPage.ACCOUNTS) },
    )
}
