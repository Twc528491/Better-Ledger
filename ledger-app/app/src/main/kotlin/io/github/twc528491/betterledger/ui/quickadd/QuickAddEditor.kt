package io.github.twc528491.betterledger.ui.quickadd

import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.BalanceCheckpointRepository
import io.github.twc528491.betterledger.data.repository.CategoryRepository
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.repository.MerchantRepository
import io.github.twc528491.betterledger.data.repository.PendingPaymentRepository
import io.github.twc528491.betterledger.data.repository.PendingPaymentValidation
import io.github.twc528491.betterledger.data.repository.TagRepository
import io.github.twc528491.betterledger.data.repository.TransactionDraft
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.domain.calc.AccountRules
import io.github.twc528491.betterledger.domain.calc.CalibrationRules
import io.github.twc528491.betterledger.domain.calc.TransactionRules
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Ledger
import io.github.twc528491.betterledger.domain.model.Merchant
import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.domain.model.Tag
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.prediction.PredictionReason
import io.github.twc528491.betterledger.domain.sensing.MerchantNameNormalizer
import io.github.twc528491.betterledger.sensing.PendingRecord
import io.github.twc528491.betterledger.sensing.PendingRecordResult
import io.github.twc528491.betterledger.sensing.SensingCoordinator
import io.github.twc528491.betterledger.sensing.capsule.CapsulePayment
import io.github.twc528491.betterledger.sensing.toEvent
import io.github.twc528491.betterledger.ui.transaction.AmountEntry
import io.github.twc528491.betterledger.ui.transaction.CategorySelection
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.util.UiText
import io.github.twc528491.betterledger.util.UserFacingException
import io.github.twc528491.betterledger.util.toUiText
import io.github.twc528491.betterledger.viewmodel.AddTransactionViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 盲记模式策略（纯函数，便于单测验证安全锁开启时的严格数据隔离）：
 * 当应用安全锁开启时，严禁暴露已有 [Merchant] 列表、已有商家 ID 预填或输入自动补全，
 * 仅保留本次通知解析出的商户名称文本（可编辑/清除），保存时静默关联。
 */
internal object QuickAddBlindPolicy {
    fun exposedMerchants(blindMode: Boolean, merchants: List<Merchant>): List<Merchant> =
        if (blindMode) emptyList() else merchants

    fun exposedMerchantId(blindMode: Boolean, predictedMerchantId: String?): String? =
        if (blindMode) null else predictedMerchantId

    fun initialMerchantText(
        blindMode: Boolean,
        rawMerchant: String?,
        matchedMerchantName: String?,
    ): String {
        val cleaned = rawMerchant?.let { MerchantNameNormalizer.clean(it) ?: it.trim() }.orEmpty()
        return if (blindMode) cleaned else matchedMerchantName?.takeIf { it.isNotBlank() } ?: cleaned
    }
}

data class QuickAddUiState(
    val loading: Boolean = true,
    val notFound: Boolean = false,
    val alreadyHandled: Boolean = false,
    val payment: PendingPayment? = null,
    val validation: PendingPaymentValidation? = null,
    /** 安全锁开启时为 true：隐藏已有商家选择列表与自动补全，确保“只写不读”。 */
    val blindMode: Boolean = false,
    val ledgers: List<Ledger> = emptyList(),
    val ledgerId: String? = null,
    val baseCurrency: String = "CNY",
    val type: TransactionType = TransactionType.EXPENSE,
    val amountText: String = "",
    val accountId: String? = null,
    val targetAccountId: String? = null,
    val categoryId: String? = null,
    val selectedRootId: String? = null,
    val secondaryQuickPicks: List<Category> = emptyList(),
    /** 快选行的候选分类（一级或二级，最多 5 个，预测命中的排最前）。 */
    val candidateCategories: List<Category> = emptyList(),
    /** 从“全部分类”里选过、候选里没有的分类；之后改选别的，它仍排在候选最前。 */
    val pinnedCategoryId: String? = null,
    /** 当前分类是预测出来的；用户改选任何分类后为 false，界面不再写“预测”。 */
    val isCategoryPredicted: Boolean = false,
    /** 预测依据的类别；与当前分类对不上时为空。 */
    val predictionReason: PredictionReason? = null,
    /** 仅在 blindMode == false 时可指向已有商家 ID。 */
    val merchantId: String? = null,
    /** 商户名称文本：盲记与普通模式均可编辑或清除。 */
    val merchantText: String = "",
    val selectedTagIds: Set<String> = emptySet(),
    val note: String = "",
    val time: Long = 0L,
    /** 仅含账户名称/类型/币种元数据，绝不查询或展示账户余额。 */
    val accounts: List<Account> = emptyList(),
    val expenseCategories: List<Category> = emptyList(),
    val incomeCategories: List<Category> = emptyList(),
    /** 安全锁开启（blindMode == true）时恒为空。 */
    val merchants: List<Merchant> = emptyList(),
    /** 安全锁开启（blindMode == true）时恒为空。 */
    val merchantOptions: List<Merchant> = emptyList(),
    val tags: List<Tag> = emptyList(),
    val accountsStartingLater: List<Account> = emptyList(),
    /** 等待上述确认的账单时间，以及确认后这些账户的当前余额是否不变（之后校准过）。 */
    val pendingBillTime: Long = 0L,
    val startMoveKeepsBalance: Boolean = false,
    /** 账户没有依据、退回到第一个可用账户；提示核对，仍可记账。用户选过账户后为 false。 */
    val isAccountGuessed: Boolean = false,
    /** 正在换账本：重新加载期间不接受修改。 */
    val isSwitchingLedger: Boolean = false,
    val isSaving: Boolean = false,
    /** 已记账或已忽略，可以撤销；为 null 表示还在填写。 */
    val outcome: QuickAddOutcome? = null,
    val error: UiText? = null,
    /** [error] 是记账没成功，再按一次会重试；其他错误不影响记账。 */
    val isSaveError: Boolean = false,
) {
    val involvedAccountIds: List<String>
        get() = listOfNotNull(accountId, targetAccountId.takeIf { type == TransactionType.TRANSFER })

    /** 没改过日期时，账单时间就是真实的付款时刻，可以直接判断在校准之前还是之后。 */
    val isTimeKnown: Boolean get() = payment?.occurredAt == time

    val categories: List<Category>
        get() = when (type) {
            TransactionType.EXPENSE -> expenseCategories
            TransactionType.INCOME -> incomeCategories
            TransactionType.TRANSFER -> emptyList()
        }

    val finished: Boolean get() = outcome != null

    /** 保存时要提前起始日期的账户：账单那天它们还没开始记账。 */
    val accountsToMoveStart: List<Account>
        get() = accountsStartingLater.ifEmpty {
            AddTransactionViewModel.startingOnLaterDay(accounts.filter { it.id in involvedAccountIds }, time)
        }
}

/** 这笔付款的处理结果。 */
sealed interface QuickAddOutcome {
    data class Recorded(val transactionId: String) : QuickAddOutcome
    data object Ignored : QuickAddOutcome
}

/**
 * 小窗界面需要的全部操作（由 [QuickAddEditor] 实现）。界面只依赖该接口，便于用假实现做 Compose 界面测试。
 */
interface QuickAddActions {
    /**
     * 现在的内容。界面拿到的状态是上次重组时的，可能还没有刚按下的那一下；
     * 要在原来内容上改、或者决定能不能记账时，都以这里为准。
     */
    val current: QuickAddUiState

    fun selectLedger(newLedgerId: String)
    fun setType(type: TransactionType)
    fun setAmountText(raw: String)

    /** 恢复成付款通知里的金额。 */
    fun restoreAmount()
    fun setAccountId(id: String?)
    fun setTargetAccountId(id: String?)
    fun swapAccounts()
    fun selectPrimaryCategory(rootId: String)
    fun selectSecondaryCategory(categoryId: String)
    fun setMerchantText(text: String)
    fun clearMerchant()
    fun pickExistingMerchant(merchantId: String)
    fun addMerchant(name: String, onDone: (Result<Unit>) -> Unit)
    fun setSelectedTagIds(ids: Set<String>)
    fun addTag(name: String, onDone: (Result<Unit>) -> Unit)
    fun setNote(note: String)
    fun setTime(ms: Long)
    fun confirmMoveAccountStart()
    fun dismissMoveAccountStart()
    fun dismissPayment()
    fun save(moveAccountStart: Boolean = false)

    /** 撤销刚才的记账：账单移入回收站，回到填写状态，改过的内容都在。 */
    fun undoRecord()

    /** 撤销刚才的忽略。 */
    fun undoDismiss()
}

/** 编辑器读写数据用到的仓库。 */
class QuickAddDeps(
    val settings: SettingsRepository,
    val ledgerRepository: LedgerRepository,
    val accountRepository: AccountRepository,
    val categoryRepository: CategoryRepository,
    val merchantRepository: MerchantRepository,
    val tagRepository: TagRepository,
    val balanceCheckpointRepository: BalanceCheckpointRepository,
    val pendingPaymentRepository: PendingPaymentRepository,
)

/**
 * 一笔待确认付款的草稿与编辑逻辑。不依赖任何 Activity 或窗口：悬浮窗与小窗用的是同一个实例，
 * 换窗口、旋转、收起后再打开，改过的内容都在。只在主线程使用。
 */
class QuickAddEditor internal constructor(
    override val paymentId: String,
    private val deps: QuickAddDeps,
    private val coordinator: SensingCoordinator,
    private val scope: CoroutineScope,
) : QuickAddActions, CapsulePayment {

    private enum class Field { LEDGER, TYPE, AMOUNT, ACCOUNT, CATEGORY, MERCHANT, NOTE, TAGS, TIME }

    /** 面板停在哪里，和草稿一起留着。 */
    override val view = PanelView()
    override val actions: QuickAddActions get() = this

    private val _uiState = MutableStateFlow(QuickAddUiState())
    override val uiState: StateFlow<QuickAddUiState> = _uiState
    override val current: QuickAddUiState get() = _uiState.value

    /** 用户改过的内容；付款有新信息（与银行短信合并）时不覆盖。 */
    private val touched = mutableSetOf<Field>()

    /** 换类型前的分类，换回来时恢复。 */
    private val categoryByType = mutableMapOf<TransactionType, CategoryDraft>()
    private var loadGeneration = 0
    private var loadsRunning = 0

    /** 换账本会让正在进行的重新读取作废；换完再读一次。 */
    private var switching: Job? = null
    private var predictedSecondaryOrder: List<String> = emptyList()

    private class CategoryDraft(
        val categoryId: String?,
        val isPredicted: Boolean,
        val candidates: List<Category>,
        val reason: PredictionReason?,
    )

    private val canEdit: Boolean get() = _uiState.value.run { !isSaving && !isSwitchingLedger && !finished }

    /** 用户有没有改过任何内容。 */
    val isTouched: Boolean get() = touched.isNotEmpty()

    /**
     * 读取付款并预测；已经有草稿时重新读取，只更新用户没有改过的内容。
     */
    fun load(): Job = scope.launch { loadNow() }

    suspend fun loadNow() {
        switching?.join()
        loadsRunning++
        try {
            loadOnce()
        } finally {
            loadsRunning--
        }
    }

    private suspend fun loadOnce() {
        val before = _uiState.value
        if (before.isSaving || before.outcome != null) return
        val generation = ++loadGeneration
        try {
            deps.ledgerRepository.ensureDefaultLedger()
            val blindMode = deps.settings.securityLockEnabled.first()
            val lastUsedAccountId = deps.settings.lastUsedAccountId.first()
            val validation = deps.pendingPaymentRepository.validateForReview(paymentId, lastUsedAccountId)
            if (generation != loadGeneration) return
            val payment = validation?.payment
            if (payment == null || payment.status != PendingPaymentStatus.PENDING) {
                _uiState.value = QuickAddUiState(
                    loading = false, notFound = payment == null, alreadyHandled = payment != null,
                    payment = payment, blindMode = blindMode,
                )
                return
            }
            val ledgers = deps.ledgerRepository.ledgers.first().filter { !it.isArchived }
            val ledger = ledgers.firstOrNull { it.id == before.ledgerId && Field.LEDGER in touched }
                ?: ledgers.firstOrNull { it.id == payment.ledgerId }
                ?: ledgers.firstOrNull { it.baseCurrency == payment.currency }
                ?: ledgers.firstOrNull()
            if (ledger == null) {
                _uiState.value = QuickAddUiState(
                    loading = false, payment = payment, validation = validation, blindMode = blindMode,
                    error = UiText.res(R.string.add_error_ledger_not_ready),
                )
                return
            }
            val fresh = loadLedgerScope(
                payment = payment,
                validation = validation,
                ledger = ledger,
                ledgers = ledgers,
                blindMode = blindMode,
                type = if (Field.TYPE in touched) before.type else payment.predictedType,
                amountText = if (Field.AMOUNT in touched) before.amountText else plainAmount(payment.amount),
                time = if (Field.TIME in touched) before.time else payment.occurredAt,
                note = before.note,
                preserveExistingIds = Field.LEDGER !in touched,
            )
            if (generation != loadGeneration) return
            // 读取期间用户还可以继续改，以现在的内容为准。
            val now = _uiState.value
            if (Field.TYPE in touched && now.payment != null && now.type != fresh.type) return loadOnce()
            _uiState.value = keepTouched(now, fresh)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (generation == loadGeneration && _uiState.value.loading) {
                _uiState.value = QuickAddUiState(loading = false, error = e.toUiText(R.string.add_error_load_failed))
            }
        }
    }

    /** 把用户改过、且在新数据里仍然有效的内容放回 [fresh]。 */
    private fun keepTouched(old: QuickAddUiState, fresh: QuickAddUiState): QuickAddUiState {
        var state = fresh.copy(
            selectedTagIds = old.selectedTagIds.filterTo(mutableSetOf()) { id -> fresh.tags.any { it.id == id } },
            amountText = if (Field.AMOUNT in touched) old.amountText else fresh.amountText,
            time = if (Field.TIME in touched) old.time else fresh.time,
            note = if (Field.NOTE in touched) old.note else fresh.note,
        )
        if (Field.ACCOUNT in touched && fresh.accounts.any { it.id == old.accountId }) {
            state = state.copy(
                accountId = old.accountId,
                isAccountGuessed = false,
                targetAccountId = old.targetAccountId.takeIf { id -> fresh.accounts.any { it.id == id } },
            )
        }
        if (Field.CATEGORY in touched && fresh.categories.any { it.id == old.categoryId }) {
            state = state.copy(
                categoryId = old.categoryId,
                pinnedCategoryId = old.pinnedCategoryId,
                selectedRootId = old.selectedRootId,
                secondaryQuickPicks = old.secondaryQuickPicks,
                isCategoryPredicted = false,
            )
        }
        if (Field.MERCHANT in touched) {
            state = state.copy(
                merchantId = old.merchantId?.takeIf { id -> fresh.merchants.any { it.id == id } },
                merchantText = old.merchantText,
            )
        }
        return state
    }

    /**
     * 切换目标账本：保留类型、金额、日期与备注，重新加载目标账本的分类、同币种账户、
     * （非盲记时）商家与标签，并重新预测。
     */
    override fun selectLedger(newLedgerId: String) {
        val s = _uiState.value
        val payment = s.payment ?: return
        if (s.ledgerId == newLedgerId || !canEdit) return
        val targetLedger = s.ledgers.firstOrNull { it.id == newLedgerId } ?: return
        val generation = ++loadGeneration
        val isLoadLost = loadsRunning > 0
        _uiState.value = s.copy(isSwitchingLedger = true, error = null, isSaveError = false)
        val job = scope.launch {
            try {
                val loaded = loadLedgerScope(
                    payment = payment,
                    validation = s.validation,
                    ledger = targetLedger,
                    ledgers = s.ledgers,
                    blindMode = s.blindMode,
                    type = s.type,
                    amountText = s.amountText,
                    time = s.time,
                    note = s.note,
                    preserveExistingIds = false,
                )
                if (generation != loadGeneration) return@launch
                touched += Field.LEDGER
                touched -= setOf(Field.ACCOUNT, Field.CATEGORY, Field.MERCHANT, Field.TAGS)
                categoryByType.clear()
                _uiState.value = loaded
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == loadGeneration) {
                    _uiState.value = s.copy(error = e.toUiText(R.string.add_error_load_failed), isSaveError = false)
                }
            }
        }
        switching = job
        if (isLoadLost) load()
    }

    private suspend fun loadLedgerScope(
        payment: PendingPayment,
        validation: PendingPaymentValidation?,
        ledger: Ledger,
        ledgers: List<Ledger>,
        blindMode: Boolean,
        type: TransactionType,
        amountText: String,
        time: Long,
        note: String,
        preserveExistingIds: Boolean,
    ): QuickAddUiState {
        val accounts = AccountRules.usableIn(
            deps.accountRepository.observeByCurrency(ledger.baseCurrency).first(),
            ledger.baseCurrency,
        )
        val allCategories = deps.categoryRepository.getByLedger(ledger.id).filter { !it.isArchived }
        val expenseCats = allCategories.filter { it.type == CategoryType.EXPENSE }
        val incomeCats = allCategories.filter { it.type == CategoryType.INCOME }
        val tags = deps.tagRepository.getByLedger(ledger.id).filter { !it.isArchived }

        val allMerchants = if (blindMode) {
            emptyList()
        } else {
            deps.merchantRepository.getByLedger(ledger.id).filter { !it.isArchived }
        }

        val syntheticEvent = payment.toEvent(type, ledger.baseCurrency)
        val prediction = coordinator.predictForEvent(syntheticEvent, overrideLedgerId = ledger.id)
        predictedSecondaryOrder = prediction.secondaryQuickPicks

        val activeCatsForType = when (type) {
            TransactionType.EXPENSE -> expenseCats
            TransactionType.INCOME -> incomeCats
            TransactionType.TRANSFER -> emptyList()
        }

        val resolvedCategoryId = if (type == TransactionType.TRANSFER) {
            null
        } else {
            val fromPayment = payment.predictedCategoryId.takeIf { preserveExistingIds && ledger.id == payment.ledgerId }
            val validFromPayment = fromPayment?.takeIf { id -> activeCatsForType.any { it.id == id } }
            validFromPayment ?: prediction.resolvedCategoryId?.takeIf { id -> activeCatsForType.any { it.id == id } }
        }

        val selectedRootId = CategorySelection.selectedRootId(activeCatsForType, resolvedCategoryId)
        val secondaryPicks = buildSecondaryQuickPicks(activeCatsForType, selectedRootId, predictedSecondaryOrder)

        val resolvedAccountId = run {
            val fromPayment = payment.predictedAccountId.takeIf { preserveExistingIds }
            val candidate = fromPayment?.takeIf { id -> accounts.any { it.id == id } }
                ?: prediction.predictedAccountId?.takeIf { id -> accounts.any { it.id == id } }
                ?: accounts.firstOrNull()?.id
            candidate
        }

        val resolvedTargetAccountId = if (type == TransactionType.TRANSFER) {
            val fromPayment = payment.predictedTargetAccountId.takeIf { preserveExistingIds }
            val candidate = fromPayment?.takeIf { id -> id != resolvedAccountId && accounts.any { it.id == id } }
                ?: prediction.predictedTargetAccountId?.takeIf { id ->
                    id != resolvedAccountId && accounts.any { it.id == id }
                }
            candidate
        } else {
            null
        }

        // 转账不记商家，但仍读出来：换回支出时还在。
        val candidateMerchantId = run {
            val fromPayment = payment.predictedMerchantId.takeIf { preserveExistingIds && ledger.id == payment.ledgerId }
            val validFromPayment = fromPayment?.takeIf { id -> allMerchants.any { it.id == id } }
            val predicted = prediction.predictedMerchantId?.takeIf { id -> allMerchants.any { it.id == id } }
            QuickAddBlindPolicy.exposedMerchantId(blindMode, validFromPayment ?: predicted)
        }

        val merchantOptions = if (blindMode || type == TransactionType.TRANSFER || selectedRootId == null) {
            emptyList()
        } else {
            QuickAddBlindPolicy.exposedMerchants(
                blindMode = false,
                merchants = deps.merchantRepository.getByCategory(ledger.id, selectedRootId),
            )
        }

        val matchedMerchantName = allMerchants.firstOrNull { it.id == candidateMerchantId }?.name
        val initialMerchantText = QuickAddBlindPolicy.initialMerchantText(
            blindMode = blindMode,
            rawMerchant = payment.rawMerchant,
            matchedMerchantName = matchedMerchantName,
        )

        val candidates = QuickAddCategories.candidates(activeCatsForType, prediction.candidateCategoryIds)
        return QuickAddUiState(
            loading = false,
            payment = payment,
            validation = validation,
            blindMode = blindMode,
            ledgers = ledgers,
            ledgerId = ledger.id,
            baseCurrency = ledger.baseCurrency,
            type = type,
            amountText = amountText,
            accountId = resolvedAccountId,
            isAccountGuessed = type != TransactionType.TRANSFER &&
                isAccountGuessed(payment, ledger.baseCurrency, accounts, resolvedAccountId),
            targetAccountId = resolvedTargetAccountId,
            categoryId = resolvedCategoryId,
            selectedRootId = selectedRootId,
            secondaryQuickPicks = secondaryPicks,
            candidateCategories = candidates,
            pinnedCategoryId = resolvedCategoryId?.takeIf { id -> candidates.none { it.id == id } },
            isCategoryPredicted = resolvedCategoryId != null,
            // 预选来自通知当时的预测；之后又记了别的账，重新预测的结果可能已不同，此时不写依据。
            predictionReason = prediction.reason.takeIf {
                resolvedCategoryId == null || resolvedCategoryId == prediction.resolvedCategoryId
            },
            merchantId = candidateMerchantId,
            merchantText = initialMerchantText,
            selectedTagIds = emptySet(),
            note = note,
            time = time,
            accounts = accounts,
            expenseCategories = expenseCats,
            incomeCategories = incomeCats,
            merchants = QuickAddBlindPolicy.exposedMerchants(blindMode, allMerchants),
            merchantOptions = merchantOptions,
            tags = tags,
        )
    }

    /** 预选的是第一个账户，而它既不是这个渠道记住的，也不是上次用过的：没有依据。只有一个账户时不用核对。 */
    private suspend fun isAccountGuessed(
        payment: PendingPayment,
        currency: String,
        accounts: List<Account>,
        accountId: String?,
    ): Boolean = accounts.size > 1 && accountId == accounts.first().id &&
        deps.pendingPaymentRepository.findValidMappedAccountId(payment.channelKey, currency) != accountId &&
        deps.settings.lastUsedAccountId.first() != accountId

    override fun setType(type: TransactionType) {
        val s = _uiState.value
        if (s.type == type || !canEdit) return
        touched += Field.TYPE
        categoryByType[s.type] = CategoryDraft(s.categoryId, s.isCategoryPredicted, s.candidateCategories, s.predictionReason)
        val next = s.copy(type = type)
        val kept = categoryByType[type]
        val rootId = CategorySelection.selectedRootId(next.categories, kept?.categoryId)
        _uiState.value = next.copy(
            categoryId = kept?.categoryId,
            selectedRootId = rootId,
            secondaryQuickPicks = buildSecondaryQuickPicks(next.categories, rootId, predictedSecondaryOrder),
            candidateCategories = kept?.candidates ?: QuickAddCategories.candidates(next.categories, emptyList()),
            isCategoryPredicted = kept?.isPredicted == true,
            predictionReason = kept?.reason,
            targetAccountId = null,
            accountsStartingLater = emptyList(),
            pinnedCategoryId = null,
            merchantOptions = emptyList(),
            error = null,
        )
        rootId?.let(::refreshMerchantOptionsForRoot)
    }

    override fun setAmountText(raw: String) {
        // 仅允许数字与最多一个小数点及两位小数
        val filtered = raw.replace("，", "").replace(",", "").replace("。", ".")
        if (filtered.isEmpty() || filtered.matches(Regex("""\d*(\.\d{0,2})?"""))) {
            if (!canEdit) return
            touched += Field.AMOUNT
            _uiState.value = _uiState.value.copy(amountText = filtered, error = null)
        }
    }

    override fun restoreAmount() {
        val payment = _uiState.value.payment ?: return
        if (!canEdit) return
        touched -= Field.AMOUNT
        _uiState.value = _uiState.value.copy(amountText = plainAmount(payment.amount), error = null)
    }

    override fun setAccountId(id: String?) {
        if (!canEdit) return
        touched += Field.ACCOUNT
        val s = _uiState.value
        val nextTarget = if (s.targetAccountId == id) null else s.targetAccountId
        _uiState.value = s.copy(
            accountId = id, isAccountGuessed = false, targetAccountId = nextTarget,
            accountsStartingLater = emptyList(), error = null,
        )
    }

    /** 转出与转入对调；转入还没选时不动。 */
    override fun swapAccounts() {
        val s = _uiState.value
        val target = s.targetAccountId ?: return
        if (!canEdit) return
        touched += Field.ACCOUNT
        _uiState.value = s.copy(
            accountId = target, isAccountGuessed = false, targetAccountId = s.accountId,
            accountsStartingLater = emptyList(), error = null,
        )
    }

    override fun setTargetAccountId(id: String?) {
        if (!canEdit) return
        touched += Field.ACCOUNT
        _uiState.value = _uiState.value.copy(targetAccountId = id, accountsStartingLater = emptyList(), error = null)
    }

    override fun selectPrimaryCategory(rootId: String) {
        if (!canEdit) return
        touched += Field.CATEGORY
        val s = _uiState.value
        val categories = s.categories
        val picks = buildSecondaryQuickPicks(categories, rootId, predictedSecondaryOrder)
        _uiState.value = s.copy(
            selectedRootId = rootId,
            categoryId = rootId,
            pinnedCategoryId = s.pinned(rootId),
            secondaryQuickPicks = picks,
            isCategoryPredicted = false,
            error = null,
        )
        refreshMerchantOptionsForRoot(rootId)
    }

    override fun selectSecondaryCategory(categoryId: String) {
        if (!canEdit) return
        touched += Field.CATEGORY
        val s = _uiState.value
        val categories = s.categories
        val rootId = CategorySelection.selectedRootId(categories, categoryId)
        val rootChanged = rootId != s.selectedRootId
        _uiState.value = s.copy(
            selectedRootId = rootId,
            categoryId = categoryId,
            pinnedCategoryId = s.pinned(categoryId),
            secondaryQuickPicks = if (rootChanged) {
                buildSecondaryQuickPicks(categories, rootId, predictedSecondaryOrder)
            } else {
                s.secondaryQuickPicks
            },
            isCategoryPredicted = false,
            error = null,
        )
        if (rootChanged && rootId != null) refreshMerchantOptionsForRoot(rootId)
    }

    private fun QuickAddUiState.pinned(categoryId: String): String? =
        if (candidateCategories.any { it.id == categoryId }) pinnedCategoryId else categoryId

    override fun setMerchantText(text: String) {
        if (!canEdit) return
        touched += Field.MERCHANT
        _uiState.value = _uiState.value.copy(
            merchantText = text,
            merchantId = null,
            error = null,
        )
    }

    override fun clearMerchant() {
        if (!canEdit) return
        touched += Field.MERCHANT
        _uiState.value = _uiState.value.copy(
            merchantText = "",
            merchantId = null,
            error = null,
        )
    }

    /** 仅在非盲记模式（!blindMode）下供 UI 选择已有商家。 */
    override fun pickExistingMerchant(merchantId: String) {
        if (!canEdit) return
        touched += Field.MERCHANT
        val s = _uiState.value
        if (s.blindMode) return
        val picked = (s.merchantOptions + s.merchants).firstOrNull { it.id == merchantId } ?: return
        _uiState.value = s.copy(
            merchantId = picked.id,
            merchantText = picked.name,
            error = null,
        )
    }

    override fun addMerchant(name: String, onDone: (Result<Unit>) -> Unit) {
        val s = _uiState.value
        if (s.blindMode) {
            setMerchantText(name.trim())
            onDone(Result.success(Unit))
            return
        }
        val ledgerId = s.ledgerId
        if (ledgerId == null) {
            onDone(Result.failure(UserFacingException(R.string.add_error_ledger_not_ready)))
            return
        }
        scope.launch {
            val rootId = CategorySelection.merchantRootId(s.categories, s.categoryId)
            deps.merchantRepository.addMerchant(ledgerId, name, rootId?.let { setOf(it) } ?: emptySet())
                .onSuccess { created ->
                    val current = _uiState.value
                    if (current.ledgerId == ledgerId && !current.blindMode) {
                        _uiState.value = current.copy(
                            merchants = (current.merchants + created).distinctBy { it.id },
                            merchantOptions = (current.merchantOptions + created).distinctBy { it.id },
                            merchantId = created.id.also { touched += Field.MERCHANT },
                            merchantText = created.name,
                        )
                    }
                    onDone(Result.success(Unit))
                }
                .onFailure { onDone(Result.failure(it)) }
        }
    }

    override fun setSelectedTagIds(ids: Set<String>) {
        if (!canEdit) return
        touched += Field.TAGS
        _uiState.value = _uiState.value.copy(selectedTagIds = ids)
    }

    override fun addTag(name: String, onDone: (Result<Unit>) -> Unit) {
        val ledgerId = _uiState.value.ledgerId
        if (ledgerId == null) {
            onDone(Result.failure(UserFacingException(R.string.add_error_ledger_not_ready)))
            return
        }
        scope.launch {
            deps.tagRepository.addTag(ledgerId, name)
                .onSuccess { tag ->
                    val current = _uiState.value
                    if (current.ledgerId == ledgerId) {
                        val selects = canEdit
                        if (selects) touched += Field.TAGS
                        _uiState.value = current.copy(
                            tags = (current.tags + tag).distinctBy { it.id },
                            selectedTagIds = if (selects) current.selectedTagIds + tag.id else current.selectedTagIds,
                        )
                    }
                    // 正在重新读取的那份可能还没有这个标签。
                    if (loadsRunning > 0) load()
                    onDone(Result.success(Unit))
                }
                .onFailure { onDone(Result.failure(it)) }
        }
    }

    override fun setNote(note: String) {
        if (!canEdit) return
        touched += Field.NOTE
        _uiState.value = _uiState.value.copy(note = note)
    }

    override fun setTime(ms: Long) {
        if (!canEdit) return
        touched += Field.TIME
        _uiState.value = _uiState.value.copy(time = ms, accountsStartingLater = emptyList(), error = null)
    }

    override fun confirmMoveAccountStart() {
        _uiState.value = _uiState.value.copy(accountsStartingLater = emptyList())
        save(moveAccountStart = true)
    }

    override fun dismissMoveAccountStart() {
        _uiState.value = _uiState.value.copy(accountsStartingLater = emptyList())
    }

    /** 忽略这笔付款；已在别处处理过时改为说明，不算忽略。 */
    override fun dismissPayment() {
        val s = _uiState.value
        if (!canEdit || s.payment == null) return
        loadGeneration++
        _uiState.value = s.copy(isSaving = true, error = null)
        scope.launch {
            val dismissed = coordinator.handleDismissAction(paymentId)
            _uiState.value = _uiState.value.copy(
                isSaving = false,
                outcome = QuickAddOutcome.Ignored.takeIf { dismissed },
                alreadyHandled = !dismissed,
            )
        }
    }

    override fun reload() {
        load()
    }

    override fun undo() = if (_uiState.value.outcome == QuickAddOutcome.Ignored) undoDismiss() else undoRecord()

    override fun undoRecord() {
        if (_uiState.value.outcome is QuickAddOutcome.Recorded) scope.launch { undoNow() }
    }

    override fun undoDismiss() {
        if (_uiState.value.outcome == QuickAddOutcome.Ignored) scope.launch { undoNow() }
    }

    /** 撤销并等它做完；@return 付款是否回到了待确认。 */
    suspend fun undoNow(): Boolean {
        val s = _uiState.value
        val outcome = s.outcome ?: return false
        if (s.isSaving) return false
        _uiState.value = s.copy(isSaving = true)
        val undone = when (outcome) {
            is QuickAddOutcome.Recorded -> coordinator.undoConfirmation(paymentId, outcome.transactionId)
            QuickAddOutcome.Ignored -> coordinator.reopenPending(paymentId).isSuccess
        }
        _uiState.value = _uiState.value.copy(isSaving = false, outcome = outcome.takeIf { !undone })
        return undone
    }

    /**
     * 确认入库：
     * - 走 [SensingCoordinator.recordPending]，与通知、胶囊共用；
     * - 保留“补记早于账户起始时间”的确认弹窗逻辑；
     * - 已在别处记过或忽略时不再写入。
     */
    override fun save(moveAccountStart: Boolean) {
        val s = _uiState.value
        if (s.isSaving || s.isSwitchingLedger || s.finished) return
        val payment = s.payment ?: return
        val ledgerId = s.ledgerId
        if (ledgerId == null) {
            _uiState.value = s.copy(error = UiText.res(R.string.add_error_ledger_not_ready))
            return
        }
        val amount = Money.parseToMinor(AmountEntry.forSaving(s.amountText))
        if (amount == null || amount <= 0L) {
            _uiState.value = s.copy(error = UiText.res(R.string.add_error_invalid_amount))
            return
        }

        // 正在重新读取的内容作废，不能在保存途中盖掉它。
        loadGeneration++
        _uiState.value = s.copy(isSaving = true, error = null, isSaveError = false)
        scope.launch {
            try {
                val accountId = s.accountId.orEmpty()
                if (accountId.isEmpty()) {
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        error = UiText.res(R.string.err_account_not_found),
                    )
                    return@launch
                }
                if (s.type != TransactionType.TRANSFER && s.categoryId.isNullOrBlank()) {
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        error = UiText.res(R.string.err_select_category),
                    )
                    return@launch
                }
                if (s.type == TransactionType.TRANSFER) {
                    val transferErr = TransactionRules.validateTransferAccounts(accountId, s.targetAccountId)
                    if (transferErr != null) {
                        _uiState.value = _uiState.value.copy(
                            isSaving = false,
                            error = UiText.res(transferErr),
                        )
                        return@launch
                    }
                }

                val checkpoints = deps.balanceCheckpointRepository.checkpointTimesOnDay(s.involvedAccountIds, s.time)
                val billTime = CalibrationRules.billTime(s.time, checkpoints, s.isTimeKnown)

                // 若早于账户起始日期且尚未获得用户确认，先弹确认框，不提前建商家。
                val startingLater = s.accounts.filter {
                    it.id in s.involvedAccountIds && it.initialBalanceTime > billTime
                }
                if (!moveAccountStart) {
                    val toConfirm = AddTransactionViewModel.startingOnLaterDay(startingLater, billTime)
                    if (toConfirm.isNotEmpty()) {
                        askToMoveAccountStart(toConfirm, billTime)
                        return@launch
                    }
                }

                val effectiveMoveStart = moveAccountStart || startingLater.isNotEmpty()

                val isTransfer = s.type == TransactionType.TRANSFER
                val result = coordinator.recordPending(
                    payment.id,
                    PendingRecord(
                        draft = TransactionDraft(
                            ledgerId = ledgerId,
                            type = s.type,
                            amount = amount,
                            currency = s.baseCurrency,
                            accountId = accountId,
                            targetAccountId = s.targetAccountId.takeIf { isTransfer },
                            categoryId = s.categoryId.takeIf { !isTransfer },
                            merchantId = s.merchantId.takeIf { !isTransfer && !s.blindMode },
                            note = s.note,
                            transactionTime = billTime,
                            tagIds = s.selectedTagIds.toList(),
                        ),
                        merchantText = s.merchantText.trim().takeIf { it.isNotEmpty() && !isTransfer },
                        moveAccountStart = effectiveMoveStart,
                    ),
                )
                when (result) {
                    is PendingRecordResult.Recorded ->
                        _uiState.value = _uiState.value.copy(
                            isSaving = false,
                            outcome = QuickAddOutcome.Recorded(result.transactionId),
                            error = null,
                        )
                    PendingRecordResult.AlreadyHandled ->
                        _uiState.value = _uiState.value.copy(isSaving = false, alreadyHandled = true, error = null)
                    is PendingRecordResult.Failed -> {
                        val e = result.error
                        val toConfirm = if ((e as? UserFacingException)?.messageRes in START_TIME_ERRORS) {
                            AddTransactionViewModel.startingOnLaterDay(startingLater, billTime)
                        } else {
                            emptyList()
                        }
                        if (toConfirm.isNotEmpty()) {
                            askToMoveAccountStart(toConfirm, billTime)
                        } else {
                            _uiState.value = _uiState.value.copy(
                                isSaving = false,
                                error = e.toUiText(R.string.panel_not_saved),
                                isSaveError = true,
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    error = e.toUiText(R.string.panel_not_saved),
                    isSaveError = true,
                )
            }
        }
    }

    private suspend fun askToMoveAccountStart(accounts: List<Account>, billTime: Long) {
        val keepsBalance = deps.accountRepository.areCalibratedAfter(accounts.map { it.id }, billTime)
        _uiState.value = _uiState.value.copy(
            isSaving = false,
            accountsStartingLater = accounts,
            pendingBillTime = billTime,
            startMoveKeepsBalance = keepsBalance,
            error = null,
        )
    }

    private fun refreshMerchantOptionsForRoot(rootId: String) {
        val s = _uiState.value
        if (s.blindMode || s.type == TransactionType.TRANSFER) return
        val ledgerId = s.ledgerId ?: return
        scope.launch {
            runCatching { deps.merchantRepository.getByCategory(ledgerId, rootId) }
                .onSuccess { options ->
                    val current = _uiState.value
                    if (!current.blindMode && current.ledgerId == ledgerId && current.selectedRootId == rootId) {
                        _uiState.value = current.copy(
                            merchantOptions = QuickAddBlindPolicy.exposedMerchants(false, options),
                        )
                    }
                }
        }
    }

    private fun buildSecondaryQuickPicks(
        categories: List<Category>,
        rootId: String?,
        predictedOrder: List<String>,
    ): List<Category> {
        if (rootId == null) return emptyList()
        val children = CategorySelection.children(categories, rootId)
        if (children.isEmpty()) return emptyList()
        val rankMap = predictedOrder.withIndex().associate { it.value to it.index }
        return children.sortedWith(
            compareBy<Category> { rankMap[it.id] ?: Int.MAX_VALUE }
                .thenBy { it.sortOrder }
                .thenBy { it.id },
        )
    }

    private companion object {
        val START_TIME_ERRORS = setOf(
            R.string.err_time_before_account_start,
            R.string.err_time_before_target_start,
        )

        fun plainAmount(minor: Long): String = Money.formatMinor(minor).replace(",", "")
    }
}

/** 按付款 id 存在内存里的草稿。只在主线程使用。 */
class QuickAddEditors(private val create: (String) -> QuickAddEditor) {
    private val editors = LinkedHashMap<String, QuickAddEditor>()

    /** 已处理、结果通知上还能撤销的付款。 */
    private val undoable = HashSet<String>()

    /** 没有时新建；调用方负责 [QuickAddEditor.load]。 */
    fun of(paymentId: String): QuickAddEditor {
        val isForUndo = undoable.remove(paymentId)
        // 只为撤销留着的，再打开时重新读取，说明它已经处理过。
        val editor = editors.remove(paymentId)?.takeUnless { isForUndo && it.uiState.value.finished } ?: create(paymentId)
        editors[paymentId] = editor
        while (editors.size > MAX_DRAFTS) editors.remove(editors.keys.first())
        return editor
    }

    fun find(paymentId: String): QuickAddEditor? = editors[paymentId]

    /** 结果改用通知显示：草稿留到撤销或挤掉为止。 */
    fun keepForUndo(paymentId: String) {
        if (paymentId in editors) undoable += paymentId
    }

    /** 不再显示：已处理或没有改过的不必留着，改过的留到下次打开。 */
    fun release(paymentId: String) {
        val editor = editors[paymentId] ?: return
        val state = editor.uiState.value
        if (!state.finished) undoable -= paymentId else if (paymentId in undoable) return
        if (state.finished || state.alreadyHandled || state.notFound || !editor.isTouched) editors.remove(paymentId)
    }

    private companion object {
        const val MAX_DRAFTS = 20
    }
}
