package io.github.twc528491.betterledger.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.twc528491.betterledger.data.repository.BudgetRepository
import io.github.twc528491.betterledger.data.repository.CategoryRepository
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.data.settings.UiStyle
import io.github.twc528491.betterledger.domain.calc.BudgetCarryOver
import io.github.twc528491.betterledger.domain.calc.CategoryTree
import io.github.twc528491.betterledger.domain.model.Budget
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.util.CurrentDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorPalette: ColorPalette = ColorPalette.DEFAULT,
    val uiStyle: UiStyle = UiStyle.DEFAULT,
    val securityLockEnabled: Boolean = false,
    val currentLedgerName: String = "",
)

class SettingsViewModel(
    private val ledgerRepository: LedgerRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = combine(
        combine(settings.themeMode, settings.colorPalette, settings.uiStyle, ::Triple),
        settings.securityLockEnabled,
        ledgerRepository.currentLedger,
    ) { (theme, palette, style), lock, current ->
        SettingsUiState(
            themeMode = theme,
            colorPalette = palette,
            uiStyle = style,
            securityLockEnabled = lock,
            currentLedgerName = current?.name ?: "",
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settings.setThemeMode(mode) }
    }

    fun setColorPalette(palette: ColorPalette) {
        viewModelScope.launch { settings.setColorPalette(palette) }
    }

    fun setUiStyle(style: UiStyle) {
        viewModelScope.launch { settings.setUiStyle(style) }
    }

    fun setSecurityLockEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setSecurityLockEnabled(enabled) }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class CategoriesViewModel(
    ledgerRepository: LedgerRepository,
    private val categoryRepository: CategoryRepository,
) : ViewModel() {

    private val type = MutableStateFlow(CategoryType.EXPENSE)

    val uiState: StateFlow<CategoriesUiState> = combine(
        ledgerRepository.currentLedger,
        type,
    ) { ledger, t -> ledger to t }
        .flatMapLatest { (ledger, t) ->
            if (ledger == null) {
                kotlinx.coroutines.flow.flowOf(CategoriesUiState())
            } else {
                categoryRepository.observeByLedger(ledger.id)
                    .map { all ->
                        val list = all.filter { it.type == t }
                        CategoriesUiState(
                            ledgerId = ledger.id,
                            type = t,
                            categories = list,
                        )
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoriesUiState())

    fun setType(t: CategoryType) {
        type.value = t
    }
}

data class CategoriesUiState(
    /** 为 null 时还没读到数据。 */
    val ledgerId: String? = null,
    val type: CategoryType = CategoryType.EXPENSE,
    val categories: List<Category> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class BudgetsViewModel(
    private val ledgerRepository: LedgerRepository,
    private val budgetRepository: BudgetRepository,
    private val categoryRepository: CategoryRepository,
) : ViewModel() {

    private val monthSelection = MonthSelection()

    val uiState: StateFlow<BudgetsUiState> = combine(
        ledgerRepository.currentLedger,
        monthSelection.observe(CurrentDate.observe()),
    ) { ledger, month -> ledger to month.toString() }
        .flatMapLatest { (ledger, month) ->
            if (ledger == null) {
                kotlinx.coroutines.flow.flowOf(BudgetsUiState(month = month))
            } else {
                combine(
                    budgetRepository.observeByLedger(ledger.id),
                    categoryRepository.observeByLedger(ledger.id),
                ) { all, categories ->
                    val budgets = all.filter { it.month == month }
                    BudgetsUiState(
                        month = month,
                        budgets = budgets,
                        // 已归档分类只在本月仍有预算时列出，便于查看或删除。
                        categories = CategoryTree.build(
                            categories,
                            CategoryType.EXPENSE,
                            keepIds = budgets.mapNotNullTo(HashSet()) { it.categoryId },
                        ),
                        carryOver = BudgetCarryOver.sourceFor(
                            all = all,
                            month = month,
                            activeCategoryIds = categories.filter { !it.isArchived }.mapTo(HashSet()) { it.id },
                        ),
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BudgetsUiState())

    fun setBudget(categoryId: String?, amountMinor: Long, onDone: (Result<Unit>) -> Unit) {
        val s = uiState.value
        viewModelScope.launch {
            val ledger = ledgerRepository.currentLedger.first() ?: return@launch
            onDone(
                budgetRepository.setBudget(ledger.id, s.month, categoryId, amountMinor, ledger.baseCurrency)
                    .map { Unit }
            )
        }
    }

    fun deleteBudget(categoryId: String?, onDone: (Result<Unit>) -> Unit) {
        val s = uiState.value
        viewModelScope.launch {
            val ledger = ledgerRepository.currentLedger.first() ?: return@launch
            onDone(budgetRepository.deleteBudget(ledger.id, s.month, categoryId))
        }
    }

    /** 把最近一个设置过预算的月份复制到当前显示的月份。 */
    fun carryOver(onDone: (Result<Int>) -> Unit) {
        val s = uiState.value
        viewModelScope.launch {
            val ledger = ledgerRepository.currentLedger.first() ?: return@launch
            onDone(budgetRepository.carryOver(ledger.id, s.month))
        }
    }

    fun previousMonth() = monthSelection.shift(-1)

    fun nextMonth() = monthSelection.shift(1)
}

data class BudgetsUiState(
    val month: String = "",
    val budgets: List<Budget> = emptyList(),
    /** 支出分类，一级在前、子分类跟随其后。 */
    val categories: List<CategoryTree.Node> = emptyList(),
    /** 本月还没有预算时，可沿用的最近一个月的预算。 */
    val carryOver: BudgetCarryOver.Source? = null,
)
