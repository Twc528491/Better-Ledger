package io.github.twc528491.betterledger.sensing.capsule

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.graphics.Color
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.data.settings.ColorPalette
import io.github.twc528491.betterledger.data.settings.ThemeMode
import io.github.twc528491.betterledger.data.settings.UiStyle
import io.github.twc528491.betterledger.sensing.SensingFixture
import io.github.twc528491.betterledger.ui.quickadd.PanelPage
import io.github.twc528491.betterledger.ui.quickadd.QuickAddOutcome
import io.github.twc528491.betterledger.ui.theme.Appearance
import io.github.twc528491.betterledger.util.LocaleContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 真实的两个悬浮窗：用真实的触摸，看屏幕上画出了什么。 */
@RunWith(AndroidJUnit4::class)
class OverlayCapsuleHostTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val automation: UiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val fixture = SensingFixture(
        OverlayCapsuleHost(context, flowOf(Appearance(ThemeMode.LIGHT, ColorPalette.entries.first(), emptyMap(), UiStyle.entries.first()))) {},
    )
    private val controller get() = fixture.coordinator.capsule
    private var before = ""
    private var scenario: ActivityScenario<ComponentActivity>? = null

    @Before fun setUp() {
        before = shell("appops get ${context.packageName} SYSTEM_ALERT_WINDOW")
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        // 下面垫一张黑色的页面：点到外面不会打开别的应用。
        scenario = ActivityScenario.launch(ComponentActivity::class.java).onActivity {
            it.setContentView(View(it).apply { setBackgroundColor(Color.BLACK) })
        }
        fixture.setUp()
    }

    @After fun tearDown() {
        runBlocking(Dispatchers.Main) { controller.interrupt() }
        fixture.tearDown()
        scenario?.close()
        if ("allow" !in before) shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW ignore")
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private fun tap(x: Float, y: Float) {
        val time = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
            val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            automation.injectInputEvent(event, true)
            event.recycle()
        }
    }

    private suspend fun awaitPlace(place: CapsulePlace?) =
        withTimeout(5_000) { controller.state.first { it?.place == place } }

    /** 屏幕上的一个点是不是面板的白色；[fromBottom] 为离屏幕下沿的 dp。 */
    private fun isWhite(xDp: Int, fromBottom: Int): Boolean {
        val density = context.resources.displayMetrics.density
        val shot = automation.takeScreenshot()
        val color = shot.getPixel((xDp * density).toInt(), (shot.height - fromBottom * density).toInt())
        return Color.red(color) > 250 && Color.green(color) > 250 && Color.blue(color) > 250
    }

    /** 换窗口途中又点了一下：曾经留下一个看不见、却挡住整块屏幕的面板。 */
    @Test
    fun tappingAgainWhileOpeningStillShowsThePanel() = runBlocking {
        fixture.seedHistory()
        fixture.pay()
        awaitPlace(CapsulePlace.CAPSULE)
        val metrics = context.resources.displayMetrics
        val density = metrics.density
        val screen = automation.takeScreenshot()
        val x = screen.width / 2f
        val y = screen.height - (24 + 160) * density
        for (gap in listOf(0L, 20L, 60L, 120L, 200L, 300L)) {
            delay(900)
            val shown = controller.state.value!!.payment.uiState.value
            tap(x, y)
            delay(gap)
            tap(x, y)
            awaitPlace(CapsulePlace.PANEL)
            delay(900)
            assertTrue("间隔 $gap：面板没有画出来", isWhite(xDp = 8, fromBottom = 60))
            val after = controller.state.value!!.payment.uiState.value
            assertEquals("间隔 $gap：第二下改了分类", shown.categoryId, after.categoryId)
            assertEquals("间隔 $gap：第二下改了账户", shown.accountId, after.accountId)
            withContext(Dispatchers.Main) { controller.close() }
            delay(900)
            assertFalse("间隔 $gap：没有收回", isWhite(xDp = 8, fromBottom = 60))
        }
    }

    /** 手指按着时窗口换掉，收不到抬起：到时仍会消失。 */
    @Test
    fun theCapsuleStillTimesOutAfterThePanelWasOpened() = runBlocking {
        fixture.seedHistory()
        fixture.pay()
        awaitPlace(CapsulePlace.CAPSULE)
        delay(900)
        val screen = automation.takeScreenshot()
        val y = screen.height - (24 + 160) * context.resources.displayMetrics.density
        tap(screen.width / 2f, y)
        tap(screen.width / 2f, y)
        awaitPlace(CapsulePlace.PANEL)
        delay(700)
        withContext(Dispatchers.Main) { controller.close() }
        withTimeout(15_000) { controller.state.first { it == null } }
        Unit
    }

    /** 铺满屏幕的那个窗口现在是不是可见；可见时下面的应用会当作被遮挡。 */
    private fun isPanelWindowVisible(): Boolean {
        val dump = shell("dumpsys window windows")
        val from = dump.indexOf("Better Ledger panel}:")
        assertTrue("还没有大窗", from >= 0)
        return "mViewVisibility=0x0" in dump.substring(from).substringBefore("\n  Window #")
    }

    @Test
    fun pressingBesideTheCapsuleLeavesNoWindowOverTheScreen() = runBlocking {
        fixture.seedHistory()
        fixture.pay()
        awaitPlace(CapsulePlace.CAPSULE)
        delay(1_500)
        val density = context.resources.displayMetrics.density
        val screen = automation.takeScreenshot()
        assertFalse(isPanelWindowVisible())
        // 胶囊上方的阴影范围，属于小窗但不是胶囊。
        tap(screen.width / 2f, screen.height - (24 + 140 + 40 + 14) * density)
        delay(300)
        assertEquals(CapsulePlace.CAPSULE, controller.state.value?.place)
        assertFalse(isPanelWindowVisible())
    }

    /** 两根拇指轮流按数字键，先按的先抬起：第二个数字不能丢，面板也不能被拖动。 */
    @Test
    fun overlappingKeysAreBothTyped() = runBlocking {
        fixture.seedHistory()
        fixture.pay()
        awaitPlace(CapsulePlace.CAPSULE)
        withContext(Dispatchers.Main) {
            controller.expand()
            controller.state.value!!.payment.view.openPage(PanelPage.AMOUNT)
        }
        delay(1_200)
        val metrics = context.resources.displayMetrics
        val screen = automation.takeScreenshot()
        fun key(column: Int, rowFromBottom: Int) = PointerCoords().apply {
            val each = (screen.width / metrics.density - 40) * 0.75f / 3
            x = (20 + each * (column + 0.5f)) * metrics.density
            y = screen.height - (20 + 54 * (rowFromBottom + 0.5f)) * metrics.density
            pressure = 1f
            size = 1f
        }
        val one = key(0, 3)
        val zero = key(1, 0)
        val started = SystemClock.uptimeMillis()
        fun send(action: Int, vararg fingers: Pair<Int, PointerCoords>) {
            val event = MotionEvent.obtain(
                started, SystemClock.uptimeMillis(), action, fingers.size,
                Array(fingers.size) { i -> PointerProperties().apply { id = fingers[i].first; toolType = MotionEvent.TOOL_TYPE_FINGER } },
                Array(fingers.size) { i -> fingers[i].second }, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            automation.injectInputEvent(event, true)
            event.recycle()
            SystemClock.sleep(30)
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        send(MotionEvent.ACTION_DOWN, 0 to one)
        send(MotionEvent.ACTION_POINTER_DOWN or second, 0 to one, 1 to zero)
        send(MotionEvent.ACTION_POINTER_UP, 0 to one, 1 to zero)
        send(MotionEvent.ACTION_MOVE, 1 to PointerCoords(zero).apply { y += 2 })
        send(MotionEvent.ACTION_UP, 1 to zero)
        delay(300)
        assertEquals("10", controller.state.value!!.payment.uiState.value.amountText)
        assertEquals(CapsulePlace.PANEL, controller.state.value!!.place)
    }

    /** 面板快收完时又把胶囊往上推，手指还没抬起：必须照常展开，不能留下挡住屏幕的空窗口。 */
    @Test
    fun pullingUpWhileThePanelIsStillClosingOpensItAgain() = runBlocking {
        fixture.seedHistory()
        fixture.pay()
        awaitPlace(CapsulePlace.CAPSULE)
        val density = context.resources.displayMetrics.density
        val screen = automation.takeScreenshot()
        val x = screen.width / 2f
        val y = screen.height - (24 + 160) * density
        delay(900)
        var opened = 0
        for (wait in listOf(120L, 180L, 240L, 300L, 380L)) {
            withContext(Dispatchers.Main) { controller.expand() }
            delay(1_000)
            withContext(Dispatchers.Main) { controller.close() }
            delay(wait)
            val started = SystemClock.uptimeMillis()
            fun send(action: Int, up: Int) {
                val event = MotionEvent.obtain(started, SystemClock.uptimeMillis(), action, x, y - up * density, 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                automation.injectInputEvent(event, true)
                event.recycle()
            }
            send(MotionEvent.ACTION_DOWN, 0)
            for (up in listOf(10, 20, 30, 40)) send(MotionEvent.ACTION_MOVE, up)
            delay(150)
            send(MotionEvent.ACTION_UP, 40)
            delay(1_000)
            // 按得早时抓住的是半收的面板，停住再松手就收回胶囊；无论哪种，画面都要和状态一致。
            val isOpen = controller.state.value?.place == CapsulePlace.PANEL
            assertEquals("间隔 $wait", isOpen, isWhite(xDp = 8, fromBottom = 60))
            if (isOpen) opened++
        }
        assertTrue("一次都没有展开", opened > 0)
    }

    /** 撤销没成功（这一笔已经在别处撤销过）：铺满屏幕的窗口要收起来，不能一直盖着下面的应用。 */
    @Test
    fun aFailedUndoLeavesNoWindowOverTheScreen() = runBlocking {
        fixture.seedHistory()
        val id = fixture.pay()
        awaitPlace(CapsulePlace.CAPSULE)
        delay(900)
        withContext(Dispatchers.Main) { controller.expand() }
        delay(1_000)
        val payment = controller.state.value!!.payment
        withContext(Dispatchers.Main) { payment.actions.save(false) }
        awaitPlace(CapsulePlace.RESULT)
        val recorded = payment.uiState.value.outcome as QuickAddOutcome.Recorded
        assertTrue(fixture.coordinator.undoConfirmation(id, recorded.transactionId))
        delay(900)
        assertFalse(isPanelWindowVisible())
        val screen = automation.takeScreenshot()
        tap(screen.width * 0.64f, screen.height - (24 + 160) * context.resources.displayMetrics.density)
        delay(500)
        assertEquals(CapsulePlace.RESULT, controller.state.value?.place)
        assertFalse(isPanelWindowVisible())
    }

    /** 展开、收回的几帧里又来了一笔：面板和胶囊上都要写出来。 */
    @Test
    fun aPaymentArrivingWhileTheWindowsSwapIsCounted() = runBlocking {
        fixture.seedHistory()
        automation.serviceInfo = automation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        fixture.pay()
        awaitPlace(CapsulePlace.CAPSULE)
        val other = fixture.pay(text = "已支付¥31.00", key = "k2")
        val second = withTimeout(5_000) {
            controller.state.first { it?.waiting == 1 }
            withContext(Dispatchers.Main) { fixture.coordinator.quickAddEditors.find(other)!! }
        }
        val waiting = LocaleContext.of(context).resources.getQuantityString(R.plurals.panel_waiting, 1, 1)
        fun texts(node: AccessibilityNodeInfo?): List<String> = if (node == null) emptyList() else
            listOfNotNull(node.text?.toString(), node.contentDescription?.toString()) + (0 until node.childCount).flatMap { texts(node.getChild(it)) }
        fun written() = automation.windows.flatMap { texts(it.root) }
        for (gap in listOf(0L, 8L, 16L, 30L, 50L, 80L)) {
            for (opens in listOf(true, false)) {
                withContext(Dispatchers.Main) { controller.onHandled(other) }
                assertEquals(0, controller.state.value?.waiting)
                delay(700)
                withContext(Dispatchers.Main) { if (opens) controller.expand() else controller.close() }
                // 收回时等面板停稳、快要换窗口的时候。
                delay(gap * if (opens) 1 else 6)
                withContext(Dispatchers.Main) { assertTrue(controller.offer(second)) }
                delay(900)
                val all = written()
                assertTrue("间隔 $gap，${if (opens) "展开" else "收回"}：没有写“$waiting”，只有 $all", all.any { waiting in it })
            }
        }
    }
}
