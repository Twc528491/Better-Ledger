package io.github.twc528491.betterledger.ui.quickadd

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.repository.PendingPaymentValidation
import io.github.twc528491.betterledger.data.repository.TransactionDraft
import io.github.twc528491.betterledger.domain.calc.AccountRules
import io.github.twc528491.betterledger.domain.calc.SameDayCalibration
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
import io.github.twc528491.betterledger.domain.sensing.ParsedPaymentEvent
import io.github.twc528491.betterledger.domain.sensing.RecentPaymentCandidate
import io.github.twc528491.betterledger.ui.transaction.AmountEntry
import io.github.twc528491.betterledger.ui.transaction.CategorySelection
import io.github.twc528491.betterledger.util.Money
import io.github.twc528491.betterledger.util.UiText
import io.github.twc528491.betterledger.util.UserFacingException
import io.github.twc528491.betterledger.util.toUiText
import io.github.twc528491.betterledger.viewmodel.AddTransactionViewModel
import kotlinx.coroutines.CancellationException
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
    val sameDayCalibration: SameDayCalibration = SameDayCalibration(),
    val isSaving: Boolean = false,
    val finished: Boolean = false,
    val error: UiText? = null,
) {
    val involvedAccountIds: List<String>
        get() = listOfNotNull(accountId, targetAccountId.takeIf { type == TransactionType.TRANSFER })

    /** 没改过日期时，账单时间就是真实的付款时刻，可以直接判断在校准之前还是之后。 */
    val isTimeKnown: Boolean get() = payment?.occurredAt == time

    val isBeforeCalibration: Boolean get() = sameDayCalibration.isBefore(time, isTimeKnown)
}

/**
 * 小窗界面需要的全部操作（由 [QuickAddViewModel] 实现）。界面只依赖该接口，便于用假实现做 Compose 界面测试。
 */
interface QuickAddActions {
    fun selectLedger(newLedgerId: String)
    fun setType(type: TransactionType)
    fun setAmountText(raw: String)
    fun setAccountId(id: String?)
    fun setTargetAccountId(id: String?)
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
    fun setBeforeCalibration(before: Boolean)
    fun confirmMoveAccountStart()
    fun dismissMoveAccountStart()
    fun dismissPayment()
    fun save(moveAccountStart: Boolean = false)
}

class QuickAddViewModel(
    private val container: AppContainer,
) : ViewModel(), QuickAddActions {

    private val _uiState = MutableStateFlow(QuickAddUiState())
    val uiState: StateFlow<QuickAddUiState> = _uiState

    private var loadGeneration = 0
    private var lastLoadedPaymentId: String? = null
    private var predictedSecondaryOrder: List<String> = emptyList()

    fun load(paymentId: String, forceReload: Boolean = false) {
        if (!forceReload && lastLoadedPaymentId == paymentId && !_uiState.value.loading) return
        lastLoadedPaymentId = paymentId
        val generation = ++loadGeneration
        _uiState.value = QuickAddUiState(loading = true)

        viewModelScope.launch {
            try {
                container.ledgerRepository.ensureDefaultLedger()
                val blindMode = container.settings.securityLockEnabled.first()
                val lastUsedAccountId = container.settings.lastUsedAccountId.first()
                val validation = container.pendingPaymentRepository.validateForReview(paymentId, lastUsedAccountId)
                if (generation != loadGeneration) return@launch

                if (validation == null) {
                    container.paymentNotificationPresenter.cancel(paymentId)
                    _uiState.value = QuickAddUiState(loading = false, notFound = true, blindMode = blindMode)
                    return@launch
                }

                val payment = validation.payment
                if (payment.status != PendingPaymentStatus.PENDING) {
                    container.paymentNotificationPresenter.cancel(paymentId)
                    _uiState.value = QuickAddUiState(
                        loading = false,
                        alreadyHandled = true,
                        payment = payment,
                        blindMode = blindMode,
                    )
                    return@launch
                }

                val ledgers = container.ledgerRepository.ledgers.first().filter { !it.isArchived }
                val targetLedger = ledgers.firstOrNull { it.id == payment.ledgerId }
                    ?: ledgers.firstOrNull { it.baseCurrency == payment.currency }
                    ?: ledgers.firstOrNull()

                if (targetLedger == null) {
                    _uiState.value = QuickAddUiState(
                        loading = false,
                        payment = payment,
                        validation = validation,
                        blindMode = blindMode,
                        error = UiText.res(R.string.add_error_ledger_not_ready),
                    )
                    return@launch
                }

                val loaded = loadLedgerScope(
                    payment = payment,
                    validation = validation,
                    ledger = targetLedger,
                    ledgers = ledgers,
                    blindMode = blindMode,
                    type = payment.predictedType,
                    amountText = Money.formatMinor(payment.amount).replace(",", ""),
                    time = payment.occurredAt,
                    note = "",
                    preserveExistingIds = true,
                )
                if (generation != loadGeneration) return@launch
                _uiState.value = loaded
                refreshSameDayCalibration()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == loadGeneration) {
                    _uiState.value = QuickAddUiState(
                        loading = false,
                        error = e.toUiText(R.string.add_error_load_failed),
                    )
                }
            }
        }
    }

    /**
     * 切换目标账本：重新加载目标账本的分类、同币种账户、（非盲记时）商家与标签，并重新运行预测。
     */
    override fun selectLedger(newLedgerId: String) {
        val s = _uiState.value
        val payment = s.payment ?: return
        if (s.ledgerId == newLedgerId) return
        val targetLedger = s.ledgers.firstOrNull { it.id == newLedgerId } ?: return
        val generation = ++loadGeneration

        viewModelScope.launch {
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
                _uiState.value = loaded
                refreshSameDayCalibration()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == loadGeneration) {
                    _uiState.value = s.copy(error = e.toUiText(R.string.add_error_load_failed))
                }
            }
        }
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
            container.accountRepository.observeByCurrency(ledger.baseCurrency).first(),
            ledger.baseCurrency,
        )
        val allCategories = container.categoryRepository.getByLedger(ledger.id).filter { !it.isArchived }
        val expenseCats = allCategories.filter { it.type == CategoryType.EXPENSE }
        val incomeCats = allCategories.filter { it.type == CategoryType.INCOME }
        val tags = container.tagRepository.getByLedger(ledger.id).filter { !it.isArchived }

        val allMerchants = if (blindMode) {
            emptyList()
        } else {
            container.merchantRepository.getByLedger(ledger.id).filter { !it.isArchived }
        }

        val syntheticEvent = buildSyntheticEvent(payment, type, ledger.baseCurrency)
        val prediction = container.sensingCoordinator.predictForEvent(syntheticEvent, overrideLedgerId = ledger.id)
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

        val candidateMerchantId = if (type == TransactionType.TRANSFER) {
            null
        } else {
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
                merchants = container.merchantRepository.getByCategory(ledger.id, selectedRootId),
            )
        }

        val matchedMerchantName = allMerchants.firstOrNull { it.id == candidateMerchantId }?.name
        val initialMerchantText = if (type == TransactionType.TRANSFER) {
            ""
        } else {
            QuickAddBlindPolicy.initialMerchantText(
                blindMode = blindMode,
                rawMerchant = payment.rawMerchant,
                matchedMerchantName = matchedMerchantName,
            )
        }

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
            targetAccountId = resolvedTargetAccountId,
            categoryId = resolvedCategoryId,
            selectedRootId = selectedRootId,
            secondaryQuickPicks = secondaryPicks,
            candidateCategories = QuickAddCategories.candidates(activeCatsForType, prediction.candidateCategoryIds),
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

    override fun setType(type: TransactionType) {
        val s = _uiState.value
        if (s.type == type) return
        _uiState.value = s.copy(
            type = type,
            categoryId = null,
            selectedRootId = null,
            secondaryQuickPicks = emptyList(),
            candidateCategories = QuickAddCategories.candidates(
                when (type) {
                    TransactionType.EXPENSE -> s.expenseCategories
                    TransactionType.INCOME -> s.incomeCategories
                    TransactionType.TRANSFER -> emptyList()
                },
                emptyList(),
            ),
            isCategoryPredicted = false,
            predictionReason = null,
            targetAccountId = null,
            merchantId = if (type == TransactionType.TRANSFER) null else s.merchantId,
            merchantText = if (type == TransactionType.TRANSFER) "" else s.merchantText,
            merchantOptions = emptyList(),
            error = null,
        )
        refreshSameDayCalibration()
    }

    /** 账户、日期或类型变化后重新查当天的校准；用户之前拨动的开关不再适用。 */
    private fun refreshSameDayCalibration() {
        val s = _uiState.value
        val ids = s.involvedAccountIds
        _uiState.value = s.copy(sameDayCalibration = s.sameDayCalibration.copy(choice = null))
        viewModelScope.launch {
            val times = runCatching { container.balanceCheckpointRepository.checkpointTimesOnDay(ids, s.time) }
                .getOrDefault(emptyList())
            val current = _uiState.value
            if (current.time == s.time && current.involvedAccountIds == ids) {
                _uiState.value = current.copy(
                    sameDayCalibration = current.sameDayCalibration.copy(checkpoints = times),
                )
            }
        }
    }

    override fun setBeforeCalibration(before: Boolean) {
        val s = _uiState.value
        _uiState.value = s.copy(sameDayCalibration = s.sameDayCalibration.copy(choice = before), error = null)
    }

    override fun setAmountText(raw: String) {
        // 仅允许数字与最多一个小数点及两位小数
        val filtered = raw.replace("，", "").replace(",", "").replace("。", ".")
        if (filtered.isEmpty() || filtered.matches(Regex("""\d*(\.\d{0,2})?"""))) {
            _uiState.value = _uiState.value.copy(amountText = filtered, error = null)
        }
    }

    override fun setAccountId(id: String?) {
        val s = _uiState.value
        val nextTarget = if (s.targetAccountId == id) null else s.targetAccountId
        _uiState.value = s.copy(accountId = id, targetAccountId = nextTarget, error = null)
        refreshSameDayCalibration()
    }

    override fun setTargetAccountId(id: String?) {
        _uiState.value = _uiState.value.copy(targetAccountId = id, error = null)
        refreshSameDayCalibration()
    }

    override fun selectPrimaryCategory(rootId: String) {
        val s = _uiState.value
        val categories = activeCategoriesOf(s)
        val picks = buildSecondaryQuickPicks(categories, rootId, predictedSecondaryOrder)
        _uiState.value = s.copy(
            selectedRootId = rootId,
            categoryId = rootId,
            secondaryQuickPicks = picks,
            isCategoryPredicted = false,
            error = null,
        )
        refreshMerchantOptionsForRoot(rootId)
    }

    override fun selectSecondaryCategory(categoryId: String) {
        val s = _uiState.value
        val categories = activeCategoriesOf(s)
        val rootId = CategorySelection.selectedRootId(categories, categoryId)
        val rootChanged = rootId != s.selectedRootId
        _uiState.value = s.copy(
            selectedRootId = rootId,
            categoryId = categoryId,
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

    override fun setMerchantText(text: String) {
        _uiState.value = _uiState.value.copy(
            merchantText = text,
            merchantId = null,
            error = null,
        )
    }

    override fun clearMerchant() {
        _uiState.value = _uiState.value.copy(
            merchantText = "",
            merchantId = null,
            error = null,
        )
    }

    /** 仅在非盲记模式（!blindMode）下供 UI 选择已有商家。 */
    override fun pickExistingMerchant(merchantId: String) {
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
        viewModelScope.launch {
            val rootId = CategorySelection.merchantRootId(activeCategoriesOf(s), s.categoryId)
            container.merchantRepository.addMerchant(ledgerId, name, rootId?.let { setOf(it) } ?: emptySet())
                .onSuccess { created ->
                    val current = _uiState.value
                    if (current.ledgerId == ledgerId && !current.blindMode) {
                        _uiState.value = current.copy(
                            merchants = (current.merchants + created).distinctBy { it.id },
                            merchantOptions = (current.merchantOptions + created).distinctBy { it.id },
                            merchantId = created.id,
                            merchantText = created.name,
                        )
                    }
                    onDone(Result.success(Unit))
                }
                .onFailure { onDone(Result.failure(it)) }
        }
    }

    override fun setSelectedTagIds(ids: Set<String>) {
        _uiState.value = _uiState.value.copy(selectedTagIds = ids)
    }

    override fun addTag(name: String, onDone: (Result<Unit>) -> Unit) {
        val ledgerId = _uiState.value.ledgerId
        if (ledgerId == null) {
            onDone(Result.failure(UserFacingException(R.string.add_error_ledger_not_ready)))
            return
        }
        viewModelScope.launch {
            container.tagRepository.addTag(ledgerId, name)
                .onSuccess { tag ->
                    val current = _uiState.value
                    if (current.ledgerId == ledgerId) {
                        _uiState.value = current.copy(tags = (current.tags + tag).distinctBy { it.id })
                    }
                    onDone(Result.success(Unit))
                }
                .onFailure { onDone(Result.failure(it)) }
        }
    }

    override fun setNote(note: String) {
        _uiState.value = _uiState.value.copy(note = note)
    }

    override fun setTime(ms: Long) {
        _uiState.value = _uiState.value.copy(time = ms, error = null)
        refreshSameDayCalibration()
    }

    override fun confirmMoveAccountStart() {
        _uiState.value = _uiState.value.copy(accountsStartingLater = emptyList())
        save(moveAccountStart = true)
    }

    override fun dismissMoveAccountStart() {
        _uiState.value = _uiState.value.copy(accountsStartingLater = emptyList())
    }

    /** 忽略当前待确认记录，撤掉通知并关闭小窗。 */
    override fun dismissPayment() {
        val payment = _uiState.value.payment ?: run {
            _uiState.value = _uiState.value.copy(finished = true)
            return
        }
        viewModelScope.launch {
            container.sensingCoordinator.handleDismissAction(payment.id)
            _uiState.value = _uiState.value.copy(finished = true)
        }
    }

    /**
     * 确认入库：
     * - 严格通过 [TransactionRepository.add] 校验并入库；
     * - 保留“补记早于账户起始时间”的确认弹窗逻辑；
     * - 成功后回写 `merchant_alias`、`channel_account_mapping`、标记 `CONFIRMED` 并撤掉通知。
     */
    override fun save(moveAccountStart: Boolean) {
        val s = _uiState.value
        if (s.isSaving || s.finished) return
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

        _uiState.value = s.copy(isSaving = true, error = null)
        viewModelScope.launch {
            try {
                val rootCategoryId = if (s.type == TransactionType.TRANSFER) {
                    null
                } else {
                    CategorySelection.merchantRootId(activeCategoriesOf(s), s.categoryId)
                }

                // 先在不改写商家库前验证基础字段（账户、分类、转账目标账户等），避免失败时残留新建商家。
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

                // 以保存时的校准记录为准：界面上的可能还没查完。
                val sameDay = s.sameDayCalibration.copy(
                    checkpoints = container.balanceCheckpointRepository.checkpointTimesOnDay(s.involvedAccountIds, s.time),
                )
                val billTime = sameDay.resolve(s.time, s.isTimeKnown)

                // 若早于账户起始日期且尚未获得用户确认，先弹确认框，不提前建商家。
                val startingLater = s.accounts.filter {
                    it.id in s.involvedAccountIds && it.initialBalanceTime > billTime
                }
                if (!moveAccountStart) {
                    // 用户说这笔在校准之前：即使只是同一天内提前初始时间，也先说明再保存。
                    val toConfirm = if (sameDay.isVisible && sameDay.choice == true) startingLater
                        else AddTransactionViewModel.startingOnLaterDay(startingLater, billTime)
                    if (toConfirm.isNotEmpty()) {
                        askToMoveAccountStart(toConfirm, billTime)
                        return@launch
                    }
                }

                val effectiveMoveStart = moveAccountStart || startingLater.isNotEmpty()

                val resolvedMerchantId = if (s.type == TransactionType.TRANSFER) {
                    null
                } else {
                    container.sensingCoordinator.resolveMerchantForConfirm(
                        ledgerId = ledgerId,
                        selectedMerchantId = if (s.blindMode) null else s.merchantId,
                        merchantText = s.merchantText.trim().takeIf { it.isNotEmpty() },
                        rootCategoryId = rootCategoryId,
                    )
                }

                val draft = TransactionDraft(
                    ledgerId = ledgerId,
                    type = s.type,
                    amount = amount,
                    currency = s.baseCurrency,
                    accountId = accountId,
                    targetAccountId = if (s.type == TransactionType.TRANSFER) s.targetAccountId else null,
                    categoryId = if (s.type == TransactionType.TRANSFER) null else s.categoryId,
                    merchantId = resolvedMerchantId,
                    note = s.note,
                    transactionTime = billTime,
                    tagIds = s.selectedTagIds.toList(),
                )

                val result = container.transactionRepository.add(draft, moveAccountStart = effectiveMoveStart)
                result.onSuccess {
                    container.sensingCoordinator.completePendingConfirmation(
                        payment = payment,
                        confirmedLedgerId = draft.ledgerId,
                        confirmedCurrency = draft.currency,
                        confirmedAccountId = draft.accountId,
                        confirmedMerchantId = resolvedMerchantId,
                        rawMerchantSample = payment.rawMerchant ?: s.merchantText.trim().takeIf { it.isNotEmpty() },
                    )
                    _uiState.value = _uiState.value.copy(isSaving = false, finished = true, error = null)
                }.onFailure { e ->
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
                            error = e.toUiText(R.string.add_error_save_failed),
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    error = e.toUiText(R.string.add_error_save_failed),
                )
            }
        }
    }

    private suspend fun askToMoveAccountStart(accounts: List<Account>, billTime: Long) {
        val keepsBalance = container.accountRepository.areCalibratedAfter(accounts.map { it.id }, billTime)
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
        viewModelScope.launch {
            runCatching { container.merchantRepository.getByCategory(ledgerId, rootId) }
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

    private fun activeCategoriesOf(state: QuickAddUiState): List<Category> = when (state.type) {
        TransactionType.EXPENSE -> state.expenseCategories
        TransactionType.INCOME -> state.incomeCategories
        TransactionType.TRANSFER -> emptyList()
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

    private fun buildSyntheticEvent(
        payment: PendingPayment,
        type: TransactionType,
        currency: String,
    ): ParsedPaymentEvent {
        val cleaned = payment.rawMerchant?.let { MerchantNameNormalizer.clean(it) }
        val patternKey = payment.rawMerchant?.let { MerchantNameNormalizer.patternKey(it) }
        val cardLast4 = payment.channelKey
            .takeIf { it.startsWith("bank_card_") }
            ?.removePrefix("bank_card_")
            ?.takeIf { it.isNotBlank() }
        return ParsedPaymentEvent(
            amount = payment.amount.coerceAtLeast(1L),
            type = type,
            currency = currency,
            channelKey = payment.channelKey,
            cardLast4 = cardLast4,
            rawMerchant = payment.rawMerchant,
            cleanedMerchant = cleaned,
            patternKey = patternKey,
            isRefund = payment.isRefund,
            occurredAt = payment.occurredAt,
            postTime = payment.occurredAt,
            dedupFingerprint = payment.dedupFingerprint.ifBlank { payment.id },
            sourceCategory = RecentPaymentCandidate.inferSourceCategory(payment.channelKey),
        )
    }

    companion object {
        private val START_TIME_ERRORS = setOf(
            R.string.err_time_before_account_start,
            R.string.err_time_before_target_start,
        )
    }
}
