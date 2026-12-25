package io.github.twc528491.betterledger.sensing.capsule

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.sensing.PaymentNotificationKind
import io.github.twc528491.betterledger.sensing.SensingFixture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        val shown = awaitState { it != null }!!
        assertEquals(PaymentNotificationKind.CONFIRM, shown.item.kind)
        assertEquals(foodId, shown.selectedId)
        assertTrue(shown.isPredicted)

        val other = shown.item.choices.first { it.category.id != foodId }.category.id
        onMain { expand(); select(other); record() }
        val recorded = awaitState { it?.phase is CapsulePhase.Recorded }!!
        val transactionId = (recorded.phase as CapsulePhase.Recorded).transactionId
        assertEquals(other, transactions.getById(transactionId)!!.categoryId)
        assertEquals(PendingPaymentStatus.CONFIRMED, statusOf(id))

        onMain { undo() }
        awaitState { it?.phase == CapsulePhase.Collapsed }
        assertTrue(transactions.getById(transactionId)!!.isDeleted)
        assertEquals(PendingPaymentStatus.PENDING, statusOf(id))

        // 撤销后可以重新记账，且只留下一笔正常账单
        onMain { expand(); record() }
        awaitState { it?.phase is CapsulePhase.Recorded }
        assertEquals(PendingPaymentStatus.CONFIRMED, statusOf(id))
        assertEquals(4, transactions.observeByLedger(ledgerId).first().count { !it.isDeleted })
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

    @Test
    fun suspectedDuplicateCannotBeRecordedDirectly() = runBlocking {
        seedHistory()
        pay(key = "k1")
        awaitState { it != null }
        onMain { swipeAway() }
        val second = pay(key = "k2")
        val shown = awaitState { it?.item?.paymentId == second }!!
        assertTrue(shown.needsReview)
        assertFalse(shown.canRecord)
        onMain { expand(); record() }
        assertEquals(PendingPaymentStatus.PENDING, statusOf(second))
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
