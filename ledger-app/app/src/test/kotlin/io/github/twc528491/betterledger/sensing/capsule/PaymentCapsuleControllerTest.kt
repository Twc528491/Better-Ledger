package io.github.twc528491.betterledger.sensing.capsule

import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.sensing.PaymentNotificationKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PaymentCapsuleControllerTest {

    private class FakeHost : CapsuleHost {
        var showable = true
        var attachWorks = true
        var attached = false
        override fun canShow() = showable
        override fun attach(controller: PaymentCapsuleController) = attachWorks.also { attached = it }
        override fun detach() { attached = false }
    }

    private class FakeActions : CapsuleActions {
        val log = mutableListOf<String>()
        var result: CapsuleRecordResult = CapsuleRecordResult.Recorded("t1")
        var undoWorks = true
        var gate: CompletableDeferred<Unit>? = null
        override suspend fun record(paymentId: String, categoryId: String?): CapsuleRecordResult {
            log += "record $paymentId $categoryId"
            gate?.await()
            return result
        }
        override suspend fun undo(paymentId: String, transactionId: String): Boolean {
            log += "undo $paymentId $transactionId"
            gate?.await()
            return undoWorks
        }
        override suspend fun leaveNotification(paymentId: String, silent: Boolean) {
            log += "notify $paymentId ${if (silent) "silent" else "alert"}"
        }
        override fun openDetails(paymentId: String, chosenCategoryId: String?) { log += "open $paymentId $chosenCategoryId" }
    }

    private val host = FakeHost()
    private val actions = FakeActions()

    private fun choice(id: String) =
        CapsuleChoice(Category(id, "l", id, CategoryType.EXPENSE, null, 0, false), id, "餐饮 / $id")

    private fun item(
        id: String,
        kind: PaymentNotificationKind = PaymentNotificationKind.CONFIRM,
        predicted: String? = "午餐",
    ) = CapsuleItem(
        id, kind, TransactionType.EXPENSE, "¥22.00", "支出 · 微信支付", null,
        listOf(choice("午餐"), choice("晚餐")), predicted,
    )

    private fun TestScope.controller() = PaymentCapsuleController(backgroundScope, host, actions)

    private fun TestScope.wait(ms: Long) { advanceTimeBy(ms); runCurrent() }

    @Test
    fun `不能显示或窗口被拒绝时不接手，由通知负责`() = runTest {
        val c = controller()
        host.showable = false
        assertFalse(c.offer(item("a")))
        host.showable = true
        host.attachWorks = false
        assertFalse(c.offer(item("a")))
        assertNull(c.state.value)
        assertTrue(actions.log.isEmpty())
    }

    @Test
    fun `8 秒没有操作就消失，不算忽略，补一条静音通知`() = runTest {
        val c = controller()
        assertTrue(c.offer(item("a")))
        assertTrue(host.attached)
        wait(7_999)
        assertEquals(CapsulePhase.Collapsed, c.state.value?.phase)
        wait(1)
        assertNull(c.state.value)
        assertFalse(host.attached)
        assertEquals(listOf("notify a silent"), actions.log)
    }

    @Test
    fun `上滑立即收起`() = runTest {
        val c = controller()
        c.offer(item("a"))
        c.swipeAway()
        runCurrent()
        assertNull(c.state.value)
        assertEquals(listOf("notify a silent"), actions.log)
    }

    @Test
    fun `展开期间不计时，点外面缩回后重新计时`() = runTest {
        val c = controller()
        c.offer(item("a"))
        wait(7_000)
        c.expand()
        wait(60_000)
        assertEquals(CapsulePhase.Expanded(), c.state.value?.phase)
        c.collapse()
        wait(7_999)
        assertEquals(CapsulePhase.Collapsed, c.state.value?.phase)
        wait(1)
        assertNull(c.state.value)
    }

    @Test
    fun `点候选只切换选中，记账用选中的分类`() = runTest {
        val c = controller()
        c.offer(item("a"))
        c.expand()
        assertTrue(c.state.value!!.isPredicted)
        c.select("晚餐")
        runCurrent()
        assertTrue(actions.log.isEmpty())
        assertFalse(c.state.value!!.isPredicted)
        c.record()
        c.record()
        runCurrent()
        assertEquals(listOf("record a 晚餐"), actions.log)
        assertEquals(CapsulePhase.Recorded("t1"), c.state.value?.phase)
        // 记账引起的“已处理”回调不会提前关掉撤销提示
        c.onHandled("a")
        wait(2_999)
        assertTrue(host.attached)
        wait(1)
        assertNull(c.state.value)
        assertEquals(1, actions.log.size)
    }

    @Test
    fun `没有选中分类时不能记账`() = runTest {
        val c = controller()
        c.offer(item("a", PaymentNotificationKind.CHOOSE_CATEGORY, predicted = null))
        c.expand()
        c.record()
        runCurrent()
        assertTrue(actions.log.isEmpty())
        c.select("午餐")
        assertTrue(c.state.value!!.canRecord)
        assertFalse(c.state.value!!.isPredicted)
    }

    @Test
    fun `需要核对的付款不能直接记账，只能打开小窗`() = runTest {
        val c = controller()
        c.offer(item("a", PaymentNotificationKind.REVIEW))
        c.expand()
        c.select("晚餐")
        c.record()
        assertEquals("午餐", c.state.value?.selectedId)
        c.openDetails()
        runCurrent()
        assertEquals(listOf("open a null", "notify a silent"), actions.log)
        assertNull(c.state.value)
    }

    @Test
    fun `打开小窗时带上改选的分类，排队的付款静音改留通知`() = runTest {
        val c = controller()
        c.offer(item("a"))
        c.offer(item("b"))
        c.expand()
        c.select("晚餐")
        c.openDetails()
        runCurrent()
        assertNull(c.state.value)
        assertEquals(listOf("open a 晚餐", "notify a silent", "notify b silent"), actions.log)
    }

    @Test
    fun `记账时发现需要核对，就地改为核对状态`() = runTest {
        val c = controller()
        actions.result = CapsuleRecordResult.NeedsReview
        c.offer(item("a"))
        c.expand()
        c.record()
        runCurrent()
        assertTrue(c.state.value!!.needsReview)
        assertEquals(CapsulePhase.Expanded(), c.state.value?.phase)
    }

    @Test
    fun `撤销后回到胶囊，超时仍留通知`() = runTest {
        val c = controller()
        c.offer(item("a"))
        c.expand()
        c.record()
        runCurrent()
        c.undo()
        runCurrent()
        assertEquals(CapsulePhase.Collapsed, c.state.value?.phase)
        wait(8_000)
        assertEquals(listOf("record a 午餐", "undo a t1", "notify a silent"), actions.log)
        assertNull(c.state.value)
    }

    @Test
    fun `撤销失败仍显示已记账`() = runTest {
        val c = controller()
        actions.undoWorks = false
        c.offer(item("a"))
        c.expand()
        c.record()
        runCurrent()
        c.undo()
        runCurrent()
        assertEquals(CapsulePhase.Recorded("t1"), c.state.value?.phase)
        wait(3_000)
        assertNull(c.state.value)
        assertFalse(actions.log.any { it.startsWith("notify") })
    }

    @Test
    fun `多笔依次显示，并写明剩余笔数`() = runTest {
        val c = controller()
        c.offer(item("a"))
        c.offer(item("b"))
        c.offer(item("c"))
        c.offer(item("b"))
        assertEquals(2, c.state.value?.waiting)
        c.onHandled("c")
        assertEquals(1, c.state.value?.waiting)
        c.onHandled("a")
        assertEquals("b", c.state.value?.item?.paymentId)
        assertEquals(0, c.state.value?.waiting)
        wait(8_000)
        assertNull(c.state.value)
        // 在别处处理掉的付款不再发通知
        assertEquals(listOf("notify b silent"), actions.log)
    }

    @Test
    fun `锁屏或横屏时全部改用通知，没显示过的正常提醒`() = runTest {
        val c = controller()
        c.offer(item("a"))
        c.offer(item("b"))
        c.interrupt()
        runCurrent()
        assertNull(c.state.value)
        assertFalse(host.attached)
        assertEquals(listOf("notify a silent", "notify b alert"), actions.log)
        wait(20_000)
        assertEquals(2, actions.log.size)
    }

    @Test
    fun `记账途中被打断，成功则不提醒，需核对则留通知`() = runTest {
        for ((result, expected) in listOf(
            CapsuleRecordResult.Recorded("t1") to listOf("record a 午餐"),
            CapsuleRecordResult.NeedsReview to listOf("record a 午餐", "notify a silent"),
        )) {
            actions.log.clear()
            actions.result = result
            val gate = CompletableDeferred<Unit>().also { actions.gate = it }
            val c = controller()
            c.offer(item("a"))
            c.expand()
            c.record()
            runCurrent()
            c.interrupt()
            gate.complete(Unit)
            runCurrent()
            assertEquals(expected, actions.log)
            assertNull(c.state.value)
        }
    }

    @Test
    fun `同一笔付款有新信息时原地更新，保留用户的选择`() = runTest {
        val c = controller()
        c.offer(item("a"))
        c.expand()
        c.offer(item("a", PaymentNotificationKind.REVIEW, predicted = "晚餐"))
        assertTrue(c.state.value!!.needsReview)
        assertEquals("晚餐", c.state.value?.selectedId)
        assertEquals(CapsulePhase.Expanded(), c.state.value?.phase)

        c.offer(item("a"))
        c.select("晚餐")
        c.offer(item("a"))
        assertEquals("晚餐", c.state.value?.selectedId)
        assertFalse(c.state.value!!.isPredicted)
        assertEquals(0, c.state.value?.waiting)
    }
}
