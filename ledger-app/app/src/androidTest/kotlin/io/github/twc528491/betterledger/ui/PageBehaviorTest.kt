package io.github.twc528491.betterledger.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.common.OnLeave
import io.github.twc528491.betterledger.ui.common.UndoRunner
import io.github.twc528491.betterledger.ui.common.rememberUndoRunner
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 二级页面共用的行为：离开页面的判断、连点时的撤销提示。 */
@RunWith(AndroidJUnit4::class)
class PageBehaviorTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var left = 0

    @Test
    fun recreatingTheActivityIsNotLeaving() {
        var disposed = 0
        composeRule.setContent {
            OnLeave { left++ }
            DisposableEffect(Unit) { onDispose { disposed++ } }
        }
        composeRule.waitForIdle()
        composeRule.activityRule.scenario.recreate()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        assertEquals(1, disposed)
        assertEquals(0, left)
    }

    @Test
    fun removingThePageIsLeaving() {
        var shown by mutableStateOf(true)
        composeRule.setContent { if (shown) OnLeave { left++ } }
        composeRule.runOnIdle { shown = false }
        composeRule.runOnIdle { assertEquals(1, left) }
    }

    @Test
    fun aRepeatedTapThatChangesNothingKeepsTheFirstUndo() {
        lateinit var runner: UndoRunner
        var undone = emptyList<String>()
        composeRule.setContent {
            LedgerTheme {
                runner = rememberUndoRunner()
                SnackbarHost(runner.snackbar)
            }
        }
        fun restore(changed: List<String>) = composeRule.runOnIdle {
            runner.run(
                action = { Result.success(changed) },
                undo = { undone = it; Result.success(Unit) },
                message = { ids -> "已恢复".takeIf { ids.isNotEmpty() } },
                failed = R.string.restore_failed,
            )
        }
        restore(listOf("a", "b"))
        restore(emptyList())
        composeRule.onNodeWithText("已恢复").assertIsDisplayed()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.action_undo)).performClick()
        composeRule.runOnIdle { assertEquals(listOf("a", "b"), undone) }
    }
}
