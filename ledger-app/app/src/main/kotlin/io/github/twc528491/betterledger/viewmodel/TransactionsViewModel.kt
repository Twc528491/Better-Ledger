package io.github.twc528491.betterledger.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.twc528491.betterledger.data.local.dao.TransactionTagDao
import io.github.twc528491.betterledger.data.repository.AccountRepository
import io.github.twc528491.betterledger.data.repository.CategoryRepository
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.repository.MerchantRepository
import io.github.twc528491.betterledger.data.repository.TagRepository
import io.github.twc528491.betterledger.data.repository.TransactionRepository
import io.github.twc528491.betterledger.domain.calc.TransactionFilter
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.Ledger
import io.github.twc528491.betterledger.domain.model.Tag
import io.github.twc528491.betterledger.domain.model.Transaction
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.common.TransactionNames
import io.github.twc528491.betterledger.util.CurrentDate
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TransactionsUiState(
    val baseCurrency: String = "CNY",
    val selectedMonth: YearMonth = YearMonth.now(),
    /** 用于“今天 / 昨天”与是否显示年份；跨天后随状态更新。 */
    val today: LocalDate = LocalDate.now(),
    /** 当前生效的筛选条件与搜索词；有搜索词时 [transactions] 覆盖全部月份。 */
    val filter: TransactionFilter = TransactionFilter(),
    val transactions: List<Transaction> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val tags: List<Tag> = emptyList(),
    val names: TransactionNames = TransactionNames(),
    /** 月份条：从最早有账单的月份（至少近六个月）到本月或最晚有账单的月份；当前所选月份总在其中。 */
    val months: List<YearMonth> = emptyList(),
    /** 当前范围（所选月份，搜索时为全部月份）内账单用到的分类与账户，筛选面板据此优先显示。 */
    val usedCategoryIds: Set<String> = emptySet(),
    val usedAccountIds: Set<String> = emptySet(),
    /** 列表中账单的合计：有筛选或搜索时只计符合条件的账单。 */
    val expenseTotal: Long = 0L,
    val incomeTotal: Long = 0L,
)

@OptIn(ExperimentalCoroutinesApi::class)
class TransactionsViewModel(
    private val ledgerRepository: LedgerRepository,
    private val transactionRepository: TransactionRepository,
    private val accountRepository: AccountRepository,
    private val categoryRepository: CategoryRepository,
    private val tagRepository: TagRepository,
    private val merchantRepository: MerchantRepository,
    private val transactionTagDao: TransactionTagDao,
) : ViewModel() {

    private val monthSelection = MonthSelection()
    private val filter = MutableStateFlow(TransactionFilter())

    /** 决定从数据库读取哪些账单；筛选条件变化只在内存中重新过滤，不重新查询。 */
    private data class Scope(
        val ledger: Ledger?,
        val month: YearMonth,
        val today: LocalDate,
        val allMonths: Boolean,
    )

    private val scope = CurrentDate.observe().let { today ->
        combine(
            ledgerRepository.currentLedger,
            monthSelection.observe(today),
            today,
            filter.map { it.isSearching }.distinctUntilChanged(),
            ::Scope,
        ).distinctUntilChanged()
    }

    val uiState: StateFlow<TransactionsUiState> = scope
        .flatMapLatest { scope ->
            val ledger = scope.ledger
                ?: return@flatMapLatest flowOf(TransactionsUiState(selectedMonth = scope.month, today = scope.today))
            combine(
                combine(
                    if (scope.allMonths) transactionRepository.observeByLedger(ledger.id)
                    else transactionRepository.observeMonth(ledger.id, scope.month),
                    // 账户全局共享：本账本可用（同币种，含已归档）的账户用于筛选与名称显示。
                    accountRepository.observeByCurrency(ledger.baseCurrency),
                    categoryRepository.observeByLedger(ledger.id),
                ) { txList, accounts, categories -> Triple(txList, accounts, categories) },
                combine(
                    tagRepository.observeByLedger(ledger.id),
                    merchantRepository.observeByLedger(ledger.id),
                    transactionTagDao.observeByLedger(ledger.id),
                    ::Triple,
                ),
                transactionRepository.observeMonthRange(ledger.id),
                // 搜索范围切换时 scope 会随后更新，跳过与当前范围不符的中间状态。
                filter.filter { it.isSearching == scope.allMonths },
            ) { (txList, accounts, categories), (tags, merchants, tagLinks), monthRange, requested ->
                val active = requested.retainExisting(
                    categoryIds = categories.mapTo(HashSet()) { it.id },
                    accountIds = accounts.mapTo(HashSet()) { it.id },
                    tagIds = tags.mapTo(HashSet()) { it.id },
                )
                val lookup = TransactionFilter.Lookup(
                    parentOf = categories.associate { it.id to it.parentId },
                    categoryNames = categories.associate { it.id to it.name },
                    merchantNames = merchants.associate { it.id to it.name },
                    tagIdsOf = tagLinks.groupBy({ it.transactionId }, { it.tagId }),
                )
                val visible = if (active.isActive) txList.filter { active.matches(it, lookup) } else txList
                var expense = 0L
                var income = 0L
                visible.forEach {
                    when (it.type) {
                        TransactionType.INCOME -> income += it.amount
                        TransactionType.EXPENSE -> expense += it.amount
                        TransactionType.TRANSFER -> Unit
                    }
                }
                TransactionsUiState(
                    baseCurrency = ledger.baseCurrency,
                    selectedMonth = scope.month,
                    today = scope.today,
                    filter = active,
                    transactions = visible,
                    accounts = accounts,
                    categories = categories,
                    tags = tags,
                    names = TransactionNames.of(
                        categories, merchants, accounts,
                        tags = tags.associate { it.id to it.name }.let { nameOf ->
                            lookup.tagIdsOf.mapValues { (_, ids) -> ids.mapNotNull { nameOf[it] } }
                        },
                    ),
                    months = monthStrip(monthRange, scope.month, YearMonth.from(scope.today)),
                    usedCategoryIds = txList.mapNotNullTo(HashSet()) { it.categoryId },
                    usedAccountIds = txList.flatMapTo(HashSet()) { listOfNotNull(it.accountId, it.targetAccountId) },
                    expenseTotal = expense,
                    incomeTotal = income,
                )
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransactionsUiState())

    fun setMonth(ym: YearMonth) = monthSelection.select(ym)

    fun setQuery(query: String) = filter.update { it.copy(query = query) }

    fun setType(type: TransactionType?) = filter.update { it.withType(type, uiState.value.categories) }

    fun setCategory(id: String?) = filter.update { it.copy(categoryId = id) }

    fun setAccount(id: String?) = filter.update { it.copy(accountId = id) }

    fun setTag(id: String?) = filter.update { it.copy(tagId = id) }

    /** 清除筛选面板中的条件，保留搜索词。 */
    fun clearConditions() = filter.update { it.withoutConditions() }

    /** 换到月份条上相邻的月份；已经在两端时不动。 */
    fun stepMonth(step: Int) {
        val state = uiState.value
        state.months.getOrNull(state.months.indexOf(state.selectedMonth) + step)?.let(::setMonth)
    }

    /** 多选批量删除：单个事务内全部软删除进回收站，回调实际删除笔数。 */
    fun deleteAll(ids: List<String>, onDone: (Result<Int>) -> Unit = {}) {
        if (ids.isEmpty()) return
        viewModelScope.launch { onDone(transactionRepository.softDeleteAll(ids)) }
    }

    /** 撤销批量删除。 */
    fun restoreAll(ids: List<String>, onDone: (Result<Int>) -> Unit = {}) {
        if (ids.isEmpty()) return
        viewModelScope.launch { onDone(transactionRepository.restoreAll(ids)) }
    }
}

private const val MIN_STRIP_MONTHS = 6L

/** 月份条的范围，见 [TransactionsUiState.months]。 */
internal fun monthStrip(recorded: ClosedRange<YearMonth>?, selected: YearMonth, current: YearMonth): List<YearMonth> {
    val first = listOfNotNull(recorded?.start, selected, current.minusMonths(MIN_STRIP_MONTHS - 1)).min()
    val last = listOfNotNull(recorded?.endInclusive, selected, current).max()
    return generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= last }.toList()
}
