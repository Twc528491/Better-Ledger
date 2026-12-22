package io.github.twc528491.betterledger.navigation

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 悬浮导航周围的空白不能把触摸漏给后面的账单列表。 */
@RunWith(AndroidJUnit4::class)
class FloatingNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var behindClicks = 0
    private var behindLongClicks = 0
    private var behindDrag = 0f
    private val selected = mutableListOf<MainPage>()
    private var adds = 0

    @OptIn(ExperimentalFoundationApi::class)
    private fun show() = composeRule.setContent {
        LedgerTheme {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .draggable(rememberDraggableState { behindDrag += it }, Orientation.Vertical)
                        .combinedClickable(onLongClick = { behindLongClicks++ }) { behindClicks++ },
                )
                FloatingNavigation({ MainPage.HOME }, { 0f }, { selected += it }, { adds++ }, Modifier.align(Alignment.BottomCenter))
            }
        }
    }

    private fun bounds(description: Int): Rect =
        composeRule.onNodeWithContentDescription(context.getString(description), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** 胶囊左侧、胶囊内侧边距、胶囊与加号之间、加号右侧、胶囊下方。 */
    private fun gaps(): Map<String, Offset> {
        val density = composeRule.density.density
        val home = bounds(R.string.core_tab_home)
        val assets = bounds(R.string.core_tab_accounts)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val capsuleTop = home.top - 6 * density
        val capsuleBottom = home.bottom + 6 * density
        return mapOf(
            "left" to Offset(home.left - 16 * density, home.center.y),
            "left at capsule top" to Offset(4 * density, capsuleTop + 2 * density),
            "capsule padding" to Offset(assets.center.x, capsuleTop + 3 * density),
            "between capsule and add" to Offset(assets.right + 11 * density, home.center.y),
            "right" to Offset(root.right - 6 * density, home.center.y),
            "below capsule" to Offset(home.center.x, capsuleBottom + 6 * density),
            "screen edge" to Offset(root.center.x, root.bottom - 2f),
        )
    }

    @Test
    fun emptyAreasBlockTapsLongPressesAndDrags() {
        show()
        gaps().forEach { (name, at) ->
            composeRule.onRoot().performTouchInput { click(at) }
            composeRule.onRoot().performTouchInput { longClick(at) }
            composeRule.onRoot().performTouchInput { swipe(at, at - Offset(0f, 600f)) }
            composeRule.runOnIdle {
                assertEquals("tap: $name", 0, behindClicks)
                assertEquals("long press: $name", 0, behindLongClicks)
                assertEquals("drag: $name", 0f, behindDrag, 0f)
            }
        }
        composeRule.runOnIdle { assertEquals(0, selected.size + adds) }
    }

    @Test
    fun contentAboveTheCapsuleStaysTouchable() {
        show()
        val above = bounds(R.string.core_tab_home).let { Offset(it.center.x, it.top - 14 * composeRule.density.density) }
        composeRule.onRoot().performTouchInput { click(above) }
        composeRule.runOnIdle { assertEquals(1, behindClicks) }
    }

    @Test
    fun tabsAndAddStillWork() {
        show()
        composeRule.onNodeWithContentDescription(context.getString(R.string.core_tab_statistics)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.core_add_transaction), useUnmergedTree = true).performClick()
        composeRule.runOnIdle {
            assertEquals(listOf(MainPage.STATISTICS), selected)
            assertEquals(1, adds)
            assertEquals(0, behindClicks)
        }
    }
}
