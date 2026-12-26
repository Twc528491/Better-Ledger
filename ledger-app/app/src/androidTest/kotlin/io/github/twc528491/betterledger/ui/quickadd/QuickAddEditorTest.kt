package io.github.twc528491.betterledger.ui.quickadd

import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.sensing.FormalSignalOutcome
import io.github.twc528491.betterledger.sensing.PaymentNotificationPresenter
import io.github.twc528491.betterledger.sensing.SensingFixture
import io.github.twc528491.betterledger.util.LocaleContext
import io.github.twc528491.betterledger.util.TimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 草稿的编辑、记账与撤销，使用真实数据库，不需要任何窗口。 */
@RunWith(AndroidJUnit4::class)
class QuickAddEditorTest {
    private val fixture = SensingFixture()
    private val editors get() = fixture.coordinator.quickAddEditors

    @Before fun setUp() = fixture.setUp()

    @After fun tearDown() = fixture.tearDown()

    private suspend fun open(id: String): QuickAddEditor = withContext(Dispatchers.Main) { editors.of(id).also { it.loadNow() } }

    private suspend fun QuickAddEditor.edit(block: QuickAddEditor.() -> Unit) = withContext(Dispatchers.Main) { block() }

    private suspend fun QuickAddEditor.await(predicate: (QuickAddUiState) -> Boolean) =
        withTimeout(5_000) { uiState.first(predicate) }

    private suspend fun category(name: String) =
        fixture.db.categoryDao().getByLedger(fixture.ledgerId).first { it.name == name && it.parentId == null }.id

    private suspend fun addSecondAccount() {
        val first = fixture.db.accountDao().getAll().first()
        fixture.db.accountDao().insert(first.copy(id = "second", name = "第二个", createdAt = first.createdAt + 1))
    }

    private suspend fun bills() =
        fixture.transactions.observeByLedger(fixture.ledgerId).first().filter { !it.isDeleted && it.amount != 2_200L }

    @Test
    fun undoingARecordKeepsEveryEdit() = runBlocking {
        fixture.seedHistory()
        val id = fixture.pay()
        val editor = open(id)
        val shopping = category("购物")
        editor.edit { setAmountText("35.5"); selectPrimaryCategory(shopping); setNote("和同事"); save() }
        val recorded = editor.await { it.outcome != null && !it.isSaving }
        val bill = (recorded.outcome as QuickAddOutcome.Recorded).transactionId
        assertEquals(3_550L, fixture.transactions.getById(bill)!!.amount)

        editor.edit { undoRecord() }
        val back = editor.await { it.outcome == null && !it.isSaving }
        assertEquals("35.5", back.amountText)
        assertEquals(shopping, back.categoryId)
        assertEquals("和同事", back.note)
        assertTrue(fixture.transactions.getById(bill)!!.isDeleted)
        assertEquals(PendingPaymentStatus.PENDING, fixture.pending.getById(id)!!.status)

        editor.edit { save() }
        editor.await { it.outcome != null && !it.isSaving }
        assertEquals(1, bills().size)
    }

    @Test
    fun undoingAnIgnoreReturnsToTheDraft() = runBlocking {
        val id = fixture.pay()
        val editor = open(id)
        editor.edit { setNote("留着"); dismissPayment() }
        editor.await { it.outcome == QuickAddOutcome.Ignored && !it.isSaving }
        assertEquals(PendingPaymentStatus.DISMISSED, fixture.pending.getById(id)!!.status)
        editor.edit { undoDismiss() }
        assertEquals("留着", editor.await { it.outcome == null && !it.isSaving }.note)
        assertEquals(PendingPaymentStatus.PENDING, fixture.pending.getById(id)!!.status)
    }

    @Test
    fun handledElsewhereIsReportedInsteadOfRecordingAgain() = runBlocking {
        fixture.seedHistory()
        val id = fixture.pay()
        val editor = open(id)
        fixture.coordinator.handleQuickConfirmAction(id)
        editor.edit { setAmountText("40"); save() }
        assertNull(editor.await { it.alreadyHandled }.outcome)
        assertEquals(0, bills().size)
    }

    @Test
    fun newInformationOnlyUpdatesUntouchedFields() = runBlocking {
        fixture.seedHistory()
        val id = fixture.pay()
        val editor = open(id)
        val before = editor.uiState.value
        val shopping = category("购物")
        editor.edit { selectPrimaryCategory(shopping); setAmountText("30") }
        val payment = fixture.pending.getById(id)!!
        fixture.pending.updateIfPending(
            payment.copy(rawMerchant = "街角小店", predictedCategoryId = category("交通"), amount = 9_900),
        ).getOrThrow()
        withContext(Dispatchers.Main) { editor.loadNow() }
        val after = editor.uiState.value
        assertEquals("", before.merchantText)
        assertEquals("街角小店", after.merchantText)
        assertEquals(shopping, after.categoryId)
        assertFalse(after.isCategoryPredicted)
        assertEquals("30", after.amountText)
        editor.edit { restoreAmount() }
        assertEquals("99.00", editor.uiState.value.amountText)
    }

    @Test
    fun aChosenCategorySurvivesAMergeThatCannotPredict() = runBlocking {
        fixture.seedHistory()
        val id = fixture.pay("已支付¥60.00")
        val editor = open(id)
        assertNull(editor.uiState.value.categoryId)
        val shopping = category("购物")
        editor.edit { selectPrimaryCategory(shopping) }
        assertEquals(FormalSignalOutcome.CrossSourceMerged(id), fixture.bankSms("60.00"))
        assertNull(fixture.pending.getById(id)!!.predictedCategoryId)
        withContext(Dispatchers.Main) { editor.loadNow() }
        assertEquals(shopping, editor.uiState.value.categoryId)
    }

    @Test
    fun switchingTypeBackRestoresTheCategory_andAccountsCanBeSwapped() = runBlocking {
        fixture.seedHistory()
        addSecondAccount()
        val editor = open(fixture.pay())
        val account = editor.uiState.value.accountId
        editor.edit { setType(TransactionType.TRANSFER); swapAccounts() }
        assertEquals(account, editor.uiState.value.accountId)
        val other = editor.uiState.value.accounts.first { it.id != account }.id
        editor.edit { setTargetAccountId(other); swapAccounts() }
        assertEquals(other, editor.uiState.value.accountId)
        assertEquals(account, editor.uiState.value.targetAccountId)
        editor.edit { setType(TransactionType.EXPENSE) }
        assertEquals(fixture.foodId, editor.uiState.value.categoryId)
        assertTrue(editor.uiState.value.isCategoryPredicted)
    }

    @Test
    fun draftsStayInMemoryOnlyWhenChanged() = runBlocking {
        val id = fixture.pay()
        val editor = open(id)
        withContext(Dispatchers.Main) {
            editors.release(id)
            assertNull(editors.find(id))
            val changed = editors.of(id)
            changed.loadNow()
            changed.setNote("改过")
            editors.release(id)
            assertSame(changed, editors.find(id))
            assertFalse(editor === changed)
        }
    }

    @Test
    fun anAccountWithoutEvidenceIsMarked() = runBlocking {
        assertFalse("只有一个账户时不用核对", open(fixture.pay(key = "only")).uiState.value.isAccountGuessed)
        addSecondAccount()
        val editor = open(fixture.pay("已支付¥31.00"))
        assertTrue(editor.uiState.value.isAccountGuessed)
        editor.edit { setAccountId(uiState.value.accountId) }
        assertFalse(editor.uiState.value.isAccountGuessed)
        assertNotNull(editor.uiState.value.accountId)
    }

    @Test
    fun withTheSecurityLockNoExistingMerchantIsLoaded() = runBlocking {
        val before = fixture.settings.securityLockEnabled.first()
        try {
            fixture.settings.setSecurityLockEnabled(true)
            fixture.db.merchantDao().insert(
                io.github.twc528491.betterledger.data.local.entity.MerchantEntity(
                    "m", fixture.ledgerId, "旧商家", TimeUtils.now(), false,
                ),
            )
            val state = open(fixture.pay()).uiState.value
            assertTrue(state.blindMode)
            assertTrue(state.merchants.isEmpty() && state.merchantOptions.isEmpty())
            assertNull(state.merchantId)
        } finally {
            fixture.settings.setSecurityLockEnabled(before)
        }
    }

    @Test
    fun aNewTagIsSelectedAndRecorded() = runBlocking {
        fixture.seedHistory()
        val editor = open(fixture.pay())
        editor.edit { addTag("出差") { save() } }
        val recorded = editor.await { it.outcome != null && !it.isSaving }.outcome as QuickAddOutcome.Recorded
        val tag = editor.uiState.value.tags.single { it.name == "出差" }
        assertEquals(listOf(tag.id), fixture.transactions.getTagIds(recorded.transactionId))
    }

    @Test
    fun switchingToTransferAndBackKeepsTheMerchant() = runBlocking {
        fixture.seedHistory()
        val editor = open(fixture.pay())
        editor.edit { setMerchantText("街角小店"); setType(TransactionType.TRANSFER); setType(TransactionType.EXPENSE) }
        assertEquals("街角小店", editor.uiState.value.merchantText)
    }

    @Test
    fun theRecognisedMerchantSurvivesARereadWhileInTransfer() = runBlocking {
        fixture.seedHistory()
        val id = fixture.pay()
        fixture.pending.updateIfPending(fixture.pending.getById(id)!!.copy(rawMerchant = "街角小店")).getOrThrow()
        val editor = open(id)
        editor.edit { setType(TransactionType.TRANSFER) }
        withContext(Dispatchers.Main) { editor.loadNow() }
        assertEquals(TransactionType.TRANSFER, editor.uiState.value.type)
        editor.edit { setType(TransactionType.EXPENSE) }
        assertEquals("街角小店", editor.uiState.value.merchantText)
    }

    /** 与银行短信合并时会重新读取；读取途中改的内容和刚记好的结果都不能被盖掉。 */
    @Test
    fun reloadingNeverOverwritesWhatHappenedMeanwhile() = runBlocking {
        fixture.seedHistory()
        val editor = open(fixture.pay())
        withContext(Dispatchers.Main) {
            val reload = editor.load()
            editor.setAmountText("18")
            editor.setNote("路上改的")
            editor.setType(TransactionType.INCOME)
            assertTrue("应当还在读取", reload.isActive)
            reload.join()
        }
        val after = editor.uiState.value
        assertEquals(listOf("18", "路上改的", TransactionType.INCOME), listOf(after.amountText, after.note, after.type))
        editor.edit { setType(TransactionType.EXPENSE) }
        withContext(Dispatchers.Main) {
            val reload = editor.load()
            editor.save()
            reload.join()
        }
        assertTrue(editor.await { !it.isSaving }.outcome is QuickAddOutcome.Recorded)
        assertEquals(1, bills().size)
    }

    @Test
    fun undoingFromTheResultNotificationKeepsEveryEdit() = runBlocking {
        fixture.seedHistory()
        val id = fixture.pay()
        val own = fixture.coordinator.quickAddEditors
        val editor = withContext(Dispatchers.Main) { own.of(id).also { it.loadNow() } }
        editor.edit { setAmountText("18"); setNote("和同事"); save() }
        val outcome = editor.await { it.outcome != null && !it.isSaving }.outcome as QuickAddOutcome.Recorded
        withContext(Dispatchers.Main) {
            fixture.coordinator.notifyResult(id, "餐饮", false, outcome)
            own.release(id)
        }
        fixture.coordinator.handleUndoAction(id, outcome.transactionId)
        assertEquals(PendingPaymentStatus.PENDING, fixture.pending.getById(id)!!.status)
        assertTrue(fixture.transactions.getById(outcome.transactionId)!!.isDeleted)
        val reopened = withContext(Dispatchers.Main) { own.of(id).also { it.loadNow() }.uiState.value }
        assertEquals(listOf("18", "和同事", null), listOf(reopened.amountText, reopened.note, reopened.outcome))
    }

    /** 撤销没成功：账单还在，通知和“撤销”也要留着；之后还能再撤一次。 */
    @Test
    fun aFailedUndoKeepsTheResultNotification() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        fixture.seedHistory()
        for (hasDraft in listOf(true, false)) {
            val id = fixture.pay(text = if (hasDraft) "已支付¥31.00" else "已支付¥47.00", key = "k$hasDraft")
            suspend fun title(): String? {
                delay(400)
                return manager.activeNotifications.firstOrNull { it.id == PaymentNotificationPresenter.notificationIdFor(id) }
                    ?.notification?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            }
            val editor = open(id)
            editor.edit { selectPrimaryCategory(fixture.foodId); save() }
            val outcome = editor.await { it.outcome != null && !it.isSaving }.outcome as QuickAddOutcome.Recorded
            withContext(Dispatchers.Main) {
                fixture.coordinator.capsule.interrupt()
                fixture.coordinator.notifyResult(id, "餐饮", false, outcome)
                if (hasDraft) editors.release(id)
            }
            if (!hasDraft) withContext(Dispatchers.Main) { editors.of(id) }
            val shown = title()
            assertEquals(LocaleContext.of(context).getString(R.string.capsule_recorded_to, "餐饮"), shown)

            val sql = fixture.db.openHelper.writableDatabase
            sql.execSQL("CREATE TRIGGER fail_undo BEFORE UPDATE ON `transaction` BEGIN SELECT RAISE(ABORT, 'test'); END")
            fixture.coordinator.handleUndoAction(id, outcome.transactionId)
            assertEquals(shown, title())
            assertFalse(fixture.transactions.getById(outcome.transactionId)!!.isDeleted)
            assertEquals(PendingPaymentStatus.CONFIRMED, fixture.pending.getById(id)!!.status)

            sql.execSQL("DROP TRIGGER fail_undo")
            fixture.coordinator.handleUndoAction(id, outcome.transactionId)
            assertTrue(fixture.transactions.getById(outcome.transactionId)!!.isDeleted)
            assertEquals(PendingPaymentStatus.PENDING, fixture.pending.getById(id)!!.status)
            assertNotEquals("撤销后换成待确认的通知", shown, title())
            manager.cancel(PaymentNotificationPresenter.notificationIdFor(id))
        }
    }
}
