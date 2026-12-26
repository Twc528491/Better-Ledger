package io.github.twc528491.betterledger.ui

import android.view.inspector.WindowInspector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.common.EditSheet
import io.github.twc528491.betterledger.ui.common.PairedButtons
import io.github.twc528491.betterledger.ui.common.PrimaryButton
import io.github.twc528491.betterledger.ui.common.SecondaryButton
import io.github.twc528491.betterledger.ui.common.SheetHeaderAction
import io.github.twc528491.betterledger.ui.common.SheetTextField
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 编辑面板的关闭规则：没改过直接关；改过先问；保存中不能关。 */
@RunWith(AndroidJUnit4::class)
class EditSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private var open by mutableStateOf(true)
    private var name by mutableStateOf("出差")
    private var busy by mutableStateOf(false)
    private var saves by mutableIntStateOf(0)
    private var acted by mutableIntStateOf(0)

    private fun show(danger: Boolean = true) = composeRule.setContent {
        LedgerTheme {
            Box(Modifier.fillMaxSize())
            if (open) {
                EditSheet(
                    title = "编辑标签",
                    dirty = name != "出差",
                    busy = busy,
                    canSave = name.isNotBlank(),
                    onSave = { saves++ },
                    onDismiss = { open = false },
                    action = SheetHeaderAction("动作", danger) { acted++ },
                ) { SheetTextField("名称", name, { name = it }) }
            }
        }
    }

    private fun type(value: String) = composeRule.onNode(hasSetTextAction()).performTextInput(value)

    /** 键盘可能还开着：第一次返回只收键盘。 */
    private fun back() {
        // 等面板自己的窗口出现并拿到焦点，否则 Espresso 会选中下面的页面窗口，一直等不到焦点。
        composeRule.onNode(hasSetTextAction()).assertIsDisplayed()
        composeRule.waitUntil(5_000) { WindowInspector.getGlobalWindowViews().let { it.size > 1 && it.last().hasWindowFocus() } }
        Espresso.closeSoftKeyboard()
        composeRule.waitForIdle()
        Espresso.pressBack()
        composeRule.waitForIdle()
    }

    @Test
    fun anUntouchedSheetClosesOnBack() {
        show()
        back()
        composeRule.runOnIdle { assertTrue(!open) }
    }

    @Test
    fun changesAreOnlyThrownAwayAfterAsking() {
        show()
        type("差旅")
        back()
        composeRule.onNodeWithText(text(R.string.discard_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.discard_keep)).performClick()
        composeRule.onNode(hasSetTextAction()).assertTextContains("差旅", substring = true)
        composeRule.runOnIdle { assertTrue(open) }
        back()
        composeRule.onNodeWithText(text(R.string.discard_confirm)).performClick()
        composeRule.runOnIdle { assertTrue(!open) }
    }

    @Test
    fun touchingOutsideOrDraggingKeepsAChangedSheet() {
        show()
        type("差旅")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText("编辑标签").performTouchInput { swipeDown(endY = 1500f, durationMillis = 120) }
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertTrue(open) }
        val scrim = SemanticsMatcher("scrim") { it.config.getOrNull(SemanticsProperties.TraversalIndex) == 1f }
        composeRule.onNode(scrim).performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, 200f)) }
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertTrue(open) }
        composeRule.onNode(hasSetTextAction()).assertIsDisplayed()
    }

    @Test
    fun theScreenReaderCloseActionAsksToo() {
        show()
        type("差旅")
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        composeRule.onNodeWithText(text(R.string.discard_title)).assertIsDisplayed()
    }

    @Test
    fun nothingClosesOrRepeatsWhileSaving() {
        show()
        type("差旅")
        busy = true
        back()
        composeRule.runOnIdle { assertTrue(open) }
        composeRule.onNodeWithText(text(R.string.action_save)).assertIsNotEnabled()
        composeRule.onNodeWithText("动作").assertIsNotEnabled()
        busy = false
        composeRule.onNodeWithText(text(R.string.action_save)).assertIsEnabled().performClick()
        composeRule.runOnIdle { assertEquals(1, saves) }
    }

    @Test
    fun deletingIsImmediateEvenWithChanges() {
        show()
        type("差旅")
        composeRule.onNodeWithText("动作").performClick()
        composeRule.runOnIdle { assertEquals(1, acted) }
    }

    @Test
    fun archivingAsksAboutChanges() {
        show(danger = false)
        type("差旅")
        composeRule.onNodeWithText("动作").performClick()
        composeRule.runOnIdle { assertEquals(0, acted) }
        composeRule.onNodeWithText(text(R.string.discard_confirm)).performClick()
        composeRule.runOnIdle { assertEquals(1, acted) }
    }

    @Test
    fun buttonsThatDoNotFitSideBySideAreStacked() {
        var scale by mutableStateOf(1f)
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                LedgerTheme {
                    PairedButtons(secondary = { SecondaryButton("Keep editing", {}) }, primary = { PrimaryButton("Discard changes", {}) })
                }
            }
        }
        val keep = composeRule.onNodeWithText("Keep editing")
        val discard = composeRule.onNodeWithText("Discard changes")
        assertEquals(keep.getUnclippedBoundsInRoot().top.value, discard.getUnclippedBoundsInRoot().top.value, 0.5f)
        scale = 2f
        composeRule.waitForIdle()
        assertTrue(discard.getUnclippedBoundsInRoot().bottom <= keep.getUnclippedBoundsInRoot().top + 1.dp)
    }
}
