package io.github.twc528491.betterledger.ui.quickadd

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Ledger
import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.calc.SameDayCalibration
import io.github.twc528491.betterledger.domain.prediction.PredictionReason
import io.github.twc528491.betterledger.domain.sensing.ParsedPaymentEvent
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuickAddOverlayTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val ledger = Ledger("l1", "个人账本", "CNY", 1L, 1L, false)
    private val food = Category("c-food", "l1", "餐饮", CategoryType.EXPENSE, null, 1, false)
    private val coffee = Category("c-coffee", "l1", "咖啡", CategoryType.EXPENSE, "c-food", 1, false)
    private val transit = Category("c-transit", "l1", "交通", CategoryType.EXPENSE, null, 2, false)
    private val shopping = Category("c-shop", "l1", "购物", CategoryType.EXPENSE, null, 3, false)
    private val account = Account("acc-wx", "微信零钱", AccountType.WECHAT, "CNY", 0L, 1L, 1L, 1L, false)

    private val payment = PendingPayment(
        id = "p1", ledgerId = "l1", channelKey = ParsedPaymentEvent.CHANNEL_WECHAT_PAY, rawMerchant = null,
        predictedType = TransactionType.EXPENSE, amount = 2500L, currency = "CNY",
        predictedAccountId = "acc-wx", predictedTargetAccountId = null, predictedCategoryId = "c-food",
        predictedMerchantId = null, confidenceLevel = "LOW", flags = emptySet(), dedupFingerprint = "fp",
        mergedSourceSummary = null, status = PendingPaymentStatus.PENDING, occurredAt = 1L, createdAt = 1L, updatedAt = 1L,
    )

    private fun baseState() = QuickAddUiState(
        loading = false,
        payment = payment,
        ledgers = listOf(ledger),
        ledgerId = "l1",
        baseCurrency = "CNY",
        type = TransactionType.EXPENSE,
        amountText = "25.00",
        accountId = "acc-wx",
        categoryId = "c-food",
        selectedRootId = "c-food",
        secondaryQuickPicks = listOf(coffee),
        candidateCategories = listOf(food, transit, shopping),
        isCategoryPredicted = true,
        predictionReason = PredictionReason.TIME_AMOUNT_HISTORY,
        accounts = listOf(account),
        expenseCategories = listOf(food, coffee, transit, shopping),
        time = 1_700_000_000_000L,
    )

    /** 记录调用并像真实 ViewModel 一样更新状态的假实现。 */
    private class FakeActions(private val onState: ((QuickAddUiState) -> QuickAddUiState) -> Unit) : QuickAddActions {
        var saves = 0
        var dismisses = 0
        val primaryPicks = mutableListOf<String>()
        override fun selectLedger(newLedgerId: String) = Unit
        override fun setType(type: TransactionType) = Unit
        override fun setAmountText(raw: String) = Unit
        override fun setAccountId(id: String?) = Unit
        override fun setTargetAccountId(id: String?) = Unit
        override fun selectPrimaryCategory(rootId: String) {
            primaryPicks += rootId
            onState {
                it.copy(
                    categoryId = rootId, selectedRootId = rootId, secondaryQuickPicks = emptyList(),
                    isCategoryPredicted = false,
                )
            }
        }
        val secondaryPicks = mutableListOf<String>()
        override fun selectSecondaryCategory(categoryId: String) { secondaryPicks += categoryId }
        override fun setMerchantText(text: String) = Unit
        override fun clearMerchant() = Unit
        override fun pickExistingMerchant(merchantId: String) = Unit
        override fun addMerchant(name: String, onDone: (Result<Unit>) -> Unit) = Unit
        override fun setSelectedTagIds(ids: Set<String>) = Unit
        override fun addTag(name: String, onDone: (Result<Unit>) -> Unit) = Unit
        override fun setNote(note: String) = Unit
        override fun setTime(ms: Long) = Unit
        val beforeCalibration = mutableListOf<Boolean>()
        override fun setBeforeCalibration(before: Boolean) { beforeCalibration += before }
        override fun confirmMoveAccountStart() = Unit
        override fun dismissMoveAccountStart() = Unit
        override fun dismissPayment() { dismisses++ }
        override fun save(moveAccountStart: Boolean) { saves++ }
    }

    private lateinit var actions: FakeActions

    private fun show(startExpanded: Boolean = false, initial: QuickAddUiState = baseState()) {
        composeRule.setContent {
            var state by androidx.compose.runtime.remember { mutableStateOf(initial) }
            actions = androidx.compose.runtime.remember { FakeActions { update -> state = update(state) } }
            LedgerTheme(mode = ThemeMode.LIGHT) {
                QuickAddOverlay(state = state, actions = actions, onFinish = {}, startExpanded = startExpanded)
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun card_isAnchoredAtTop_andCompactByDefault() {
        show()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val card = composeRule.onNodeWithTag(QuickAddTestTags.CARD).fetchSemanticsNode().boundsInRoot

        // 贴着顶部：上方留白远小于下方留白，且不会像旧版底部面板那样占满大半屏。
        val topGap = card.top - root.top
        val bottomGap = root.bottom - card.bottom
        assertTrue("卡片应贴近屏幕顶部（上方留白 $topGap，下方留白 $bottomGap）", topGap < bottomGap)
        assertTrue("卡片上边缘应在屏幕上部 20% 内（top=$topGap, 屏高=${root.height}）", topGap < root.height * 0.2f)
        assertTrue("紧凑态卡片高度应不超过屏幕的 50%（card=${card.height}, 屏高=${root.height}）", card.height <= root.height * 0.5f)
    }

    @Test
    fun defaultState_showsEssentials_andHidesAdvancedFields() {
        show()
        composeRule.onNodeWithTag(QuickAddTestTags.AMOUNT).assertIsDisplayed()
        composeRule.onNodeWithTag(QuickAddTestTags.quickPick("c-food")).assertIsDisplayed()
        composeRule.onNodeWithTag(QuickAddTestTags.quickPick("c-transit")).assertIsDisplayed()
        composeRule.onNodeWithTag(QuickAddTestTags.SAVE).assertIsDisplayed()
        composeRule.onNodeWithTag(QuickAddTestTags.DISMISS).assertIsDisplayed()

        composeRule.onNodeWithTag(QuickAddTestTags.ADVANCED, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.add_field_note)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.add_field_tags)).assertDoesNotExist()
    }

    @Test
    fun expander_revealsAdvancedFields_andCollapsesAgain() {
        show()
        composeRule.onNodeWithTag(QuickAddTestTags.EXPAND_TOGGLE).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(QuickAddTestTags.ADVANCED, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.add_field_tags)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.add_field_note)).assertExists()

        composeRule.onNodeWithTag(QuickAddTestTags.EXPAND_TOGGLE).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(QuickAddTestTags.ADVANCED, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun quickPickChip_selectsThatCategory() {
        show()
        // 预测分类「餐饮」已选中，同区域内直接给出它的二级候选「咖啡」。
        composeRule.onNodeWithText("咖啡").assertExists()

        composeRule.onNodeWithTag(QuickAddTestTags.quickPick("c-transit")).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("c-transit"), actions.primaryPicks)
        // 改选「交通」后，分类标题变为「交通」，「餐饮」的二级候选消失。
        composeRule.onNodeWithText("咖啡").assertDoesNotExist()
    }

    @Test
    fun prediction_isWrittenOut_untilTheUserPicksAnother() {
        show()
        val predicted = context.getString(R.string.prediction_category, "餐饮")
        val reason = context.getString(R.string.prediction_reason_amount_time)
        composeRule.onNodeWithText(predicted).assertIsDisplayed()
        composeRule.onNodeWithText(reason).assertIsDisplayed()

        composeRule.onNodeWithTag(QuickAddTestTags.quickPick("c-transit")).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(predicted).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.prediction_category, "交通")).assertDoesNotExist()
        composeRule.onNodeWithText(reason).assertDoesNotExist()
    }

    @Test
    fun childCandidate_isShownByLeafName_andPicksTheChild() {
        show(initial = baseState().copy(candidateCategories = listOf(food, coffee, transit)))
        // 第一行已有「咖啡」，下一行不再重复
        composeRule.onAllNodesWithText("咖啡").assertCountEquals(1)
        composeRule.onNodeWithTag(QuickAddTestTags.quickPick("c-coffee")).performClick()
        assertEquals(listOf("c-coffee"), actions.secondaryPicks)
        assertEquals(emptyList<String>(), actions.primaryPicks)
    }

    @Test
    fun noPrediction_saysSo() {
        show(
            initial = baseState().copy(
                categoryId = null, selectedRootId = null, secondaryQuickPicks = emptyList(),
                isCategoryPredicted = false, predictionReason = PredictionReason.UNRESOLVED,
            ),
        )
        composeRule.onNodeWithText(context.getString(R.string.prediction_none)).assertIsDisplayed()
    }

    @Test
    fun beforeCalibrationSwitch_onlyAppearsOnACalibrationDay() {
        val title = context.getString(R.string.add_before_calibration)
        show(
            startExpanded = true,
            initial = baseState().copy(sameDayCalibration = SameDayCalibration(checkpoints = listOf(1_700_000_100_000L))),
        )
        composeRule.onNodeWithText(title).performScrollTo().performClick()
        assertEquals(listOf(true), actions.beforeCalibration)
    }

    @Test
    fun beforeCalibrationSwitch_isHiddenOtherwise() {
        show(startExpanded = true)
        composeRule.onNodeWithText(context.getString(R.string.add_before_calibration)).assertDoesNotExist()
    }

    @Test
    fun confirmButton_savesAndDismissButton_ignores() {
        show()
        composeRule.onNodeWithTag(QuickAddTestTags.SAVE).performClick()
        assertEquals(1, actions.saves)
        composeRule.onNodeWithTag(QuickAddTestTags.DISMISS).performClick()
        assertEquals(1, actions.dismisses)
    }
}
