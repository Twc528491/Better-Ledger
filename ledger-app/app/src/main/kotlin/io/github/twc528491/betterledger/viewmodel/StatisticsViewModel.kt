package io.github.twc528491.betterledger.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.BudgetRepository
import io.github.twc528491.betterledger.data.repository.CategoryRepository
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.repository.MerchantRepository
import io.github.twc528491.betterledger.data.repository.TransactionRepository
import io.github.twc528491.betterledger.domain.calc.BudgetCalculator
import io.github.twc528491.betterledger.domain.calc.CategoryBreakdownCalculator
import io.github.twc528491.betterledger.domain.calc.DailyExpenseCalculator
import io.github.twc528491.betterledger.domain.calc.DailyExpenseComparison
import io.github.twc528491.betterledger.domain.calc.MonthlyCategoryCalculator
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.common.TransactionNames
import io.github.twc528491.betterledger.util.CurrentDate
import io.github.twc528491.betterledger.util.TimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

/** 一级分类支出：金额含其下全部子分类；[children] 为空时只有直接记入一级分类的支出。 */
data class CategoryGroupStat(
    val category: Category,
    val amount: Long,
    val count: Int,
    val children: List<CategorySubStat>,
    /** 该分类的预算；没有设置时为 null。 */
    val budget: Long?,
) {
    /** 预算用到八成以上才提示，免得每行都有一句。 */
    val showsBudget: Boolean
        get() = budget != null && (BudgetCalculator.progressPermille(budget, amount) ?: 0) >= 800
}

/** 一级分类展开后的子项；[isDirect] 为直接记入一级分类本身的部分。 */
data class CategorySubStat(val category: Category, val amount: Long, val isDirect: Boolean)

data class StatisticsUiState(
    val baseCurrency: String = "CNY",
    val month: YearMonth = YearMonth.now(),
    val today: LocalDate = LocalDate.now(),
    val loading: Boolean = true,
    val expense: Long = 0L,
    val expenseCount: Int = 0,
    /** 按一级分类汇总，金额降序。 */
    val expenseGroups: List<CategoryGroupStat> = emptyList(),
    /** 没有分类、或分类已不存在的支出。 */
    val uncategorized: Long = 0L,
    val uncategorizedCount: Int = 0,
    /** 截至所选月份、按月升序的收支与一级分类支出；第一个月只用于和下一个月比较，不显示。 */
    val trendWhole: List<MonthlyCategoryCalculator.Month> = emptyList(),
    /** 每个月都只算到今天这一天；所选月份不是本月时为 null，没有“同期”。 */
    val trendSamePeriod: List<MonthlyCategoryCalculator.Month>? = null,
    val daily: DailyExpenseComparison? = null,
    val transactionsByDay: Map<Int, List<Transaction>> = emptyMap(),
    val names: TransactionNames = TransactionNames(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class StatisticsViewModel(
    ledgerRepository: LedgerRepository,
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val budgetRepository: BudgetRepository,
    private val merchantRepository: MerchantRepository,
    private val accountRepository: AccountRepository,
) : ViewModel() {

    private val monthSelection = MonthSelection()
    private val today = CurrentDate.observe()

    val uiState: StateFlow<StatisticsUiState> = combine(
        ledgerRepository.currentLedger,
        monthSelection.observe(today),
        today,
        ::Triple,
    ).distinctUntilChanged()
        .flatMapLatest { (ledger, month, today) ->
            if (ledger == null) return@flatMapLatest flowOf(StatisticsUiState(month = month, today = today, loading = false))
            combine(
                transactionRepository.observeByLedger(ledger.id),
                categoryRepository.observeByLedger(ledger.id),
                budgetRepository.observeByMonth(ledger.id, month.toString()),
                combine(merchantRepository.observeByLedger(ledger.id), accountRepository.observeAll(), ::Pair),
            ) { all, categories, budgets, (merchants, accounts) ->
                // 三个标签的数据都从已经加载的全量账单得出，不另外查询。
                val start = TimeUtils.monthStartMs(month)
                val end = TimeUtils.monthEndMs(month)
                val monthTx = all.filter { it.transactionTime in start until end }
                val byId = categories.associateBy { it.id }
                val parentOf = categories.associate { it.id to it.parentId }
                val expenses = monthTx.filter { it.type == TransactionType.EXPENSE }
                val (known, unknown) = expenses.partition { it.categoryId in byId }
                val countByRoot = known.groupingBy { CategoryBreakdownCalculator.rootOf(parentOf, it.categoryId!!) }.eachCount()
                val budgetOf = budgets.filter { it.categoryId != null }.associate { it.categoryId to it.amount }
                val amounts = known.groupBy { it.categoryId!! }.mapValues { (_, list) -> list.sumOf { it.amount } }
                val groups = CategoryBreakdownCalculator.group(parentOf, amounts).map { group ->
                    CategoryGroupStat(
                        category = byId.getValue(group.rootId),
                        amount = group.amount,
                        count = countByRoot[group.rootId] ?: 0,
                        children = group.parts.map { CategorySubStat(byId.getValue(it.categoryId), it.amount, it.isDirect) },
                        budget = budgetOf[group.rootId]?.takeIf { it > 0L },
                    )
                }
                val inputs = all.map { MonthlyCategoryCalculator.TxInput(it.type, it.amount, it.transactionTime, it.categoryId) }
                fun trend(throughDay: Int?) =
                    MonthlyCategoryCalculator.compute(inputs, parentOf, month, TREND_MONTHS + 1, throughDay)
                StatisticsUiState(
                    baseCurrency = ledger.baseCurrency,
                    month = month,
                    today = today,
                    loading = false,
                    expense = expenses.sumOf { it.amount },
                    expenseCount = expenses.size,
                    expenseGroups = groups,
                    uncategorized = unknown.sumOf { it.amount },
                    uncategorizedCount = unknown.size,
                    trendWhole = trend(null),
                    trendSamePeriod = if (month == YearMonth.from(today)) trend(today.dayOfMonth) else null,
                    daily = DailyExpenseCalculator.compareWithPrevious(
                        monthTx.map { DailyExpenseCalculator.TxInput(it.type, it.amount, it.transactionTime) }, month, today,
                    ),
                    transactionsByDay = monthTx.groupBy { TimeUtils.localDateOf(it.transactionTime).dayOfMonth },
                    names = TransactionNames.of(categories, merchants, accounts),
                )
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatisticsUiState())

    fun previousMonth() = monthSelection.shift(-1)

    fun nextMonth() = monthSelection.shift(1)

    fun setMonth(ym: YearMonth) = monthSelection.select(ym)

    companion object {
        /** 趋势图最多能看到的月数。 */
        const val TREND_MONTHS = 12
    }
}
