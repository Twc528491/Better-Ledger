package io.github.twc528491.betterledger.ui.quickadd

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.sensing.SensingFixture
import io.github.twc528491.betterledger.util.TimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
