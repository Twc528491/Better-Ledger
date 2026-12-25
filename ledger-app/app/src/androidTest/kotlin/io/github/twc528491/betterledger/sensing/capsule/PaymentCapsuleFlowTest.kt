package io.github.twc528491.betterledger.sensing.capsule

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.sensing.QuickConfirmResult
import io.github.twc528491.betterledger.sensing.SensingFixture
import io.github.twc528491.betterledger.ui.quickadd.QuickAddOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 从识别付款到胶囊记账、撤销的整条路径，使用真实数据库，窗口用替身。 */
@RunWith(AndroidJUnit4::class)
class PaymentCapsuleFlowTest {

    private val fixture = SensingFixture()
    private val host get() = fixture.host
    private val transactions get() = fixture.transactions
    private val pending get() = fixture.pending
    private val coordinator get() = fixture.coordinator
    private val ledgerId get() = fixture.ledgerId
    private val foodId get() = fixture.foodId

    @Before fun setUp() = fixture.setUp()

    @After fun tearDown() = fixture.tearDown()

    private suspend fun seedHistory() = fixture.seedHistory()
    private suspend fun pay(text: String = "已支付¥22.00", key: String = "k1") = fixture.pay(text, key)

    private suspend fun onMain(block: PaymentCapsuleController.() -> Unit) =
        withContext(Dispatchers.Main) { host.controller!!.block() }

    private suspend fun awaitState(predicate: (CapsuleState?) -> Boolean): CapsuleState? =
        withTimeout(5_000) { host.controller!!.state.first(predicate) }

    private suspend fun statusOf(id: String) = pending.getById(id)!!.status

    @Test
    fun recordingAndUndoingFromTheCapsule() = runBlocking {
        seedHistory()
        val id = pay()
        val payment = awaitState { it != null }!!.payment
        val shown = payment.uiState.value
        assertEquals(foodId, shown.categoryId)
        assertTrue(shown.isCategoryPredicted)

        val other = shown.candidateCategories.first { it.id != foodId }
        onMain {
            expand()
            if (other.parentId == null) payment.actions.selectPrimaryCategory(other.id)
                else payment.actions.selectSecondaryCategory(other.id)
            payment.actions.save()
        }
        awaitState { it?.place == CapsulePlace.RESULT }
        val transactionId = (payment.uiState.value.outcome as QuickAddOutcome.Recorded).transactionId
        assertEquals(other.id, transactions.getById(transactionId)!!.categoryId)
        assertEquals(PendingPaymentStatus.CONFIRMED, statusOf(id))

        onMain { undo() }
        awaitState { it?.place == CapsulePlace.PANEL }
        assertTrue(transactions.getById(transactionId)!!.isDeleted)
        assertEquals(PendingPaymentStatus.PENDING, statusOf(id))
        assertEquals("改过的分类还在", other.id, payment.uiState.value.categoryId)

        // 撤销后可以重新记账，且只留下一笔正常账单
        onMain { payment.actions.save() }
        awaitState { it?.place == CapsulePlace.RESULT }
        assertEquals(PendingPaymentStatus.CONFIRMED, statusOf(id))
        assertEquals(4, transactions.observeByLedger(ledgerId).first().count { !it.isDeleted })
    }

    @Test
    fun ignoringFromThePanelCanBeUndone() = runBlocking {
        seedHistory()
        val id = pay()
        val payment = awaitState { it != null }!!.payment
        onMain {
            expand()
            payment.actions.dismissPayment()
        }
        awaitState { it?.place == CapsulePlace.RESULT }
        assertEquals(PendingPaymentStatus.DISMISSED, statusOf(id))
        onMain { undo() }
        awaitState { it?.place == CapsulePlace.PANEL }
        assertEquals(PendingPaymentStatus.PENDING, statusOf(id))
        assertEquals(3, transactions.observeByLedger(ledgerId).first().size)
    }

    /** 结果通知里的“撤销”与胶囊上的一样。 */
    @Test
    fun undoingFromTheResultNotification() = runBlocking {
        seedHistory()
        val id = pay()
        val payment = awaitState { it != null }!!.payment
        onMain {
            expand()
            payment.actions.save()
        }
        awaitState { it?.place == CapsulePlace.RESULT }
        val transactionId = (payment.uiState.value.outcome as QuickAddOutcome.Recorded).transactionId
        coordinator.handleUndoAction(id, transactionId)
        assertTrue(transactions.getById(transactionId)!!.isDeleted)
        assertEquals(PendingPaymentStatus.PENDING, statusOf(id))
    }

    @Test
    fun dismissingTheCapsuleKeepsThePaymentPending() = runBlocking {
        seedHistory()
        val id = pay()
        awaitState { it != null }
        onMain { swipeAway() }
        awaitState { it == null }
        assertEquals(PendingPaymentStatus.PENDING, statusOf(id))
        assertEquals(3, transactions.observeByLedger(ledgerId).first().size)
    }

    @Test
    fun ignoringElsewhereClosesTheCapsule() = runBlocking {
        seedHistory()
        val id = pay()
        awaitState { it != null }
        coordinator.handleDismissAction(id)
        awaitState { it == null }
        assertEquals(PendingPaymentStatus.DISMISSED, statusOf(id))
    }

    /** 可能重复的付款：胶囊上写待核对，通知按钮不能直接记，用户在面板里看过说明后可以记。 */
    @Test
    fun suspectedDuplicateNeedsADecision() = runBlocking {
        seedHistory()
        pay(key = "k1")
        awaitState { it != null }
        onMain { swipeAway() }
        val second = pay(key = "k2")
        val payment = awaitState { it?.payment?.paymentId == second }!!.payment
        assertTrue(payment.uiState.value.payment!!.isSuspectedDuplicate)
        assertEquals(QuickConfirmResult.RequiresManualReview, coordinator.handleQuickConfirmAction(second))
        assertEquals(PendingPaymentStatus.PENDING, statusOf(second))
        onMain {
            expand()
            payment.actions.save()
        }
        awaitState { it?.place == CapsulePlace.RESULT }
        assertEquals(PendingPaymentStatus.CONFIRMED, statusOf(second))
    }

    @Test
    fun withoutAHostTheCapsuleIsNotUsed() = runBlocking {
        host.showable = false
        val id = pay()
        assertNull(host.controller)
        assertEquals(PendingPaymentStatus.PENDING, statusOf(id))
    }

    @Test
    fun turnedOffMeansNoCapsule() = runBlocking {
        fixture.settings.setPaymentCapsuleEnabled(false)
        pay()
        assertNull(host.controller)
    }
}
