package io.github.twc528491.betterledger.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.BalanceCheckpointRepository
import io.github.twc528491.betterledger.data.repository.CalibrationRequest
import io.github.twc528491.betterledger.data.repository.InterestDestination
import io.github.twc528491.betterledger.data.repository.InterestTarget
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.ui.account.BalanceInput
import io.github.twc528491.betterledger.util.TimeUtils
import io.github.twc528491.betterledger.util.UiText
import io.github.twc528491.betterledger.util.toUiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

internal data class CalibrationRow(
    val account: Account,
    val bookBalance: Long,
    val input: BalanceInput,
    /** 生息账户多出来的部分是否记为利息；默认是。 */
    val asInterest: Boolean = true,
    /** 利息可以记到哪里；没有同币种账本时为 null，只能校准余额。 */
    val destination: InterestDestination? = null,
    val isCurrentLedger: Boolean = true,
    val interestCategoryId: String? = null,
) {
    val difference: Long? get() = input.minor?.let { it - bookBalance }
    val canBeInterest: Boolean get() = account.isInterestBearing && destination != null && (difference ?: 0L) > 0
    val recordsInterest: Boolean get() = canBeInterest && asInterest
}

internal data class CalibrationListUiState(
    val isLoaded: Boolean = false,
    val rows: List<CalibrationRow> = emptyList(),
    val isSaving: Boolean = false,
    val saved: Boolean = false,
    val error: UiText? = null,
) {
    /** 填过任何内容（包括还没填完整的）：离开前先问。 */
    val hasInput: Boolean get() = rows.any { !it.input.isBlank }

    val filledCount: Int get() = rows.count { it.difference != null }

    /** 要记利息、但账本里没有“利息”分类的第一行：先让用户选分类。 */
    val missingCategory: CalibrationRow? get() = rows.firstOrNull { it.recordsInterest && it.interestCategoryId == null }
}

/** 逐个校准：所有未归档账户排在一页，填了实际余额的一次性校准，没填的不动。 */
internal class CalibrationListViewModel(
    private val accountRepository: AccountRepository,
    private val ledgerRepository: LedgerRepository,
    private val repository: BalanceCheckpointRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CalibrationListUiState())
    val uiState: StateFlow<CalibrationListUiState> = _uiState

    init {
        viewModelScope.launch {
            combine(accountRepository.observeWithBalances(), ledgerRepository.currentLedger, ::Pair)
                .collect { (accounts, ledger) ->
                    val active = accounts.filter { !it.account.isArchived }
                    val destinations = active.map { it.account.currency }.distinct()
                        .associateWith { repository.interestDestination(it, ledger?.id) }
                    val books = active.associate { it.account.id to (repository.bookBalance(it.account.id) ?: it.balance) }
                    // 已填的内容按账户保留：账面余额或账户资料变化时不清空。
                    val previous = _uiState.value.rows.associateBy { it.account.id }
                    val rows = active.map { item ->
                        val book = books.getValue(item.account.id)
                        val destination = destinations[item.account.currency]
                        val old = previous[item.account.id]
                        val keptCategory = old?.interestCategoryId
                            ?.takeIf { id -> destination?.categories?.any { it.id == id } == true }
                        CalibrationRow(
                            account = item.account,
                            bookBalance = book,
                            input = old?.input ?: BalanceInput.startingFrom(book),
                            asInterest = old?.asInterest ?: true,
                            destination = destination,
                            isCurrentLedger = destination?.ledger?.id == ledger?.id,
                            interestCategoryId = keptCategory ?: destination?.defaultCategoryId,
                        )
                    }
                    _uiState.value = _uiState.value.copy(isLoaded = true, rows = rows)
                }
        }
    }

    private fun updateRow(accountId: String, change: (CalibrationRow) -> CalibrationRow) {
        val s = _uiState.value
        _uiState.value = s.copy(rows = s.rows.map { if (it.account.id == accountId) change(it) else it }, error = null)
    }

    fun setInput(accountId: String, input: BalanceInput) = updateRow(accountId) { it.copy(input = input) }

    fun setAsInterest(accountId: String, value: Boolean) = updateRow(accountId) { it.copy(asInterest = value) }

    /** 利息分类按币种（即账本）统一选择。 */
    fun setInterestCategory(currency: String, categoryId: String) {
        val s = _uiState.value
        _uiState.value = s.copy(
            rows = s.rows.map { if (it.account.currency == currency) it.copy(interestCategoryId = categoryId) else it },
        )
    }

    fun save() {
        val s = _uiState.value
        if (s.isSaving || s.saved || s.missingCategory != null) return
        val now = TimeUtils.now()
        val requests = s.rows.mapNotNull { row ->
            val balance = row.input.minor ?: return@mapNotNull null
            val interest = row.interestCategoryId?.takeIf { row.recordsInterest }
                ?.let { id -> row.destination?.let { InterestTarget(it.ledger.id, id) } }
            CalibrationRequest(row.account.id, balance, interest, now)
        }
        if (requests.isEmpty()) return
        _uiState.value = s.copy(isSaving = true, error = null)
        viewModelScope.launch {
            repository.calibrateAll(requests)
                .onSuccess { _uiState.value = _uiState.value.copy(isSaving = false, saved = true) }
                .onFailure {
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        error = it.toUiText(R.string.account_calibrate_failed),
                    )
                }
        }
    }
}
