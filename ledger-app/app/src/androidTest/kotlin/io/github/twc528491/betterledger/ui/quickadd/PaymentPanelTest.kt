package io.github.twc528491.betterledger.ui.quickadd

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.Ledger
import io.github.twc528491.betterledger.domain.model.Merchant
import io.github.twc528491.betterledger.domain.model.PendingPayment
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.domain.prediction.PredictionReason
import io.github.twc528491.betterledger.domain.sensing.ParsedPaymentEvent
import io.github.twc528491.betterledger.domain.sensing.PaymentEventFlag
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import io.github.twc528491.betterledger.util.UiText
import io.github.twc528491.betterledger.util.UserFacingException
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PaymentPanelTest {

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

    private val wallet = Account("acc-bank", "储蓄卡", AccountType.BANK, "CNY", 0L, 1L, 1L, 1L, false)

    /** 记录调用并像真实编辑器一样更新状态的假实现。 */
    private class FakeActions(
        private val read: () -> QuickAddUiState,
        private val onState: ((QuickAddUiState) -> QuickAddUiState) -> Unit,
    ) : QuickAddActions {
        val calls = mutableListOf<String>()
        override val current: QuickAddUiState get() = read()
        override fun selectLedger(newLedgerId: String) { calls += "ledger $newLedgerId" }
        override fun setType(type: TransactionType) {
            calls += "type $type"
            onState { it.copy(type = type) }
        }
        override fun setAmountText(raw: String) { onState { it.copy(amountText = raw) } }
        override fun setAccountId(id: String?) { onState { it.copy(accountId = id) } }
        override fun setTargetAccountId(id: String?) { onState { it.copy(targetAccountId = id) } }
        override fun swapAccounts() { onState { it.copy(accountId = it.targetAccountId, targetAccountId = it.accountId) } }
        override fun restoreAmount() { onState { it.copy(amountText = "25.00") } }
        override fun undoRecord() = Unit
        override fun undoDismiss() = Unit
        private fun pick(id: String) {
            calls += "pick $id"
            onState { it.copy(categoryId = id, isCategoryPredicted = false) }
        }
        override fun selectPrimaryCategory(rootId: String) = pick(rootId)
        override fun selectSecondaryCategory(categoryId: String) = pick(categoryId)
        override fun setMerchantText(text: String) { onState { it.copy(merchantText = text) } }
        override fun clearMerchant() = Unit
        override fun pickExistingMerchant(merchantId: String) = Unit
        override fun addMerchant(name: String, onDone: (Result<Unit>) -> Unit) = Unit
        override fun setSelectedTagIds(ids: Set<String>) { onState { it.copy(selectedTagIds = ids) } }
        var tagResult: Result<Unit> = Result.success(Unit)
        override fun addTag(name: String, onDone: (Result<Unit>) -> Unit) { calls += "tag $name"; onDone(tagResult) }
        override fun setNote(note: String) { onState { it.copy(note = note) } }
        override fun setTime(ms: Long) { onState { it.copy(time = ms) } }
        override fun confirmMoveAccountStart() = Unit
        override fun dismissMoveAccountStart() = Unit
        override fun dismissPayment() { calls += "ignore" }
        override fun save(moveAccountStart: Boolean) { calls += if (moveAccountStart) "save early" else "save" }
    }

    private lateinit var actions: FakeActions
    private lateinit var view: PanelView
    private var state by mutableStateOf(QuickAddUiState())
    private var closes = 0

    /** 不为空时界面一直拿着这份旧状态，相当于按键之后还没来得及重组。 */
    private var stale by mutableStateOf<QuickAddUiState?>(null)

    private fun show(initial: QuickAddUiState = baseState(), isFull: Boolean = false, mode: ThemeMode = ThemeMode.LIGHT) {
        state = initial
        view = PanelView().apply { this.isFull = isFull }
        actions = FakeActions({ state }) { update -> state = update(state) }
        composeRule.setContent {
            val density = LocalDensity.current.density
            val stage = remember { PanelStage(density).apply { jumpTo(StageRoute.SINK, isOpen = true) } }
            LedgerTheme(mode = mode) {
                QuickAddContent(stage, remember { StageCover() }, stale ?: state, view, actions, onClose = { closes++ })
            }
        }
        composeRule.waitForIdle()
    }

    private fun tag(tag: String) = composeRule.onNodeWithTag(tag)
    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(context.getString(id, *args))

    /** 面板不在 Surface 里，图标的默认颜色曾经在深色下是黑的。 */
    @Test
    fun dark_theCloseIconIsBright() {
        show(mode = ThemeMode.DARK)
        val pixels = tag(QuickAddTestTags.CLOSE).captureToImage().toPixelMap()
        val brightest = (0 until pixels.width).maxOf { x -> (0 until pixels.height).maxOf { y -> pixels[x, y].luminance() } }
        assertTrue("最亮 $brightest", brightest > 0.5f)
    }

    @Test
    fun panel_isAnchoredAtBottom() {
        show()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val card = tag(QuickAddTestTags.CARD).fetchSemanticsNode().boundsInRoot
        assertEquals(root.bottom, card.bottom, 1f)
        assertTrue("面板应在屏幕下部（top=${card.top}, 屏高=${root.height}）", card.top > root.height * 0.3f)
    }

    @Test
    fun compact_showsEssentials_andHidesDetails() {
        show()
        tag(QuickAddTestTags.AMOUNT).assertIsDisplayed()
        tag(QuickAddTestTags.quickPick("c-food")).assertIsSelected()
        tag(QuickAddTestTags.quickPick("c-transit")).assertIsDisplayed()
        tag(QuickAddTestTags.SAVE).assertIsDisplayed()
        tag(QuickAddTestTags.DISMISS).assertIsDisplayed()
        tag(QuickAddTestTags.ADVANCED).assertDoesNotExist()
        text(R.string.add_field_note).assertDoesNotExist()
        // 转账、收入只在全版里换。
        text(R.string.type_transfer).assertDoesNotExist()
    }

    @Test
    fun detailsEntry_growsTheSamePanel() {
        show()
        tag(QuickAddTestTags.EXPAND_TOGGLE).performClick()
        composeRule.waitForIdle()
        tag(QuickAddTestTags.ADVANCED).assertExists()
        text(R.string.add_field_tags).assertExists()
        text(R.string.type_transfer).assertIsDisplayed()
        tag(QuickAddTestTags.quickPick("c-food")).assertIsSelected()
        tag(QuickAddTestTags.EXPAND_TOGGLE).assertDoesNotExist()
    }

    @Test
    fun pickingACategory_onlySelects() {
        show()
        text(R.string.panel_reason_amount_time).assertIsDisplayed()
        tag(QuickAddTestTags.quickPick("c-transit")).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("pick c-transit"), actions.calls)
        tag(QuickAddTestTags.quickPick("c-transit")).assertIsSelected()
        text(R.string.panel_reason_amount_time).assertDoesNotExist()
    }

    @Test
    fun childCandidate_isShownByLeafName_andPicksTheChild() {
        show(baseState().copy(candidateCategories = listOf(food, coffee, transit)))
        composeRule.onAllNodesWithText("咖啡").assertCountEquals(1)
        tag(QuickAddTestTags.quickPick("c-coffee")).performClick()
        assertEquals(listOf("pick c-coffee"), actions.calls)
        composeRule.onNodeWithText("餐饮 / 咖啡").assertIsDisplayed()
    }

    @Test
    fun allCategories_replaceTheMiddle_andComeBackAfterPicking() {
        show()
        tag(QuickAddTestTags.ALL_CATEGORIES).performClick()
        composeRule.waitForIdle()
        tag(QuickAddTestTags.quickPick("c-food")).assertDoesNotExist()
        tag(QuickAddTestTags.SAVE).assertIsDisplayed()
        tag(QuickAddTestTags.category("c-coffee")).performClick()
        composeRule.waitForIdle()
        assertEquals(PanelPage.HOME, view.page)
        assertEquals("c-coffee", state.categoryId)
    }

    @Test
    fun missingCategory_isAskedFor_andNothingIsSaved() {
        show(baseState().copy(categoryId = null, isCategoryPredicted = false, predictionReason = PredictionReason.UNRESOLVED))
        text(R.string.panel_choose_category).assertIsDisplayed()
        tag(QuickAddTestTags.SAVE).assertTextEquals(context.getString(R.string.panel_need_category)).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(emptyList<String>(), actions.calls)
    }

    @Test
    fun recordAndIgnore() {
        show()
        tag(QuickAddTestTags.SAVE).performClick()
        tag(QuickAddTestTags.DISMISS).performClick()
        assertEquals(listOf("save", "ignore"), actions.calls)
        tag(QuickAddTestTags.CLOSE).performClick()
        assertEquals(1, closes)
    }

    @Test
    fun keypad_replacesTheAmount_andOffersTheOriginal() {
        show()
        tag(QuickAddTestTags.AMOUNT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("7").performClick()
        composeRule.onNodeWithText("8").performClick()
        assertEquals("78", state.amountText)
        composeRule.onNodeWithText(context.getString(R.string.action_done)).performClick()
        composeRule.waitForIdle()
        assertEquals("78.00", state.amountText)
        assertEquals(PanelPage.HOME, view.page)
        tag(QuickAddTestTags.RESTORE).performClick()
        assertEquals("25.00", state.amountText)
    }

    @Test
    fun emptiedAmount_goesBackToTheOriginal() {
        show()
        tag(QuickAddTestTags.AMOUNT).performClick()
        composeRule.onNodeWithText("0").performClick()
        composeRule.onNodeWithText(context.getString(R.string.action_done)).performClick()
        assertEquals("25.00", state.amountText)
    }

    @Test
    fun transfer_needsATarget_thenSwaps() {
        show(baseState().copy(type = TransactionType.TRANSFER, accounts = listOf(account, wallet)), isFull = true)
        tag(QuickAddTestTags.SAVE).assertTextEquals(context.getString(R.string.panel_need_to))
        composeRule.onAllNodesWithText("储蓄卡")[1].performClick()
        composeRule.waitForIdle()
        assertEquals("acc-bank", state.targetAccountId)
        tag(QuickAddTestTags.SAVE).assertTextEquals(context.getString(R.string.panel_record))
        tag(QuickAddTestTags.SWAP).performClick()
        assertEquals("acc-bank" to "acc-wx", state.accountId to state.targetAccountId)
    }

    @Test
    fun suspectedDuplicate_asksWhichItIs() {
        show(baseState().copy(payment = payment.copy(flags = setOf(PaymentEventFlag.SUSPECTED_DUPLICATE.name))))
        text(R.string.panel_notice_duplicate).assertIsDisplayed()
        tag(QuickAddTestTags.SAVE).assertTextEquals(context.getString(R.string.panel_record_two))
        tag(QuickAddTestTags.DISMISS).assertTextEquals(context.getString(R.string.panel_ignore_same))
    }

    @Test
    fun accountStartingLater_isExplainedInline() {
        show(baseState().copy(accounts = listOf(account.copy(initialBalanceTime = 1_700_600_000_000L))))
        tag(QuickAddTestTags.MESSAGE).assertIsDisplayed()
        tag(QuickAddTestTags.SAVE).assertTextEquals(context.getString(R.string.panel_start_later_record)).performClick()
        assertEquals(listOf("save early"), actions.calls)
    }

    @Test
    fun failedSave_keepsEverything_andOffersRetry() {
        show(baseState().copy(error = UiText.res(R.string.panel_not_saved), isSaveError = true))
        text(R.string.panel_not_saved).assertIsDisplayed()
        tag(QuickAddTestTags.SAVE).assertTextEquals(context.getString(R.string.panel_retry)).performClick()
        assertEquals(listOf("save"), actions.calls)
    }

    @Test
    fun noAccounts_offersToAddOne() {
        show(baseState().copy(accounts = emptyList(), accountId = null))
        text(R.string.panel_no_accounts).assertIsDisplayed()
        text(R.string.panel_new_account).assertIsDisplayed()
        tag(QuickAddTestTags.SAVE).assertTextEquals(context.getString(R.string.panel_need_account))
    }

    @Test
    fun handledNotFoundAndFailed_eachSayOneThing() {
        show(QuickAddUiState(loading = false, alreadyHandled = true, payment = payment))
        text(R.string.panel_handled, "¥25.00").assertIsDisplayed()
        state = QuickAddUiState(loading = false, notFound = true)
        composeRule.waitForIdle()
        text(R.string.panel_not_found).assertIsDisplayed()
        state = QuickAddUiState(loading = false, error = UiText.res(R.string.add_error_load_failed))
        composeRule.waitForIdle()
        text(R.string.add_error_load_failed).assertIsDisplayed()
        text(R.string.panel_retry).assertIsDisplayed()
        tag(QuickAddTestTags.SAVE).assertDoesNotExist()
    }

    @Test
    fun securityLock_showsNoKnownMerchants() {
        val shop = Merchant("m1", "l1", "街角面馆", 1L, false)
        show(baseState().copy(blindMode = true, merchants = emptyList(), merchantText = "某店"), isFull = true)
        view.openText(PanelText.MERCHANT)
        composeRule.waitForIdle()
        text(R.string.quick_add_blind_mode_merchant_hint).assertIsDisplayed()
        text(R.string.panel_used_merchants).assertDoesNotExist()
        state = state.copy(blindMode = false, merchants = listOf(shop))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("街角面馆").assertIsDisplayed()
    }

    @Test
    fun aTagThatCannotBeCreated_isExplained_andNothingIsRecorded() {
        show(isFull = true)
        actions.tagResult = Result.failure(UserFacingException(R.string.err_tag_duplicate))
        view.openText(PanelText.NEW_TAG)
        view.newTag = "旅行"
        composeRule.waitForIdle()
        tag(QuickAddTestTags.SAVE).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(listOf("tag 旅行"), actions.calls)
        text(R.string.err_tag_duplicate).assertIsDisplayed()
        assertEquals(PanelPage.TEXT, view.page)
        actions.tagResult = Result.success(Unit)
        tag(QuickAddTestTags.SAVE).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("save", actions.calls.last())
    }

    @Test
    fun anErrorThatIsNotFromSaving_doesNotSayRetry() {
        show(baseState().copy(error = UiText.res(R.string.add_error_load_failed)))
        tag(QuickAddTestTags.SAVE).assertTextEquals(context.getString(R.string.panel_record))
    }

    /** 选中的在很下面：打开时滚到它，之后可以滑回顶上。 */
    @Test
    fun allCategories_scrollToTheSelectionOnlyOnce() {
        val many = (1..60).map { Category("m$it", "l1", "分类$it", CategoryType.EXPENSE, null, it, false) }
        show(baseState().copy(expenseCategories = many, candidateCategories = many.take(5), categoryId = "m60"))
        tag(QuickAddTestTags.ALL_CATEGORIES).performClick()
        composeRule.waitForIdle()
        tag(QuickAddTestTags.category("m60")).assertIsDisplayed()
        repeat(6) { tag(QuickAddTestTags.CARD).performTouchInput { swipeDown(centerY, bottom - 1f) } }
        composeRule.waitForIdle()
        tag(QuickAddTestTags.category("m1")).assertIsDisplayed()
    }

    private fun showLandscape(keyboard: Int, open: PanelView.() -> Unit) {
        // 账单早于账户初始时间：主面板上有一行说明，不能挤掉按键和输入栏。
        state = baseState().copy(accounts = listOf(account.copy(initialBalanceTime = 1_700_600_000_000L)))
        view = PanelView().apply { isFull = true; open() }
        actions = FakeActions({ state }) { update -> state = update(state) }
        composeRule.setContent {
            val density = LocalDensity.current.density
            val stage = remember { PanelStage(density).apply { jumpTo(StageRoute.SINK, isOpen = true) } }
            LedgerTheme(mode = ThemeMode.LIGHT) {
                Box(Modifier.requiredSize(400.dp, 360.dp)) {
                    PanelWindow(stage, remember { StageCover() }, state, view, actions, isIgnored = false, navigationBar = 0, waiting = 0) { width, height ->
                        PanelSurroundings(width = width, screenHeight = height, navigationBar = 0.dp, keyboard = keyboard.dp)
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun landscape_theFieldBeingTypedStaysAboveTheKeyboard() {
        showLandscape(keyboard = 200) { openText(PanelText.NOTE) }
        val card = tag(QuickAddTestTags.CARD).fetchSemanticsNode().boundsInRoot
        val field = composeRule.onNodeWithContentDescription(context.getString(R.string.add_field_note)).fetchSemanticsNode().boundsInRoot
        val density = context.resources.displayMetrics.density
        assertTrue("高 ${field.height}", field.height > 14 * density)
        assertTrue("输入栏在键盘后面", field.bottom <= card.bottom - 200 * density + 1)
    }

    @Test
    fun landscape_everyKeyIsLargeEnough() {
        showLandscape(keyboard = 0) { openPage(PanelPage.AMOUNT) }
        val card = tag(QuickAddTestTags.CARD).fetchSemanticsNode().boundsInRoot
        val zero = composeRule.onNodeWithText("0").fetchSemanticsNode().boundsInRoot
        val density = context.resources.displayMetrics.density
        assertTrue("高 ${zero.height}", zero.height >= 40 * density - 1)
        assertTrue(zero.bottom <= card.bottom)
    }

    /** 悬浮窗换到记账页：用同一份 [PanelView] 重新排一遍，日期和分类页都停在原处。 */
    @Test
    fun handingOver_keepsScrollPositions() {
        val many = (1..60).map { Category("m$it", "l1", "分类$it", CategoryType.EXPENSE, null, it, false) }
        state = baseState().copy(
            expenseCategories = many, candidateCategories = many.take(5), categoryId = "m60", time = System.currentTimeMillis(),
        )
        view = PanelView().apply { isFull = true }
        actions = FakeActions({ state }) { update -> state = update(state) }
        var window by mutableStateOf(0)
        composeRule.setContent {
            val density = LocalDensity.current.density
            androidx.compose.runtime.key(window) {
                val stage = remember { PanelStage(density).apply { jumpTo(StageRoute.SINK, isOpen = true) } }
                LedgerTheme(mode = ThemeMode.LIGHT) { QuickAddContent(stage, remember { StageCover() }, state, view, actions, onClose = {}) }
            }
        }
        val today = context.getString(R.string.label_today)
        fun left() = composeRule.onNodeWithContentDescription(today, substring = true).fetchSemanticsNode().boundsInRoot.left
        composeRule.waitForIdle()
        val before = left()
        window++
        composeRule.waitForIdle()
        assertEquals(before, left(), 1f)

        view.openPage(PanelPage.CATEGORIES)
        composeRule.waitForIdle()
        fun top() = tag(QuickAddTestTags.category("m60")).fetchSemanticsNode().boundsInRoot.top
        val at = top()
        window++
        composeRule.waitForIdle()
        assertEquals(at, top(), 1f)
    }

    /** 连按之后马上记账，界面还没重组：数字一个都不能丢，记下的必须是新金额。 */
    @Test
    fun keysPressedBeforeRecomposition_areAllRecorded() {
        show()
        tag(QuickAddTestTags.AMOUNT).performClick()
        composeRule.waitForIdle()
        stale = state
        composeRule.onNodeWithText("1").performClick()
        composeRule.onNodeWithText("2").performClick()
        assertEquals("12", state.amountText)
        tag(QuickAddTestTags.SAVE).performClick()
        assertEquals("12.00", state.amountText)
        assertEquals(listOf("save"), actions.calls)
    }

    /** 两根手指先后抬起：点了“完成”，键盘还没消失时又按到数字，金额不能被换掉。 */
    @Test
    fun aKeyAfterLeavingTheKeypad_isIgnored() {
        show()
        tag(QuickAddTestTags.AMOUNT).performClick()
        composeRule.onNodeWithText("1").performClick()
        composeRule.onNodeWithText("2").performClick()
        composeRule.runOnIdle {
            leaveAmount(view, actions)
            pressAmount(view, actions, "5")
        }
        assertEquals("12.00", state.amountText)
    }

    /** 界面上还写着“记账”，其实刚把金额删空：不能记。 */
    @Test
    fun anAmountEmptiedBeforeRecomposition_isNotRecorded() {
        show()
        tag(QuickAddTestTags.AMOUNT).performClick()
        composeRule.waitForIdle()
        stale = state
        composeRule.onNodeWithText("0").performClick()
        tag(QuickAddTestTags.SAVE).performClick()
        assertEquals("0", state.amountText)
        assertEquals(emptyList<String>(), actions.calls)
    }

    /** 同意提前的是写在界面上的那几个账户；刚换了账户还没显示出来，不能直接提前。 */
    @Test
    fun anAccountChangedBeforeRecomposition_isNotMovedEarly() {
        val later = account.copy(initialBalanceTime = 1_700_600_000_000L)
        show(baseState().copy(accounts = listOf(later, wallet.copy(initialBalanceTime = 1_700_600_000_000L))))
        stale = state
        state = state.copy(accountId = wallet.id)
        tag(QuickAddTestTags.SAVE).performClick()
        assertEquals(listOf("save"), actions.calls)
    }

    @Test
    fun tagsPickedBeforeRecomposition_areAllKept() {
        val tags = listOf("旅行", "公司").map { io.github.twc528491.betterledger.domain.model.Tag(it, "l1", it, 1L, false) }
        show(baseState().copy(tags = tags), isFull = true)
        view.openPage(PanelPage.TAGS)
        composeRule.waitForIdle()
        stale = state
        tags.forEach { composeRule.onNodeWithText(it.name).performClick() }
        assertEquals(setOf("旅行", "公司"), state.selectedTagIds)
    }

    @Test
    fun restoring_isReadOutWithTheAmountOnly() {
        show(baseState().copy(amountText = "30.00"))
        val described = tag(QuickAddTestTags.RESTORE).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        assertEquals(context.getString(R.string.panel_restore_cd, "25.00"), described)
        assertFalse(described, context.getString(R.string.panel_original, "") .trim() in described.replace(context.getString(R.string.panel_restore_cd, ""), ""))
    }

    /** 200% 字号：左右两边的按钮仍有 44dp，文字没有被截断。 */
    private fun checkLargeText(locale: Locale, width: Int, isFull: Boolean, waiting: Int = 0, open: PanelView.() -> Unit = {}, check: (android.content.Context) -> Unit) {
        val config = android.content.res.Configuration(context.resources.configuration).apply { setLocale(locale); fontScale = 2f }
        val localized = context.createConfigurationContext(config)
        composeRule.runOnUiThread {
            state = baseState()
            view = PanelView().apply { this.isFull = isFull; open() }
            actions = FakeActions({ state }) { update -> state = update(state) }
            large = Large(localized, config, width, waiting)
        }
        composeRule.waitForIdle()
        if (InstrumentationRegistry.getArguments().getString("shots") != null) {
            val image = tag(QuickAddTestTags.CARD).captureToImage().asAndroidBitmap()
            java.io.File(context.getExternalFilesDir(null), "large-${locale.language}-$width-${view.page}-$isFull.png").outputStream()
                .use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
        }
        check(localized)
        val texts = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
        val header = 116 * context.resources.displayMetrics.density
        val top = tag(QuickAddTestTags.CARD).fetchSemanticsNode().boundsInRoot.top
        texts.filter { it.boundsInRoot.top < top + header }.forEach { node ->
            val text = node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text.orEmpty()
            val result = ArrayList<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.first()
            if (text.isNotEmpty() && text !in OPTIONAL) assertEquals("$locale $width：“$text”被截断", text.length, result.getLineEnd(0))
        }
    }

    private class Large(val context: android.content.Context, val config: android.content.res.Configuration, val width: Int, val waiting: Int)

    private var large by mutableStateOf<Large?>(null)

    private fun showLargeText() = composeRule.setContent {
        val now = large ?: return@setContent
        val density = LocalDensity.current.density
        CompositionLocalProvider(
            LocalContext provides now.context, LocalConfiguration provides now.config, LocalDensity provides Density(density, 2f),
        ) {
            androidx.compose.runtime.key(now) {
                val stage = remember { PanelStage(density).apply { jumpTo(StageRoute.SINK, isOpen = true) } }
                LedgerTheme(mode = ThemeMode.LIGHT) {
                    Box(Modifier.requiredSize(now.width.dp, 760.dp)) {
                        PanelWindow(stage, remember { StageCover() }, state, view, actions, isIgnored = false, navigationBar = 0, waiting = 0) { width, height ->
                            PanelSurroundings(width = width, screenHeight = height, navigationBar = 0.dp, waiting = now.waiting)
                        }
                    }
                }
            }
        }
    }

    private fun assertWide(node: androidx.compose.ui.test.SemanticsNodeInteraction, what: String) {
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val card = tag(QuickAddTestTags.CARD).fetchSemanticsNode().boundsInRoot
        val density = context.resources.displayMetrics.density
        assertTrue("$what 宽 ${bounds.width / density}", bounds.width >= 44 * density - 1)
        assertTrue("$what 超出面板", bounds.left >= card.left - 1 && bounds.right <= card.right + 1)
    }

    @Test
    fun largeText_theCloseButtonKeepsItsWidth() {
        showLargeText()
        for (locale in listOf(Locale.ENGLISH, Locale.SIMPLIFIED_CHINESE)) for (width in listOf(320, 360, 411)) {
            checkLargeText(locale, width, isFull = true) { c ->
                assertWide(tag(QuickAddTestTags.CLOSE), "$locale $width 关闭")
                listOf(R.string.type_expense, R.string.type_income, R.string.type_transfer).forEach {
                    composeRule.onNodeWithText(c.getString(it)).assertIsDisplayed()
                }
            }
            checkLargeText(locale, width, isFull = false, waiting = 12) { assertWide(tag(QuickAddTestTags.CLOSE), "$locale $width 简版关闭") }
        }
    }

    @Test
    fun largeText_theMonthArrowsKeepTheirWidth() {
        showLargeText()
        for (locale in listOf(Locale.ENGLISH, Locale.SIMPLIFIED_CHINESE)) for (width in listOf(320, 360, 411)) {
            val open: PanelView.() -> Unit = { openPage(PanelPage.CALENDAR); month = YearMonth.of(2026, 9) }
            checkLargeText(locale, width, isFull = true, open = open) { c ->
                assertWide(composeRule.onNodeWithContentDescription(c.getString(R.string.panel_previous_month)), "$locale $width 上个月")
                assertWide(composeRule.onNodeWithContentDescription(c.getString(R.string.panel_next_month)), "$locale $width 下个月")
                composeRule.onNodeWithText(c.getString(R.string.label_today)).assertIsDisplayed()
            }
        }
    }

    private companion object {
        /** 渠道名和排队数放不下时可以省略。 */
        val OPTIONAL = setOf("微信支付", "WeChat Pay", "还有 12 笔", "12 more")
    }
}
