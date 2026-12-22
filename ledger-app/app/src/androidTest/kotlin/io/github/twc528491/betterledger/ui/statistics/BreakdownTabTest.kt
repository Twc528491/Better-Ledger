package io.github.twc528491.betterledger.ui.statistics

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.data.settings.UiStyle
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import io.github.twc528491.betterledger.viewmodel.CategoryGroupStat
import io.github.twc528491.betterledger.viewmodel.CategorySubStat
import io.github.twc528491.betterledger.viewmodel.StatisticsUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 点空白处取消选中分类；点分类本身仍是切换，滑动不算点按。 */
@RunWith(AndroidJUnit4::class)
class BreakdownTabTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun group(id: String, amount: Long): CategoryGroupStat {
        val root = Category(id, "l1", id, CategoryType.EXPENSE, null, 1, false)
        val children = listOf("a", "b").map { CategorySubStat(root.copy(id = "$id-$it", name = "$id-$it", parentId = id), amount / 2, false) }
        return CategoryGroupStat(root, amount, 2, children, null)
    }

    private val state = StatisticsUiState(
        loading = false, expense = 10_000, expenseCount = 4, expenseGroups = listOf(group("food", 7_000), group("bus", 3_000)),
    )

    private fun show(style: UiStyle = UiStyle.LINE) = composeRule.setContent {
        LedgerTheme(ThemeMode.LIGHT, style = style) { Content() }
    }

    @Composable
    private fun Content() = BreakdownTab(state)

    /** 选中分类后会列出它的子分类。 */
    private fun assertSelected(selected: Boolean) = composeRule.onAllNodesWithText("food-a").assertCountEquals(if (selected) 1 else 0)

    private val ring get() = composeRule.onNodeWithContentDescription("food 70%", substring = true)

    @Test
    fun tappingBlankAreasClearsTheSelection() {
        show()
        val caption = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.stats_category_details)
        listOf<() -> Unit>(
            { ring.performTouchInput { click(center) } },
            { ring.performTouchInput { click(Offset(8f, 8f)) } },
            { composeRule.onNodeWithText(caption).performTouchInput { click() } },
        ).forEach { tapBlank ->
            composeRule.onNodeWithText("food").performClick()
            assertSelected(true)
            tapBlank()
            assertSelected(false)
        }
        // 没有选中时点空白，什么也不发生。
        ring.performTouchInput { click(center) }
        assertSelected(false)
    }

    @Test
    fun swipingIsNotATap() {
        show()
        composeRule.onNodeWithText("food").performClick()
        ring.performTouchInput { swipeLeft() }
        assertSelected(true)
        // 点到分类本身仍是切换。
        composeRule.onAllNodesWithText("food").onLast().performClick()
        assertSelected(false)
    }

    @Test
    fun planeStyleClearsTheSameWay() {
        show(UiStyle.PLANE)
        composeRule.onNodeWithContentDescription("food 70%").performClick()
        assertSelected(true)
        composeRule.onNodeWithText("70%", substring = true).performTouchInput { click() }
        assertSelected(false)
    }
}
