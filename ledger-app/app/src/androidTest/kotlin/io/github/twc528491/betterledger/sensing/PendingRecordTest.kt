package io.github.twc528491.betterledger.sensing

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.twc528491.betterledger.data.repository.TransactionDraft
import io.github.twc528491.betterledger.domain.model.PendingPaymentStatus
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.util.TimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 同一笔付款不论从哪里、同时点几次，都只留一笔账单；失败时什么都不留。 */
@RunWith(AndroidJUnit4::class)
class PendingRecordTest {
    private val fixture = SensingFixture()
    private val coordinator get() = fixture.coordinator

    @Before fun setUp() = fixture.setUp()

    @After fun tearDown() = fixture.tearDown()

    private suspend fun draft(categoryId: String = fixture.foodId) = TransactionDraft(
        fixture.ledgerId, TransactionType.EXPENSE, 2_300, "CNY", fixture.db.accountDao().getAll().first().id,
        categoryId = categoryId, transactionTime = TimeUtils.now(),
    )

    private suspend fun bills() =
        fixture.transactions.observeByLedger(fixture.ledgerId).first().filter { it.amount != SEEDED }

    private suspend fun statusOf(id: String) = fixture.pending.getById(id)!!.status

    @Test
    fun recordingFromPanelAndNotificationAtOnceLeavesOneBill() = runBlocking {
        fixture.seedHistory()
        repeat(5) { round ->
            // 每轮金额不同，不会被当成重复付款；都在种子账单的上下四分之一内，才有把握预选、能从通知一键记账。
            val id = fixture.pay("已支付¥${24 + round}.00", key = "k$round")
            assertTrue("第 $round 笔不能一键确认", fixture.pending.validateForReview(id)!!.canAutoConfirm)
            val panel = draft()
            listOf(
                async(Dispatchers.IO) { coordinator.recordPending(id, PendingRecord(panel)) },
                async(Dispatchers.IO) { coordinator.handleQuickConfirmAction(id) },
                async(Dispatchers.IO) { coordinator.recordPending(id, PendingRecord(panel)) },
            ).awaitAll()
            assertEquals(round + 1, bills().size)
            assertEquals(PendingPaymentStatus.CONFIRMED, statusOf(id))
        }
    }

    @Test
    fun recordingTwiceReportsAlreadyHandled() = runBlocking {
        fixture.seedHistory()
        val id = fixture.pay()
        assertTrue(coordinator.recordPending(id, PendingRecord(draft())) is PendingRecordResult.Recorded)
        assertEquals(PendingRecordResult.AlreadyHandled, coordinator.recordPending(id, PendingRecord(draft())))
        assertEquals(QuickConfirmResult.AlreadyHandled, coordinator.handleQuickConfirmAction(id))
        assertEquals(1, bills().size)
    }

    @Test
    fun failingToMarkRollsBackBillMerchantAndAccountStart() = runBlocking {
        val id = fixture.pay()
        val account = fixture.db.accountDao().getAll().first()
        fixture.db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER no_mark BEFORE UPDATE OF status ON pending_payment BEGIN SELECT RAISE(ABORT, 'no'); END",
        )
        val early = draft().copy(transactionTime = account.initialBalanceTime - 3 * 86_400_000L)
        val result = coordinator.recordPending(id, PendingRecord(early, merchantText = "小店", moveAccountStart = true))
        assertTrue(result is PendingRecordResult.Failed)
        assertEquals(0, bills().size)
        assertTrue(fixture.db.merchantDao().getByLedger(fixture.ledgerId).isEmpty())
        assertEquals(account.initialBalanceTime, fixture.db.accountDao().getById(account.id)!!.initialBalanceTime)
        assertEquals(PendingPaymentStatus.PENDING, statusOf(id))
    }

    @Test
    fun aMerchantThatCannotBeLinkedDoesNotBlockTheBill() = runBlocking {
        fixture.seedHistory()
        val id = fixture.pay()
        // 归档后的分类仍可入账，但商家不能再归到它下面。
        val food = fixture.db.categoryDao().getById(fixture.foodId)!!
        fixture.db.categoryDao().update(food.copy(isArchived = true))
        val result = coordinator.recordPending(id, PendingRecord(draft(), merchantText = "小店"))
        assertTrue(result is PendingRecordResult.Recorded)
        assertEquals(1, bills().size)
        assertEquals(PendingPaymentStatus.CONFIRMED, statusOf(id))
    }

    @Test
    fun ignoreAndItsUndoCheckTheCurrentStatus() = runBlocking {
        fixture.seedHistory()
        val id = fixture.pay()
        val bill = (coordinator.recordPending(id, PendingRecord(draft())) as PendingRecordResult.Recorded).transactionId
        assertFalse(coordinator.handleDismissAction(id))
        assertTrue(coordinator.reopenPending(id).isFailure)
        assertEquals(emptyList<String>(), coordinator.dismissBatch(listOf(id)).getOrThrow())
        assertEquals(PendingPaymentStatus.CONFIRMED, statusOf(id))

        assertTrue(coordinator.undoConfirmation(id, bill))
        assertTrue(coordinator.handleDismissAction(id))
        // 已忽略的付款不能再走“撤销记账”。
        assertFalse(coordinator.undoConfirmation(id, bill))
        assertEquals(PendingPaymentStatus.DISMISSED, statusOf(id))
        assertTrue(coordinator.reopenPending(id).isSuccess)
        assertEquals(PendingPaymentStatus.PENDING, statusOf(id))
    }

    @Test
    fun undoingABatchIgnoreOnlyReopensThatBatch() = runBlocking {
        fixture.seedHistory()
        val recorded = fixture.pay("已支付¥31.00", key = "a")
        val earlier = fixture.pay("已支付¥32.00", key = "b")
        val first = fixture.pay("已支付¥33.00", key = "c")
        val second = fixture.pay("已支付¥34.00", key = "d")
        coordinator.recordPending(recorded, PendingRecord(draft()))
        assertTrue(coordinator.handleDismissAction(earlier))

        val dismissed = coordinator.dismissBatch(listOf(recorded, earlier, first, second, first)).getOrThrow()
        assertEquals(listOf(first, second), dismissed)
        dismissed.forEach { assertTrue(coordinator.reopenPending(it).isSuccess) }
        assertEquals(PendingPaymentStatus.CONFIRMED, statusOf(recorded))
        assertEquals(PendingPaymentStatus.DISMISSED, statusOf(earlier))
        assertEquals(PendingPaymentStatus.PENDING, statusOf(first))
        assertEquals(PendingPaymentStatus.PENDING, statusOf(second))
    }

    @Test
    fun aBatchIgnoreThatCannotBeWrittenChangesNothing() = runBlocking {
        fixture.seedHistory()
        val ids = listOf(fixture.pay("已支付¥31.00", key = "a"), fixture.pay("已支付¥32.00", key = "b"))
        fixture.db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER no_mark BEFORE UPDATE OF status ON pending_payment BEGIN SELECT RAISE(ABORT, 'no'); END",
        )
        assertTrue(coordinator.dismissBatch(ids).isFailure)
        ids.forEach { assertEquals(PendingPaymentStatus.PENDING, statusOf(it)) }
    }

    @Test
    fun mergingNeverReopensAConfirmedPayment() = runBlocking {
        fixture.seedHistory()
        val id = fixture.pay()
        val stale = fixture.pending.getById(id)!!
        coordinator.recordPending(id, PendingRecord(draft()))
        assertEquals(null, fixture.pending.updateIfPending(stale.copy(channelKey = "bank_card_1234")).getOrThrow())
        assertEquals(PendingPaymentStatus.CONFIRMED, statusOf(id))

        val outcome = fixture.bankSms("22.00")
        assertTrue("$outcome", outcome is FormalSignalOutcome.Created)
        assertEquals(PendingPaymentStatus.CONFIRMED, statusOf(id))
    }

    @Test
    fun anUnsurePredictionLeavesTheCategoryToTheUser() = runBlocking {
        fixture.seedHistory()
        val id = fixture.pay("已支付¥60.00")
        val payment = fixture.pending.getById(id)!!
        assertEquals("LOW", payment.confidenceLevel)
        assertNull(payment.predictedCategoryId)
        assertEquals(
            PaymentNotificationKind.CHOOSE_CATEGORY,
            PaymentNotificationKind.of(fixture.pending.validateForReview(id)!!),
        )
        assertEquals(QuickConfirmResult.RequiresManualReview, coordinator.handleQuickConfirmAction(id))
        assertEquals(PendingPaymentStatus.PENDING, statusOf(id))
        assertEquals(0, bills().size)
    }

    @Test
    fun mergingWithAnUnsurePredictionClearsTheOldOne() = runBlocking {
        fixture.seedHistory()
        val id = fixture.pay("已支付¥60.00")
        fixture.pending.updateIfPending(fixture.pending.getById(id)!!.copy(predictedCategoryId = fixture.foodId)).getOrThrow()
        assertEquals(FormalSignalOutcome.CrossSourceMerged(id), fixture.bankSms("60.00"))
        val merged = fixture.pending.getById(id)!!
        assertEquals("LOW", merged.confidenceLevel)
        assertNull(merged.predictedCategoryId)
    }

    private companion object {
        const val SEEDED = 2_200L
    }
}
