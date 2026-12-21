package io.github.twc528491.betterledger.sensing.capsule

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.activity.ComponentActivity
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.sensing.PaymentNotificationKind
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PaymentCapsuleUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val log = mutableListOf<String>()
    private val host = object : CapsuleHost {
        override fun canShow() = true
        override fun attach(controller: PaymentCapsuleController) = true
        override fun detach() = Unit
        override fun timeoutMs(baseMs: Long) = 60_000L
    }
    private val controller = PaymentCapsuleController(
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), host,
        object : CapsuleActions {
            override suspend fun record(paymentId: String, categoryId: String?): CapsuleRecordResult {
                log += "record $categoryId"
                return CapsuleRecordResult.Recorded("t")
            }
            override suspend fun undo(paymentId: String, transactionId: String): Boolean {
                log += "undo"
                return true
            }
            override suspend fun leaveNotification(paymentId: String, silent: Boolean) { log += "notify" }
            override fun openDetails(paymentId: String, chosenCategoryId: String?) { log += "open" }
        },
    )

    private fun text(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun choice(id: String) =
        CapsuleChoice(Category(id, "l", id, CategoryType.EXPENSE, null, 0, false), id, "餐饮 / $id")

    private fun show(kind: PaymentNotificationKind = PaymentNotificationKind.CONFIRM, predicted: String? = "午餐") {
        val item = CapsuleItem(
            "p", kind, TransactionType.EXPENSE, "¥22.00", "支出 · 微信支付", null,
            listOf("午餐", "咖啡", "晚餐", "地铁", "日用").map(::choice), predicted,
        )
        rule.runOnUiThread { controller.offer(item) }
        rule.setContent {
            val state by controller.state.collectAsState()
            LedgerTheme { state?.let { PaymentCapsule(it, controller) } }
        }
    }

    private fun expand() = rule.onNodeWithTag(CapsuleTestTags.CAPSULE).performClick()

    @Test
    fun capsuleIsSmallAndShowsNoDetails() {
        show()
        val capsule = rule.onNodeWithTag(CapsuleTestTags.CAPSULE)
        capsule.assertIsDisplayed().assertContentDescriptionContains("¥22.00", substring = true)
        val height = capsule.getUnclippedBoundsInRoot().height
        assertTrue("高 $height", height in 47.dp..50.dp)
        rule.onNodeWithText(text(R.string.capsule_action_record)).assertDoesNotExist()
    }

    @Test
    fun pickingOnlySelects_thenRecordAndUndo() {
        show()
        expand()
        rule.onNodeWithText(text(R.string.prediction_category, "餐饮 / 午餐")).assertIsDisplayed()
        listOf("午餐", "咖啡", "晚餐", "地铁", "日用").forEach {
            rule.onNodeWithTag(CapsuleTestTags.choice(it)).assertIsDisplayed()
        }
        rule.onNodeWithTag(CapsuleTestTags.choice("晚餐")).performClick()
        rule.onNodeWithText("餐饮 / 晚餐").assertIsDisplayed()
        assertTrue(log.isEmpty())

        rule.onNodeWithText(text(R.string.capsule_action_record)).performClick()
        rule.onNodeWithText(text(R.string.capsule_recorded_to, "晚餐")).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.action_undo)).performClick()
        rule.onNodeWithTag(CapsuleTestTags.CAPSULE).assertIsDisplayed()
        assertEquals(listOf("record 晚餐", "undo"), log)
    }

    @Test
    fun withoutPrediction_recordWaitsForAChoice() {
        show(PaymentNotificationKind.CHOOSE_CATEGORY, predicted = null)
        expand()
        rule.onNodeWithText(text(R.string.prediction_none)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.capsule_action_record)).assertIsNotEnabled()
        rule.onNodeWithTag(CapsuleTestTags.choice("咖啡")).performClick()
        rule.onNodeWithText(text(R.string.capsule_action_record)).assertIsEnabled()
    }

    @Test
    fun review_offersOnlyReview() {
        show(PaymentNotificationKind.REVIEW)
        expand()
        rule.onAllNodesWithText(text(R.string.capsule_action_record)).assertCountEquals(0)
        rule.onNodeWithTag(CapsuleTestTags.choice("午餐")).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.capsule_action_review)).performClick()
        rule.waitForIdle()
        assertEquals(listOf("open", "notify"), log)
    }

    @Test
    fun swipingUpDismisses() {
        show()
        rule.onNodeWithTag(CapsuleTestTags.CAPSULE).performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertNull(controller.state.value)
        assertEquals(listOf("notify"), log)
    }
}
