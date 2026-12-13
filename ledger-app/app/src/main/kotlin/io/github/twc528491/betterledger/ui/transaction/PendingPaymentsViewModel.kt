package io.github.twc528491.betterledger.ui.transaction

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.twc528491.betterledger.data.AppContainer
import io.github.twc528491.betterledger.data.repository.toDomain
import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.sensing.MerchantNameNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class PendingPaymentListItem(
    val payment: PendingPayment,
    val ledgerName: String?,
    val categoryLabel: String?,
    val accountName: String?,
    val targetAccountName: String?,
    val merchantDisplay: String?,
)

data class PendingPaymentsUiState(
    val loading: Boolean = true,
    val items: List<PendingPaymentListItem> = emptyList(),
)

class PendingPaymentsViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PendingPaymentsUiState())
    val uiState: StateFlow<PendingPaymentsUiState> = _uiState

    init {
        viewModelScope.launch {
            runCatching { container.sensingCoordinator.cleanupExpiredProcessed() }
        }
        viewModelScope.launch {
            container.pendingPaymentRepository.observePending().collectLatest { pendingList ->
                val ledgersById = container.database.ledgerDao().getAll().associate { it.id to it.name }
                val accountsById = container.database.accountDao().getAll().associate { it.id to it.name }
                val categoriesByLedger = pendingList
                    .map { it.ledgerId }
                    .distinct()
                    .associateWith { ledgerId ->
                        container.database.categoryDao().getByLedger(ledgerId).map { it.toDomain() }
                    }

                val items = pendingList.map { payment ->
                    val ledgerCategories = categoriesByLedger[payment.ledgerId].orEmpty()
                    val categoryLabel = CategorySelection.label(ledgerCategories, payment.predictedCategoryId)
                    val cleanedMerchant = payment.rawMerchant?.let {
                        MerchantNameNormalizer.clean(it) ?: it.trim().takeIf(String::isNotEmpty)
                    }
                    PendingPaymentListItem(
                        payment = payment,
                        ledgerName = ledgersById[payment.ledgerId],
                        categoryLabel = categoryLabel,
                        accountName = payment.predictedAccountId?.let { accountsById[it] },
                        targetAccountName = payment.predictedTargetAccountId?.let { accountsById[it] },
                        merchantDisplay = cleanedMerchant,
                    )
                }
                _uiState.value = PendingPaymentsUiState(loading = false, items = items)
            }
        }
    }

    fun dismissSingle(paymentId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            container.sensingCoordinator.handleDismissAction(paymentId)
            onDone()
        }
    }

    fun reopen(paymentId: String) {
        viewModelScope.launch {
            container.sensingCoordinator.reopenPending(paymentId)
        }
    }

    fun dismissBatch(paymentIds: List<String>, onDone: (Int) -> Unit = {}) {
        if (paymentIds.isEmpty()) return
        viewModelScope.launch {
            val count = container.sensingCoordinator.dismissBatch(paymentIds).getOrDefault(0)
            onDone(count)
        }
    }

    fun cleanupExpired(onDone: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val cleaned = runCatching { container.sensingCoordinator.cleanupExpiredProcessed() }.getOrDefault(0)
            onDone(cleaned)
        }
    }
}
