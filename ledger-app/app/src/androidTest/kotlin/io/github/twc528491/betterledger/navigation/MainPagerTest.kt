package io.github.twc528491.betterledger.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.common.canScrollHorizontally
import io.github.twc528491.betterledger.ui.common.keepHorizontalDrag
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 左右滑动切换主页面：跟手、中途反向、手势归属、返回键与状态保留。 */
@RunWith(AndroidJUnit4::class)
class MainPagerTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private lateinit var state: MainPagerState
    private var swipeEnabled by mutableStateOf(true)
    private var searching by mutableStateOf(false)
    private var chartDrag = 0f

    @Composable
    private fun App() = LedgerTheme {
        state = rememberMainPagerState()
        Box(Modifier.fillMaxSize()) {
            MainPager(state, swipeEnabled = { swipeEnabled }, isIdle = { true }) { page, isCurrent ->
                Column(Modifier.fillMaxSize()) {
                    var taps by rememberSaveable { mutableIntStateOf(0) }
                    androidx.compose.material3.TextButton(onClick = { taps++ }) { Text("$page $taps") }
                    if (page == MainPage.HOME) {
                        Box(
                            Modifier.fillMaxWidth().height(80.dp).testTag("chart").pointerInput(Unit) {
                                detectHorizontalDragGestures { change, amount ->
                                    change.consume()
                                    chartDrag += amount
                                }
                            },
                        )
                        Strip("long", 30)
                        Strip("short", 2)
                    }
                    if (page == MainPage.BILLS) BackHandler(enabled = isCurrent() && searching) { searching = false }
                    LazyColumn(Modifier.fillMaxSize().testTag("list $page")) { items(60) { Text("row $it", Modifier.fillMaxWidth().height(48.dp)) } }
                }
            }
            FloatingNavigation({ state.current }, { state.position }, { state.goTo(it) }, {}, Modifier.align(Alignment.BottomCenter))
        }
    }

    @Composable
    private fun Strip(tag: String, count: Int) {
        val list = rememberLazyListState()
        LazyRow(
            Modifier.fillMaxWidth().height(60.dp).testTag(tag).keepHorizontalDrag(), list,
            userScrollEnabled = list.canScrollHorizontally(),
        ) { items(count) { Text("$it", Modifier.width(60.dp).height(60.dp)) } }
    }

    private fun show() {
        composeRule.setContent { App() }
        composeRule.waitForIdle()
    }

    private fun settled(page: MainPage) {
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals(page, state.current)
            assertEquals(page.ordinal.toFloat(), state.position, 0.001f)
        }
    }

    private fun back() = composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }

    private fun tab(id: Int) = composeRule.onNodeWithContentDescription(
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id),
    ).performClick()

    @Test
    fun pageAndHighlightFollowTheFinger() {
        show()
        val list = composeRule.onNodeWithTag("list HOME")
        val seen = mutableListOf<Float>()
        list.performTouchInput { down(Offset(width * 0.9f, 200f)) }
        repeat(6) {
            list.performTouchInput { moveBy(Offset(-width * 0.1f, 0f)) }
            composeRule.runOnIdle { seen += state.position }
        }
        assertEquals(seen.sorted(), seen)
        assertTrue("$seen", seen.last() in 0.45f..0.6f && seen.toSet().size >= 5)
        // 中途反向，再松手：回到原来的页面。
        repeat(5) { list.performTouchInput { moveBy(Offset(width * 0.1f, 0f)) } }
        composeRule.runOnIdle { assertTrue("${state.position}", state.position < 0.15f) }
        list.performTouchInput { advanceEventTime(200); up() }
        settled(MainPage.HOME)
    }

    @Test
    fun swipesStepThroughAllPagesWithoutWrapping() {
        show()
        MainPage.entries.drop(1).forEach { page ->
            composeRule.onRoot().performTouchInput { swipeLeft(startX = width * 0.9f, endX = width * 0.2f, durationMillis = 150) }
            settled(page)
        }
        composeRule.onRoot().performTouchInput { swipeLeft(durationMillis = 150) }
        settled(MainPage.ACCOUNTS)
    }

    @Test
    fun chartsAndScrollableStripsKeepTheirOwnDrag() {
        show()
        composeRule.onNodeWithTag("chart").performTouchInput { swipeLeft() }
        settled(MainPage.HOME)
        composeRule.runOnIdle { assertTrue(chartDrag < 0f) }
        // 一直滑到头，也不带动页面。
        repeat(8) { composeRule.onNodeWithTag("long").performTouchInput { swipeLeft(durationMillis = 80) } }
        settled(MainPage.HOME)
        composeRule.onNodeWithTag("short").performTouchInput { swipeLeft() }
        settled(MainPage.BILLS)
    }

    @Test
    fun verticalAndDiagonalDragsScrollTheList() {
        show()
        composeRule.onNodeWithTag("list HOME").performTouchInput { swipeUp() }
        settled(MainPage.HOME)
        composeRule.onNodeWithTag("list HOME").performTouchInput { swipe(Offset(width * 0.8f, height * 0.6f), Offset(width * 0.5f, height * 0.1f)) }
        settled(MainPage.HOME)
    }

    @Test
    fun cannotSwipeAwayWhileBusyAndNavigationAreaIgnoresDrags() {
        show()
        swipeEnabled = false
        composeRule.onNodeWithTag("list HOME").performTouchInput { swipeLeft() }
        settled(MainPage.HOME)
        swipeEnabled = true
        composeRule.onRoot().performTouchInput { swipe(Offset(width * 0.95f, height - 4f), Offset(width * 0.1f, height - 4f)) }
        settled(MainPage.HOME)
    }

    @Test
    fun tabsJumpDirectlyAndBackReturnsHomeFirst() {
        show()
        tab(R.string.core_tab_accounts)
        settled(MainPage.ACCOUNTS)
        tab(R.string.core_tab_transactions)
        settled(MainPage.BILLS)
        searching = true
        composeRule.waitForIdle()
        back()
        composeRule.runOnIdle { assertEquals(false, searching) }
        settled(MainPage.BILLS)
        back()
        settled(MainPage.HOME)
    }

    /** 连续点不同的标签时，以最后一次为准，内容不会停在半透明。 */
    @Test
    fun quickTapsEndOnTheLastTab() {
        show()
        composeRule.mainClock.autoAdvance = false
        listOf(MainPage.ACCOUNTS, MainPage.HOME, MainPage.STATISTICS, MainPage.BILLS, MainPage.ACCOUNTS).forEach { page ->
            composeRule.runOnUiThread { state.goTo(page) }
            composeRule.mainClock.advanceTimeBy(50)
        }
        composeRule.mainClock.autoAdvance = true
        settled(MainPage.ACCOUNTS)
        composeRule.runOnIdle { assertEquals(1f, state.contentAlpha, 0f) }
    }

    /** 返回键只归当前页：账单页还在搜索，但已经切到统计页时，返回先回首页。 */
    @Test
    fun hiddenPagesDoNotHandleBack() {
        show()
        searching = true
        tab(R.string.core_tab_statistics)
        settled(MainPage.STATISTICS)
        back()
        settled(MainPage.HOME)
        composeRule.runOnIdle { assertEquals(true, searching) }
    }

    /** 换页时不能重组整页：滑到一半会卡一下。 */
    @Test
    fun crossingTheMiddleDoesNotRecomposePages() {
        val counts = IntArray(4)
        composeRule.setContent {
            LedgerTheme {
                state = rememberMainPagerState()
                MainPager(state, swipeEnabled = { true }, isIdle = { true }) { page, _ ->
                    androidx.compose.runtime.SideEffect { counts[page.ordinal]++ }
                    Text("$page")
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.waitForIdle()
        val before = counts.toList()
        composeRule.onRoot().performTouchInput { swipeLeft(durationMillis = 150) }
        settled(MainPage.BILLS)
        assertEquals(before, counts.toList())
    }

    @Test
    fun pageAndItsStateSurviveRecreation() {
        val tester = StateRestorationTester(composeRule)
        tester.setContent { App() }
        tab(R.string.core_tab_statistics)
        settled(MainPage.STATISTICS)
        composeRule.onNodeWithText("STATISTICS 0").performTouchInput { click() }
        composeRule.onNodeWithText("STATISTICS 1").assertExists()
        tester.emulateSavedInstanceStateRestore()
        settled(MainPage.STATISTICS)
        composeRule.onNodeWithText("STATISTICS 1").assertExists()
    }
}
