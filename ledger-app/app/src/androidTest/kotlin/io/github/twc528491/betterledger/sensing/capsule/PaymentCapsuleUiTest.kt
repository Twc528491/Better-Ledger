package io.github.twc528491.betterledger.sensing.capsule

import android.os.SystemClock
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.ui.quickadd.CapsuleTestTags
import io.github.twc528491.betterledger.ui.quickadd.CapsuleWindow
import io.github.twc528491.betterledger.ui.quickadd.PanelStage
import io.github.twc528491.betterledger.ui.quickadd.QuickAddUiState
import io.github.twc528491.betterledger.ui.quickadd.StageCover
import io.github.twc528491.betterledger.ui.quickadd.StageGestures
import io.github.twc528491.betterledger.ui.quickadd.StageRoute
import io.github.twc528491.betterledger.ui.quickadd.StageTouchLayout
import io.github.twc528491.betterledger.ui.quickadd.TouchGuard
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 小窗：胶囊与结果胶囊的样子、手势和读屏内容。 */
@RunWith(AndroidJUnit4::class)
class PaymentCapsuleUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val log = mutableListOf<String>()
    private var clock = 10_000L
    private lateinit var stage: PanelStage
    private lateinit var touches: StageTouchLayout
    private var isResult by mutableStateOf(false)

    private val lunch = Category("lunch", "l", "午餐", CategoryType.EXPENSE, null, 0, false)
    private val state = QuickAddUiState(
        loading = false, amountText = "22.00", categoryId = lunch.id, expenseCategories = listOf(lunch), isCategoryPredicted = true,
        accounts = listOf(Account("w", "零钱", AccountType.WECHAT, "CNY", 0L, 0L, 0L, 0L, false)), accountId = "w",
    )

    private fun text(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun show(shown: QuickAddUiState = state, waiting: Int = 0) {
        rule.runOnUiThread {
            val activity = rule.activity
            stage = PanelStage(activity.resources.displayMetrics.density)
            stage.jumpTo(StageRoute.CAPSULE, isOpen = false)
            touches = StageTouchLayout(
                activity, stage, TouchGuard { clock },
                object : StageGestures {
                    override fun onCapsule(velocity: Float?) { log += "expand" }
                    override fun onSwipeAway() { log += "away" }
                    override fun onUndo() { log += "undo" }
                },
            )
            touches.addView(
                ComposeView(activity).apply {
                    setContent {
                        LedgerTheme {
                            CapsuleWindow(
                                stage, StageCover(), shown, waiting, shown.takeIf { isResult }, isIgnored = false, isResult = isResult,
                                screenWidth = activity.resources.displayMetrics.widthPixels,
                                onExpand = { log += "read expand" }, onDismiss = { log += "read away" },
                                onUndo = { log += "read undo" }, onUndoLeft = { touches.undoLeft = it },
                            )
                        }
                    }
                },
            )
            activity.setContentView(FrameLayout(activity).apply { addView(touches, FrameLayout.LayoutParams(-2, -2)) })
        }
        rule.waitForIdle()
    }

    /** 手指经过这些点；坐标为窗口像素。 */
    private fun touch(points: List<Offset>) = rule.runOnUiThread {
        val start = SystemClock.uptimeMillis()
        fun send(action: Int, point: Offset, index: Int) {
            val event = MotionEvent.obtain(start, start + index * 40L, action, point.x, point.y, 0)
            touches.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, points.first(), 0)
        points.drop(1).forEachIndexed { i, point -> send(MotionEvent.ACTION_MOVE, point, i + 1) }
        send(MotionEvent.ACTION_UP, points.last(), points.size)
    }

    private val center get() = stage.capsuleRect.center
    private fun down(dp: Int) = Offset(0f, dp * stage.density)

    @Test
    fun capsuleIsSmallAndIsReadOut() {
        show(waiting = 2)
        val capsule = rule.onNodeWithTag(CapsuleTestTags.CAPSULE)
        capsule.assertIsDisplayed()
            .assertContentDescriptionContains("¥22.00", substring = true)
            .assertContentDescriptionContains(text(R.string.capsule_guess, "午餐"), substring = true)
        val height = capsule.getUnclippedBoundsInRoot().height
        assertTrue("高 $height", height in 47.dp..50.dp)
        capsule.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("read expand"), log)
    }

    @Test
    fun tappingOrPushingUpExpands() {
        show()
        touch(listOf(center))
        touch(listOf(center, center - down(10), center - down(20)))
        assertEquals(listOf("expand", "expand"), log)
    }

    @Test
    fun swipingDownDismisses_smallOrSidewaysMovesDoNothing() {
        show()
        touch(listOf(center, center + down(9), center + down(10)))
        touch(listOf(center, center + Offset(60f, 0f), center + Offset(120f, 0f)))
        assertTrue(log.toString(), log.isEmpty())
        touch(listOf(center, center + down(12), center + down(30)))
        assertEquals(listOf("away"), log)
    }

    /** 画阴影用的边距不响应，底下的“完成”附近不会误触。 */
    @Test
    fun marginsIgnoreTouches() {
        show()
        touch(listOf(Offset(center.x, stage.capsuleRect.bottom + down(12).y)))
        touch(listOf(Offset(center.x, stage.capsuleRect.top - down(12).y)))
        touch(listOf(Offset(stage.capsuleRect.left - down(8).y, center.y)))
        assertTrue(log.toString(), log.isEmpty())
    }

    @Test
    fun resultSaysWhereItWent_andOnlyUndoReacts() {
        show()
        rule.runOnUiThread {
            isResult = true
            stage.jumpTo(StageRoute.RESULT, isOpen = false)
        }
        rule.waitForIdle()
        rule.onNodeWithTag(CapsuleTestTags.UNDO).assertContentDescriptionEquals(text(R.string.action_undo))
        val rect = stage.resultRect
        touch(listOf(Offset(rect.left + 20f, rect.center.y)))
        touch(listOf(Offset(rect.right - 40f, rect.center.y)))
        assertEquals("左边的字不响应", listOf("undo"), log.filter { it == "undo" })
        rule.onNodeWithTag(CapsuleTestTags.UNDO).performSemanticsAction(SemanticsActions.OnClick)
        assertTrue("read undo" in log)
    }
}
