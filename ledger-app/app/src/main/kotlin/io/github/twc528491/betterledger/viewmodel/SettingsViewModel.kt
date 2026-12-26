package io.github.twc528491.betterledger.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.repository.BudgetRepository
import io.github.twc528491.betterledger.data.repository.CategoryRepository
import io.github.twc528491.betterledger.data.repository.LedgerRepository
import io.github.twc528491.betterledger.data.repository.RecurringChargeRepository
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.data.settings.SettingsRepository
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.data.settings.UiStyle
import io.github.twc528491.betterledger.domain.calc.BudgetCarryOver
import io.github.twc528491.betterledger.domain.calc.CategoryTree
import io.github.twc528491.betterledger.domain.model.Budget
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Ledger
import io.github.twc528491.betterledger.util.CurrentDate
import io.github.twc528491.betterledger.util.UserFacingException
import java.time.YearMonth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
)

class SettingsViewModel(
    private val settings: SettingsRepository,
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = combine(
        combine(settings.themeMode, settings.colorPalette, settings.uiStyle, ::Triple),
        settings.securityLockEnabled,
    ) { (theme, palette, style), lock ->
        SettingsUiState(
            themeMode = theme,
            colorPalette = palette,
            uiStyle = style,
            securityLockEnabled = lock,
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

/** 设置页各行右侧的值；没读到之前整个为 null。 */
data class SettingsOverview(
    val ledgerName: String,
    /** 本月总预算；没设为 null。 */
    val monthlyBudget: Long?,
    val currency: String,
    val activeCharges: Int,
    val failedCharges: Int,
    val lastBackupAt: Long?,
    val backupWarning: String?,
)

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsOverviewViewModel(
    ledgerRepository: LedgerRepository,
    budgetRepository: BudgetRepository,
    recurringRepository: RecurringChargeRepository,
    settings: SettingsRepository,
) : ViewModel() {
    val overview: StateFlow<SettingsOverview?> = combine(ledgerRepository.currentLedger, CurrentDate.observe(), ::Pair)
        .flatMapLatest { (ledger, today) ->
            if (ledger == null) flowOf(null) else combine(
                budgetRepository.observeByMonth(ledger.id, YearMonth.from(today).toString()),
                recurringRepository.observeByLedger(ledger.id),
                settings.lastBackupAt,
                settings.lastBackupWarning,
            ) { budgets, charges, lastBackupAt, warning ->
                SettingsOverview(
                    ledgerName = ledger.name,
                    monthlyBudget = budgets.firstOrNull { it.categoryId == null }?.amount,
                    currency = ledger.baseCurrency,
                    activeCharges = charges.count { !it.isPaused },
                    failedCharges = charges.count { !it.isPaused && it.lastError != null },
                    lastBackupAt = lastBackupAt,
                    backupWarning = warning,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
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
                        ledger = ledger,
                        month = month,
                        budgets = budgets,
                        // 已删除的分类只在本月仍有预算时列出，便于查看或删除。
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

    /** 把最近一个设置过预算的月份复制到当前显示的月份。 */
    suspend fun carryOver(): Result<Int> {
        val s = uiState.value
        val ledger = s.ledger ?: return Result.failure(UserFacingException(R.string.set_ledger_unavailable))
        return budgetRepository.carryOver(ledger.id, s.month)
    }

    fun previousMonth() = monthSelection.shift(-1)

    fun nextMonth() = monthSelection.shift(1)

    fun setMonth(month: YearMonth) = monthSelection.select(month)
}

data class BudgetsUiState(
    /** 为 null 时还没读到数据。 */
    val ledger: Ledger? = null,
    val month: String = "",
    val budgets: List<Budget> = emptyList(),
    /** 支出分类，一级在前、子分类跟随其后。 */
    val categories: List<CategoryTree.Node> = emptyList(),
    /** 本月还没有预算时，可沿用的最近一个月的预算。 */
    val carryOver: BudgetCarryOver.Source? = null,
)
