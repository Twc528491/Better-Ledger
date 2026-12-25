package io.github.twc528491.betterledger.sensing.capsule

import io.github.twc528491.betterledger.ui.quickadd.PanelView
import io.github.twc528491.betterledger.ui.quickadd.QuickAddActions
import io.github.twc528491.betterledger.ui.quickadd.QuickAddOutcome
import io.github.twc528491.betterledger.ui.quickadd.QuickAddUiState
import java.lang.reflect.Proxy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PaymentCapsuleControllerTest {

    private class FakeHost : CapsuleHost {
        var showable = true
        var attachWorks = true
        var attached = false
        var from: CapsuleScreen? = null
        override fun canShow() = showable
        override fun attach(controller: PaymentCapsuleController, from: CapsuleScreen?): Boolean {
            this.from = from
            return attachWorks.also { attached = it }
        }
        override fun detach(isImmediate: Boolean) { attached = false }
        /** 为 true 时先不让，等测试调用 [finishYield]。 */
        var holdsYield = false
        var finishYield: () -> Unit = {}
        var stops = 0
        override fun yieldTo(screen: CapsuleScreen, onDone: () -> Unit) {
            if (holdsYield) finishYield = onDone else super.yieldTo(screen, onDone)
        }
        override fun stopYielding() { stops++ }
    }

    private class FakeActions : CapsuleActions {
        val log = mutableListOf<String>()
        val released = mutableListOf<String>()
        override suspend fun leaveNotification(paymentId: String, silent: Boolean) {
            log += "notify $paymentId ${if (silent) "silent" else "alert"}"
        }
        var token = 0
        override fun openScreen(paymentId: String, token: Int) {
            this.token = token
            log += "open $paymentId"
        }
        override fun onReleased(paymentId: String) { released += paymentId }
    }

    private class FakePayment(override val paymentId: String) : CapsulePayment {
        override val uiState = MutableStateFlow(QuickAddUiState(loading = false))
        override val view = PanelView()
        override val actions = Proxy.newProxyInstance(
            QuickAddActions::class.java.classLoader, arrayOf(QuickAddActions::class.java),
        ) { _, _, _ -> null } as QuickAddActions
        var reloads = 0
        var undoWorks = true
        override fun reload() { reloads++ }
        override fun undo() { uiState.update { it.copy(isSaving = true) } }
        fun save() = uiState.update { it.copy(isSaving = true) }
        fun recorded() = uiState.update { it.copy(isSaving = false, outcome = QuickAddOutcome.Recorded("t1")) }
        fun ignored() = uiState.update { it.copy(isSaving = false, outcome = QuickAddOutcome.Ignored) }
        fun undone() = uiState.update { it.copy(isSaving = false, outcome = it.outcome.takeIf { !undoWorks }) }
    }

    private class FakeScreen : CapsuleScreen {
        override var veil = 0f
        override var capsuleShadow = 1f
        var vanished = 0
        override fun vanish() { vanished++ }
    }

    private val host = FakeHost()
    private val actions = FakeActions()
    private val a = FakePayment("a")
    private val b = FakePayment("b")

    private fun TestScope.controller() =
        PaymentCapsuleController(backgroundScope + UnconfinedTestDispatcher(testScheduler), host, actions)

    private fun TestScope.wait(ms: Long) { advanceTimeBy(ms); runCurrent() }

    private val PaymentCapsuleController.place get() = state.value?.place
    private val PaymentCapsuleController.shownId get() = state.value?.payment?.paymentId

    /** 从胶囊展开到全版，由记账页接着显示。 */
    private fun PaymentCapsuleController.toScreen(payment: CapsulePayment): FakeScreen {
        val screen = FakeScreen()
        expand()
        requestScreen()
        assertEquals(ScreenEntry.CONTINUE, onScreenOpened(payment, screen, actions.token))
        onScreenReady(screen)
        assertSame(screen, state.value?.screen)
        return screen
    }

    @Test
    fun `不能显示或窗口被拒绝时不接手，由通知负责`() = runTest {
        val c = controller()
        host.showable = false
        assertFalse(c.offer(a))
        host.showable = true
        host.attachWorks = false
        assertFalse(c.offer(a))
        assertNull(c.state.value)
        assertTrue(actions.log.isEmpty())
    }

    @Test
    fun `8 秒没有操作就消失，不算忽略，补一条静音通知`() = runTest {
        val c = controller()
        assertTrue(c.offer(a))
        assertTrue(host.attached)
        wait(7_999)
        assertEquals(CapsulePlace.CAPSULE, c.place)
        wait(1)
        assertNull(c.state.value)
        assertFalse(host.attached)
        assertEquals(listOf("notify a silent"), actions.log)
        assertEquals(listOf("a"), actions.released)
    }

    @Test
    fun `停稳后才开始算 8 秒，手指按着时不计时`() = runTest {
        val c = controller()
        c.offer(a)
        wait(5_000)
        c.onSettled()
        wait(5_000)
        c.hold(true)
        wait(30_000)
        assertEquals(CapsulePlace.CAPSULE, c.place)
        c.hold(false)
        wait(7_999)
        assertEquals(CapsulePlace.CAPSULE, c.place)
        wait(1)
        assertNull(c.state.value)
    }

    @Test
    fun `往下拨走立即收起`() = runTest {
        val c = controller()
        c.offer(a)
        c.swipeAway()
        runCurrent()
        assertNull(c.state.value)
        assertEquals(listOf("notify a silent"), actions.log)
    }

    @Test
    fun `展开期间不计时，关掉后缩回胶囊重新计时`() = runTest {
        val c = controller()
        c.offer(a)
        wait(7_000)
        c.expand()
        wait(60_000)
        assertEquals(CapsulePlace.PANEL, c.place)
        c.close()
        wait(7_999)
        assertEquals(CapsulePlace.CAPSULE, c.place)
        wait(1)
        assertNull(c.state.value)
    }

    @Test
    fun `记账后显示结果 3 秒，不再提醒`() = runTest {
        val c = controller()
        c.offer(a)
        c.expand()
        a.save()
        c.close()
        assertEquals("正在保存时关不掉", CapsulePlace.PANEL, c.place)
        a.recorded()
        // 记账引起的“已处理”回调不会提前关掉撤销提示
        c.onHandled("a")
        assertEquals(CapsulePlace.RESULT, c.place)
        wait(2_999)
        assertTrue(host.attached)
        wait(1)
        assertNull(c.state.value)
        assertTrue(actions.log.isEmpty())
        assertEquals(0, a.reloads)
    }

    @Test
    fun `记账和忽略撤销后都回到面板，关掉仍留通知`() = runTest {
        for (finish in listOf(FakePayment::recorded, FakePayment::ignored)) {
            actions.log.clear()
            val p = FakePayment("a")
            val c = controller()
            c.offer(p)
            c.expand()
            finish(p)
            // 与真实的一次点击顺序相同：按下、撤销、抬起。
            c.hold(true)
            c.undo()
            c.hold(false)
            wait(10_000)
            assertEquals("撤销途中不会自己消失", CapsulePlace.RESULT, c.place)
            p.undone()
            assertEquals(CapsulePlace.PANEL, c.place)
            wait(60_000)
            assertEquals(CapsulePlace.PANEL, c.place)
            c.close()
            wait(8_000)
            assertNull(c.state.value)
            assertEquals(listOf("notify a silent"), actions.log)
        }
    }

    @Test
    fun `撤销失败仍显示已记账`() = runTest {
        val c = controller()
        a.undoWorks = false
        c.offer(a)
        c.expand()
        a.recorded()
        c.undo()
        a.undone()
        assertEquals(CapsulePlace.RESULT, c.place)
        wait(3_000)
        assertNull(c.state.value)
        assertTrue(actions.log.isEmpty())
    }

    @Test
    fun `多笔依次显示，并写明剩余笔数`() = runTest {
        val c = controller()
        c.offer(a)
        c.offer(b)
        c.offer(FakePayment("c"))
        c.offer(b)
        assertEquals(2, c.state.value?.waiting)
        c.onHandled("c")
        assertEquals(1, c.state.value?.waiting)
        c.onHandled("a")
        assertEquals("b", c.shownId)
        assertEquals(0, c.state.value?.waiting)
        wait(8_000)
        assertNull(c.state.value)
        // 在别处处理掉的付款不再发通知
        assertEquals(listOf("notify b silent"), actions.log)
    }

    @Test
    fun `面板开着时新付款只排队，记完再显示`() = runTest {
        val c = controller()
        c.offer(a)
        c.expand()
        assertTrue(c.offer(b))
        wait(60_000)
        assertEquals("a", c.shownId)
        a.recorded()
        wait(3_000)
        assertEquals("b", c.shownId)
        assertEquals(CapsulePlace.CAPSULE, c.place)
        assertTrue(actions.log.isEmpty())
    }

    @Test
    fun `锁屏或横屏时全部改用通知，没显示过的正常提醒`() = runTest {
        val c = controller()
        c.offer(a)
        c.offer(b)
        c.interrupt()
        runCurrent()
        assertNull(c.state.value)
        assertFalse(host.attached)
        assertEquals(setOf("notify a silent", "notify b alert"), actions.log.toSet())
        wait(20_000)
        assertEquals(2, actions.log.size)
    }

    @Test
    fun `轮到下一笔时已经不能显示，后面的都改用通知`() = runTest {
        val c = controller()
        c.offer(a)
        c.offer(b)
        host.showable = false
        host.attachWorks = false
        host.attached = false
        c.interrupt()
        runCurrent()
        assertNull(c.state.value)
        assertTrue("notify b alert" in actions.log)
    }

    @Test
    fun `记完账被打断不再提醒`() = runTest {
        val c = controller()
        c.offer(a)
        c.expand()
        a.recorded()
        c.interrupt()
        runCurrent()
        assertNull(c.state.value)
        assertTrue(actions.log.isEmpty())
    }

    @Test
    fun `同一笔付款有新信息时原地更新，不排第二次`() = runTest {
        val c = controller()
        c.offer(a)
        c.expand()
        assertTrue(c.offer(a))
        assertEquals(CapsulePlace.PANEL, c.place)
        assertEquals(0, c.state.value?.waiting)
    }

    @Test
    fun `面板开着时在别处处理掉，面板改为说明，不突然消失`() = runTest {
        val c = controller()
        c.offer(a)
        c.expand()
        c.onHandled("a")
        assertEquals(1, a.reloads)
        assertEquals(CapsulePlace.PANEL, c.place)
        a.uiState.update { it.copy(alreadyHandled = true) }
        c.close()
        assertNull(c.state.value)
        assertTrue(actions.log.isEmpty())
    }

    // ---- 记账页 ----

    @Test
    fun `全版交给记账页，收起后回到胶囊并计时`() = runTest {
        val c = controller()
        c.offer(a)
        c.offer(b)
        val screen = c.toScreen(a)
        wait(60_000)
        assertEquals("a", c.shownId)
        assertEquals("队伍还在", 1, c.state.value?.waiting)
        c.onScreenCollapsed(screen, CapsulePlace.CAPSULE)
        assertEquals(CapsulePlace.CAPSULE, c.place)
        assertNull(c.state.value?.screen)
        wait(8_000)
        assertEquals("b", c.shownId)
        assertEquals(listOf("open a", "notify a silent"), actions.log)
    }

    @Test
    fun `记账页里记账，结果由胶囊显示`() = runTest {
        val c = controller()
        c.offer(a)
        val screen = c.toScreen(a)
        a.recorded()
        assertEquals("记账页自己收起", CapsulePlace.PANEL, c.place)
        c.onScreenCollapsed(screen, CapsulePlace.RESULT)
        assertEquals(CapsulePlace.RESULT, c.place)
        wait(3_000)
        assertNull(c.state.value)
        assertEquals(listOf("open a"), actions.log)
    }

    @Test
    fun `记账页被切走，付款留通知，记完的不留`() = runTest {
        for (isRecorded in listOf(false, true)) {
            actions.log.clear()
            val p = FakePayment("a")
            val c = controller()
            c.offer(p)
            val screen = c.toScreen(p)
            if (isRecorded) p.recorded()
            c.onScreenClosed(screen)
            c.onScreenClosed(screen)
            runCurrent()
            assertNull(c.state.value)
            assertEquals(if (isRecorded) listOf("open a") else listOf("open a", "notify a silent"), actions.log)
        }
    }

    @Test
    fun `从通知打开另一笔时，正在显示的胶囊排到后面`() = runTest {
        val c = controller()
        c.offer(a)
        val screen = FakeScreen()
        assertEquals(ScreenEntry.DIRECT, c.onScreenOpened(b, screen))
        assertEquals("b", c.shownId)
        assertEquals(1, c.state.value?.waiting)
        assertFalse(host.attached)
        c.onScreenClosed(screen)
        runCurrent()
        assertEquals("a", c.shownId)
        assertTrue(host.attached)
        // b 是从通知打开的，通知还在，不重复发
        assertTrue(actions.log.isEmpty())
    }

    @Test
    fun `从通知打开并记账，结果胶囊接在记账页的位置上`() = runTest {
        val c = controller()
        val screen = FakeScreen()
        assertEquals(ScreenEntry.DIRECT, c.onScreenOpened(b, screen))
        b.recorded()
        c.onScreenCollapsed(screen, CapsulePlace.RESULT)
        assertSame(screen, host.from)
        assertEquals(CapsulePlace.RESULT, c.place)
    }

    @Test
    fun `记账页开着时锁屏，排队的付款改用通知`() = runTest {
        val c = controller()
        c.offer(a)
        c.offer(b)
        val screen = c.toScreen(a)
        c.interrupt()
        runCurrent()
        assertSame(screen, c.state.value?.screen)
        assertEquals(listOf("open a", "notify b alert"), actions.log)
        host.showable = false
        c.onScreenCollapsed(screen, CapsulePlace.CAPSULE)
        runCurrent()
        assertEquals(1, screen.vanished)
        assertNull(c.state.value)
        assertEquals("notify a silent", actions.log.last())
    }

    @Test
    fun `1 秒没打开就留在悬浮窗，迟到的记账页自己结束`() = runTest {
        val c = controller()
        c.offer(a)
        c.expand()
        c.requestScreen()
        c.requestScreen()
        assertEquals("只启动一次", listOf("open a"), actions.log)
        wait(999)
        assertFalse(c.state.value!!.isBlocked)
        wait(1)
        assertTrue(c.state.value!!.isBlocked)
        assertEquals(CapsulePlace.PANEL, c.place)
        assertEquals(ScreenEntry.STALE, c.onScreenOpened(a, FakeScreen(), actions.token))
        assertNull(c.state.value?.screen)
        // 仍可正常记账
        a.recorded()
        assertEquals(CapsulePlace.RESULT, c.place)
    }

    @Test
    fun `被拦下后收起再展开会重试`() = runTest {
        val c = controller()
        c.offer(a)
        c.expand()
        c.requestScreen()
        wait(1_000)
        c.close()
        c.expand()
        c.requestScreen()
        assertEquals(2, actions.log.size)
        assertFalse(c.state.value!!.isBlocked)
    }

    @Test
    fun `等待期间记账、关闭或锁屏，请求作废`() = runTest {
        val ways = listOf<PaymentCapsuleController.(FakePayment) -> Unit>({ it.recorded() }, { close() }, { interrupt() })
        for (way in ways) {
            val p = FakePayment("a")
            val c = controller()
            c.offer(p)
            c.expand()
            c.requestScreen()
            c.way(p)
            assertEquals(ScreenEntry.STALE, c.onScreenOpened(p, FakeScreen(), actions.token))
            assertNull(c.state.value?.screen)
        }
    }

    @Test
    fun `正在让给记账页时关掉面板，仍由悬浮窗收回`() = runTest {
        val c = controller()
        host.holdsYield = true
        c.offer(a)
        c.expand()
        c.requestScreen()
        val screen = FakeScreen()
        c.onScreenOpened(a, screen, actions.token)
        c.onScreenReady(screen)
        wait(5_000)
        assertFalse("已经画出来，不算被拦下", c.state.value!!.isBlocked)
        assertTrue(c.needsScreen(a, screen))
        c.close()
        host.finishYield()
        assertEquals(1, host.stops)
        assertNull(c.state.value?.screen)
        assertEquals(CapsulePlace.CAPSULE, c.place)
        assertFalse(c.needsScreen(a, screen))
    }

    @Test
    fun `旋转后重建的记账页接着显示同一笔`() = runTest {
        val c = controller()
        c.offer(a)
        c.toScreen(a)
        val rebuilt = FakeScreen()
        assertEquals(ScreenEntry.DIRECT, c.onScreenOpened(a, rebuilt, actions.token))
        assertSame(rebuilt, c.state.value?.screen)
        c.onScreenClosed(rebuilt)
        runCurrent()
        assertEquals("notify a silent", actions.log.last())
    }

    @Test
    fun `从待确认列表打开排队中的付款，记完不再出现`() = runTest {
        val c = controller()
        c.offer(a)
        c.offer(b)
        val screen = FakeScreen()
        assertEquals(ScreenEntry.DIRECT, c.onScreenOpened(b, screen))
        assertEquals(1, c.state.value?.waiting)
        b.recorded()
        c.onScreenCollapsed(screen, CapsulePlace.RESULT)
        wait(PaymentCapsuleController.RESULT_MS)
        assertEquals("a", c.shownId)
        assertEquals(0, c.state.value?.waiting)
        wait(PaymentCapsuleController.CAPSULE_MS)
        assertNull(c.state.value)
        assertEquals(listOf("notify a silent"), actions.log)
    }

    @Test
    fun `排队中的付款打开后关掉，补一条通知`() = runTest {
        val c = controller()
        c.offer(a)
        c.offer(b)
        val screen = FakeScreen()
        c.onScreenOpened(b, screen)
        c.onScreenClosed(screen)
        runCurrent()
        assertEquals(listOf("notify b silent"), actions.log)
        assertEquals("a", c.shownId)
    }

    @Test
    fun `排队期间已经处理的付款不再显示`() = runTest {
        val c = controller()
        c.offer(a)
        c.offer(b)
        b.recorded()
        c.swipeAway()
        runCurrent()
        assertNull(c.state.value)
        assertEquals(listOf("notify a silent"), actions.log)
        assertEquals(listOf("a", "b").sorted(), actions.released.sorted())
    }

    @Test
    fun `撤销途中熄屏，撤成了补通知，没撤成不补`() = runTest {
        for (works in listOf(true, false)) {
            actions.log.clear()
            val p = FakePayment("p").apply { undoWorks = works }
            val c = controller()
            c.offer(p)
            c.expand()
            p.recorded()
            c.undo()
            c.interrupt()
            runCurrent()
            assertTrue(actions.log.isEmpty())
            p.undone()
            runCurrent()
            assertEquals(if (works) listOf("notify p silent") else emptyList<String>(), actions.log)
        }
    }

    @Test
    fun `正在记账页里填的付款有新信息，从胶囊来的不另发通知`() = runTest {
        val c = controller()
        c.offer(a)
        val screen = c.toScreen(a)
        assertTrue(c.offer(a))
        c.onScreenClosed(screen)
        runCurrent()
        assertEquals("notify a silent", actions.log.last())
        // 从通知打开的，通知还在，由通知更新。
        c.onScreenOpened(b, FakeScreen())
        assertFalse(c.offer(b))
    }

    @Test
    fun `关了悬浮胶囊就不缩回胶囊`() = runTest {
        var isOn = false
        val c = PaymentCapsuleController(backgroundScope, host, actions, isEnabled = { isOn })
        assertFalse(c.canShowCapsule())
        isOn = true
        assertTrue(c.canShowCapsule())
    }

    /** 旋转或换深色后重建，正好赶上锁屏：新页面直接结束，旧页面也不会再通知。 */
    @Test
    fun `记账页没能重建时当作关掉，之后的付款照常显示`() = runTest {
        val c = controller()
        c.offer(a)
        val screen = c.toScreen(a)
        assertTrue(c.offer(b))
        c.onScreenLost("b")
        assertSame(screen, c.state.value?.screen)
        // 锁屏：悬浮窗先收掉，排队的改用通知；记账页自己那笔还占着。
        host.showable = false
        c.interrupt()
        assertSame(screen, c.state.value?.screen)
        c.onScreenLost("a")
        assertNull(c.state.value)
        assertEquals(setOf("open a", "notify a silent", "notify b alert"), actions.log.toSet())
        host.showable = true
        val next = FakePayment("c")
        assertTrue(c.offer(next))
        assertEquals("c", c.shownId)
        assertEquals(CapsulePlace.CAPSULE, c.place)
        // 悬浮窗里的面板没有记账页，不受影响。
        c.expand()
        c.onScreenLost("c")
        assertEquals(CapsulePlace.PANEL, c.place)
    }
}
