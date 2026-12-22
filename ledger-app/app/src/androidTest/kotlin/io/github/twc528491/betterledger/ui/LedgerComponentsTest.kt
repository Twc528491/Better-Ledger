package io.github.twc528491.betterledger.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.domain.calc.DailyExpenseCalculator
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.DeltaMeaning
import io.github.twc528491.betterledger.ui.common.DeltaText
import io.github.twc528491.betterledger.ui.common.LedgerSectionHeader
import io.github.twc528491.betterledger.ui.home.HomeChart
import io.github.twc528491.betterledger.ui.home.HomeChartData
import io.github.twc528491.betterledger.ui.statistics.BreakdownTab
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import io.github.twc528491.betterledger.ui.transaction.AccountOptions
import io.github.twc528491.betterledger.ui.transaction.DateOptions
import io.github.twc528491.betterledger.viewmodel.CategoryGroupStat
import io.github.twc528491.betterledger.viewmodel.StatisticsUiState
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LedgerComponentsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sectionHeader_exposesAndRunsAction() {
        var clicked = false
        composeRule.setContent {
            LedgerTheme(mode = ThemeMode.LIGHT) {
                LedgerSectionHeader("最近交易", actionLabel = "查看全部", onAction = { clicked = true })
            }
        }

        composeRule.onNodeWithText("最近交易").assertExists()
        composeRule.onNodeWithText("查看全部").performClick()
        assertTrue(clicked)
    }

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun category(id: String, name: String) = Category(id, "l", name, CategoryType.EXPENSE, null, 0, false)

    @Test
    fun breakdownRing_readsSharesAndRowSelectsCategory() {
        val food = CategoryGroupStat(category("a", "餐饮"), 7_500, 3, emptyList(), null)
        val rest = CategoryGroupStat(category("b", "交通"), 2_500, 1, emptyList(), null)
        composeRule.setContent {
            LedgerTheme(mode = ThemeMode.LIGHT) {
                BreakdownTab(StatisticsUiState(loading = false, expense = 10_000, expenseCount = 4, expenseGroups = listOf(food, rest)))
            }
        }

        val shares = listOf("餐饮 75%", "交通 25%").joinToString(context.getString(R.string.chart_list_separator))
        composeRule.onNodeWithContentDescription(context.getString(R.string.stats_ring_cd, shares)).assertExists()
        composeRule.onNodeWithContentDescription("¥100.00").assertExists()
        composeRule.onNodeWithText("交通").performClick()
        composeRule.onNodeWithContentDescription("¥25.00").assertExists()
    }

    /** 首页曲线：读屏按天调整，末端等于本月支出，回到最后一天时回到“今天”。 */
    @Test
    fun homeChart_canBeAdjustedByDay() {
        val comparison = DailyExpenseCalculator.compareWithPrevious(
            listOf(1 to 1_000L, 3 to 500L).map { (day, amount) ->
                val time = LocalDate.of(2026, 12, day).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                DailyExpenseCalculator.TxInput(TransactionType.EXPENSE, amount, time)
            },
            YearMonth.of(2026, 12), LocalDate.of(2026, 12, 5),
        )
        var day: Int? by mutableStateOf(null)
        composeRule.setContent {
            LedgerTheme(mode = ThemeMode.LIGHT) { HomeChart(HomeChartData(comparison, 5_000, emptyList()), "CNY", day, { day = it }) }
        }

        val chart = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        chart.assertRangeInfoEquals(ProgressBarRangeInfo(5f, 1f..5f, 3))
        chart.performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        composeRule.runOnIdle { assertEquals(2, day) }
        chart.performSemanticsAction(SemanticsActions.SetProgress) { it(5f) }
        composeRule.runOnIdle { assertEquals(null, day) }
    }

    @Test
    fun delta_isSpokenInWordsAndHiddenWithoutComparison() {
        var base: Long? by mutableStateOf(1_000L)
        composeRule.setContent {
            LedgerTheme(mode = ThemeMode.LIGHT) { DeltaText(750, base, DeltaMeaning.SPENDING, "上月") }
        }

        val spoken = context.getString(R.string.delta_less_cd, "上月", "2.50")
        composeRule.onNodeWithContentDescription(spoken).assertExists()
        base = 750
        composeRule.onNodeWithContentDescription(context.getString(R.string.delta_same_cd, "上月")).assertExists()
        base = null
        composeRule.onNodeWithContentDescription(context.getString(R.string.delta_same_cd, "上月")).assertDoesNotExist()
    }

    /** 记一笔：账户与日期点一下就选好。 */
    @Test
    fun entryOptions_selectWithOneTap() {
        val accounts = listOf("储蓄卡", "零钱通").map { Account(it, it, AccountType.BANK, "CNY", 0, 0, 0, 0, false) }
        val today = LocalDate.of(2026, 12, 22)
        var account by mutableStateOf("储蓄卡")
        var date by mutableStateOf(today)
        composeRule.setContent {
            LedgerTheme(mode = ThemeMode.LIGHT) {
                Column {
                    AccountOptions("账户", accounts, account, { account = it })
                    DateOptions(date, today, { date = it }, onOpenPicker = {})
                }
            }
        }

        composeRule.onNodeWithText("零钱通").performClick()
        composeRule.onNodeWithText("零钱通").assertIsSelected()
        val yesterday = context.getString(R.string.label_yesterday)
        composeRule.onNodeWithContentDescription(yesterday, substring = true).performClick()
        composeRule.runOnIdle { assertEquals(today.minusDays(1), date) }
        // 滚轮里选了很久以前的日期：这一排换到包含它的一段。
        date = today.minusDays(200)
        composeRule.onNodeWithContentDescription("${date.dayOfMonth}", substring = true).assertIsSelected()
    }

    @Test
    fun categoryBadge_exposesCategoryNameForAccessibility() {
        composeRule.setContent {
            LedgerTheme(mode = ThemeMode.LIGHT) {
                CategoryBadge("咖啡", CategoryType.EXPENSE)
            }
        }

        val expected = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.core_cd_category_icon, "咖啡")
        composeRule.onNodeWithContentDescription(expected)
            .assertContentDescriptionEquals(expected)
    }
}
