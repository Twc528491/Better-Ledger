package io.github.twc528491.betterledger.ui.transaction

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.sensing.MerchantNameNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PendingPaymentListItem(
    val payment: PendingPayment,
    /** 只有一个账本时为 null。 */
    val ledgerName: String?,
    val category: Category?,
    val accountName: String?,
    val targetAccountName: String?,
    val merchantDisplay: String?,
)

data class PendingPaymentsUiState(
    val loading: Boolean = true,
    val items: List<PendingPaymentListItem> = emptyList(),
)

class PendingPaymentsViewModel(private val container: AppContainer) : ViewModel() {

    val uiState: StateFlow<PendingPaymentsUiState> = combine(
        container.pendingPaymentRepository.observePending(),
        container.ledgerRepository.ledgers,
        container.accountRepository.observeAll(),
        container.categoryRepository.observeAll(),
    ) { pending, ledgers, accounts, categories ->
        val ledgerNames = ledgers.associate { it.id to it.name }.takeIf { it.size > 1 }.orEmpty()
        // 与付款面板一致：预选的分类已删除、账户已归档时，当作没有预选。
        val accountNames = accounts.filterNot { it.isArchived }.associate { it.id to it.name }
        val active = categories.filterNot { it.isArchived }.associateBy { it.id }
        val categoriesById = active.filterValues { it.parentId == null || it.parentId in active }
        PendingPaymentsUiState(
            loading = false,
            items = pending.map { payment ->
                PendingPaymentListItem(
                    payment = payment,
                    ledgerName = ledgerNames[payment.ledgerId],
                    category = categoriesById[payment.predictedCategoryId],
                    accountName = accountNames[payment.predictedAccountId],
                    targetAccountName = accountNames[payment.predictedTargetAccountId],
                    merchantDisplay = payment.rawMerchant?.let {
                        MerchantNameNormalizer.clean(it) ?: it.trim().takeIf(String::isNotEmpty)
                    },
                )
            },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PendingPaymentsUiState())

    init {
        viewModelScope.launch { runCatching { container.sensingCoordinator.cleanupExpiredProcessed() } }
    }
}
