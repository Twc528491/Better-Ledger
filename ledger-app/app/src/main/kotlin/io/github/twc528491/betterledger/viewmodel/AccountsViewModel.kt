package io.github.twc528491.betterledger.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.domain.calc.NetWorthHistory
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.AccountWithBalance
import io.github.twc528491.betterledger.util.CurrentDate
import io.github.twc528491.betterledger.util.TimeUtils
import java.time.YearMonth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AccountsUiState(
    /** 净资产的计价币种：当前账本的本位币。 */
    val currency: String = "CNY",
    val netWorth: Long = 0L,
    val assets: List<AccountWithBalance> = emptyList(),
    val liabilities: List<AccountWithBalance> = emptyList(),
    /** 未归档的其他币种账户：V1 不做汇率，单独列出，不计入净资产。 */
    val otherCurrencies: List<AccountWithBalance> = emptyList(),
    /** 已归档账户（不计入资产 / 负债分组，可进入详情恢复或彻底删除）。 */
    val archived: List<AccountWithBalance> = emptyList(),
    /** 近六个月净资产，最后一个点等于 [netWorth]；还没有账户时为空。 */
    val history: List<NetWorthHistory.Point> = emptyList(),
) {
    val hasActiveAccounts: Boolean
        get() = assets.isNotEmpty() || liabilities.isNotEmpty() || otherCurrencies.isNotEmpty()
}

/** 资产页：账户全局共享，展示全部账户（全局净资产），余额汇总全部账本的账单。 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountsViewModel(
    private val ledgerRepository: LedgerRepository,
    private val accountRepository: AccountRepository,
) : ViewModel() {

    private val month = CurrentDate.observe().map { YearMonth.from(it) }.distinctUntilChanged()

    val uiState: StateFlow<AccountsUiState> = month.flatMapLatest { month ->
        combine(
            accountRepository.observeWithBalances(),
            accountRepository.observeMonthEndBalances(month),
            ledgerRepository.currentLedger,
        ) { accounts, monthEnds, ledger ->
            val currency = ledger?.baseCurrency ?: "CNY"
            val active = accounts.filter { !it.account.isArchived }
            val primary = active.filter { it.account.currency == currency }
            val netWorth = primary.sumOf { it.balance }
            // 资产 / 负债按余额正负分组：balance >= 0 为资产，balance < 0 为负债。
            AccountsUiState(
                currency = currency,
                netWorth = netWorth,
                assets = primary.filter { it.balance >= 0 },
                liabilities = primary.filter { it.balance < 0 },
                otherCurrencies = active.filter { it.account.currency != currency },
                archived = accounts.filter { it.account.isArchived },
                history = NetWorthHistory.build(
                    accounts = accounts.map {
                        NetWorthHistory.AccountInfo(
                            it.account.id, it.account.currency, it.account.isArchived,
                            YearMonth.from(TimeUtils.localDateOf(it.account.initialBalanceTime)),
                        )
                    },
                    balances = monthEnds,
                    currency = currency,
                    netWorth = netWorth,
                    current = month,
                ),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountsUiState())

    private var isAdding = false

    fun addAccount(
        name: String,
        type: AccountType,
        initialBalanceMinor: Long,
        onDone: (Result<Unit>) -> Unit,
    ) {
        if (isAdding) return
        isAdding = true
        viewModelScope.launch {
            try {
                val ledger = ledgerRepository.currentLedger.first() ?: return@launch
                // 新账户币种取当前账本本位币；创建后所有同币种账本均可使用。
                val result = accountRepository.addAccount(
                    name = name,
                    type = type,
                    currency = ledger.baseCurrency,
                    initialBalance = initialBalanceMinor,
                    initialBalanceTime = TimeUtils.now(),
                )
                onDone(result.map { Unit })
            } finally {
                isAdding = false
            }
        }
    }

    fun toggleArchive(id: String, archived: Boolean, onDone: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            onDone(accountRepository.setArchived(id, archived))
        }
    }
}
