package io.github.twc528491.betterledger.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.BudgetRepository
import io.github.twc528491.betterledger.data.repository.CategoryRepository
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.repository.MerchantRepository
import io.github.twc528491.betterledger.data.repository.TransactionRepository
import io.github.twc528491.betterledger.domain.calc.DailyExpenseCalculator
import io.github.twc528491.betterledger.domain.calc.RecentDays
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.common.TransactionNames
import io.github.twc528491.betterledger.ui.home.HomeChartData
import io.github.twc528491.betterledger.ui.home.IncomeDay
import io.github.twc528491.betterledger.util.CurrentDate
import io.github.twc528491.betterledger.util.TimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/** 首页最近账单中的一天。 */
data class RecentDay(val date: LocalDate, val transactions: List<Transaction>) {
    val expense: Long = transactions.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
}

data class HomeUiState(
    val ledgerName: String = "",
    val baseCurrency: String = "CNY",
    val today: LocalDate = LocalDate.now(),
    val income: Long = 0L,
    val expense: Long = 0L,
    /** 本月与上月的累计支出、收入到账日与总预算；加载完成前为 null。 */
    val chart: HomeChartData? = null,
    val recent: List<RecentDay> = emptyList(),
    val names: TransactionNames = TransactionNames(),
    val loading: Boolean = true,
) {
    val month: YearMonth get() = YearMonth.from(today)
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val ledgerRepository: LedgerRepository,
    private val transactionRepository: TransactionRepository,
    budgetRepository: BudgetRepository,
    categoryRepository: CategoryRepository,
    merchantRepository: MerchantRepository,
    accountRepository: AccountRepository,
) : ViewModel() {

    fun switchLedger(id: String) {
        viewModelScope.launch { ledgerRepository.setCurrentLedger(id) }
    }

    fun delete(id: String, onDone: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch { onDone(transactionRepository.softDelete(id)) }
    }

    /** 首页始终显示本月，跨天、跨月后自动更新。 */
    val uiState: StateFlow<HomeUiState> = combine(ledgerRepository.currentLedger, CurrentDate.observe(), ::Pair)
        .flatMapLatest { (ledger, today) ->
            if (ledger == null) return@flatMapLatest flowOf(HomeUiState(today = today, loading = false))
            val month = YearMonth.from(today)
            combine(
                combine(
                    transactionRepository.observeMonth(ledger.id, month),
                    transactionRepository.observeMonth(ledger.id, month.minusMonths(1)),
                    transactionRepository.observeRecent(ledger.id, RecentDays.FETCH_LIMIT),
                    ::Triple,
                ),
                budgetRepository.observeByMonth(ledger.id, month.toString()),
                combine(
                    categoryRepository.observeByLedger(ledger.id),
                    merchantRepository.observeByLedger(ledger.id),
                    // 账户全局共享：名称查表用全部账户。
                    accountRepository.observeAll(),
                ) { categories, merchants, accounts -> TransactionNames.of(categories, merchants, accounts) },
            ) { (monthTx, previousTx, recent), budgets, names ->
                val comparison = DailyExpenseCalculator.compareWithPrevious(
                    (monthTx + previousTx).map { DailyExpenseCalculator.TxInput(it.type, it.amount, it.transactionTime) },
                    month,
                    today,
                )
                val incomes = monthTx.filter { it.type == TransactionType.INCOME }
                    .groupBy { TimeUtils.localDateOf(it.transactionTime).dayOfMonth }
                    .map { (day, list) -> IncomeDay(day, list.sumOf { it.amount }) }
                    .sortedBy { it.day }
                HomeUiState(
                    ledgerName = ledger.name,
                    baseCurrency = ledger.baseCurrency,
                    today = today,
                    income = incomes.sumOf { it.amount },
                    expense = comparison.total,
                    chart = HomeChartData(
                        comparison = comparison,
                        budget = budgets.firstOrNull { it.categoryId == null }?.amount?.takeIf { it > 0L },
                        incomes = incomes,
                    ),
                    recent = RecentDays.select(recent) { TimeUtils.localDateOf(it.transactionTime) }
                        .map { (date, list) -> RecentDay(date, list) },
                    names = names,
                    loading = false,
                )
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())
}
