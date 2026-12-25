package io.github.twc528491.betterledger.ui.quickadd

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelMotionTest {

    @Test
    fun `弹簧按规格的时间走到，不越过终点`() {
        val track = Track()
        track.spring(0.0, 1f, PanelMotion.OPEN)
        assertEquals(0.9f, track.value(0.183), 0.01f)
        assertEquals(0.99f, track.value(0.313), 0.003f)
        var last = 0f
        for (i in 1..100) {
            val v = track.value(i / 100.0)
            assertTrue(v in last..1f)
            last = v
        }
    }

    @Test
    fun `中途反向时位置和速度都接得上`() {
        val track = Track()
        track.spring(0.0, 1f, PanelMotion.OPEN)
        val value = track.value(0.08)
        val speed = track.velocity(0.08)
        track.spring(0.08, 0f, PanelMotion.CLOSE)
        assertEquals(value, track.value(0.08), 1e-5f)
        assertEquals(speed, track.velocity(0.08), 1e-3f)
        assertEquals(value + speed * 0.001f, track.value(0.081), 1e-3f)
        assertEquals(0f, track.value(1.0), 1e-3f)
    }

    @Test
    fun `换窗口时接过对方的值，两边时钟不同也一样`() {
        val a = Track()
        a.spring(0.0, 1f, PanelMotion.APPEAR)
        val b = Track()
        b.continueFrom(a, 0.1, 50.0)
        assertEquals(a.value(0.1), b.value(50.0), 1e-5f)
        assertEquals(a.value(0.2), b.value(50.1), 1e-3f)
    }

    @Test
    fun `排版换位后从旧位置回到零`() {
        val track = Track()
        track.shift(0.0, 40f)
        assertEquals(40f, track.value(0.0), 1e-4f)
        val middle = track.value(0.05)
        track.shift(0.05, 30f)
        assertEquals(middle + 30f, track.value(0.05), 1e-3f)
        assertFalse(track.advance(2.0, 0.1f))
        assertEquals(0f, track.value(2.0), 0f)
    }

    // ---- 一帧的画面 ----

    private val button = ButtonGeometry(Rect(134f, 764f, 366f, 816f), 26f, Color.Black, Color.White, 17f)
    private val ignore = ButtonGeometry(Rect(24f, 764f, 120f, 816f), 26f, Color.LightGray, Color.Black, 16f)
    private fun amount(size: Float, x: Float, y: Float) = AmountGeometry(
        PieceGeometry(x, y, size / 2, size / 4), PieceGeometry(x + size, y, size, size), PieceGeometry(x + 2 * size, y, size / 2, size),
    )

    private val geometry = StageGeometry(
        density = 1f, width = 390f, height = 844f, panelLeft = 0f, panelRight = 390f, panelHeight = 432f,
        middle = Rect(0f, 528f, 390f, 748f), capsule = Rect(120f, 640f, 270f, 680f), result = Rect(100f, 640f, 290f, 680f),
        capsuleAmount = amount(16f, 165f, 666f), capsuleIcon = Offset(140f, 660f),
        blocks = listOf(
            BlockGeometry("header", BlockArea.TOP, Rect(0f, 412f, 390f, 460f)),
            BlockGeometry("amount", BlockArea.TOP, Rect(24f, 460f, 200f, 528f)),
            BlockGeometry("category", BlockArea.MIDDLE, Rect(0f, 528f, 390f, 642f)),
            BlockGeometry("account", BlockArea.MIDDLE, Rect(0f, 648f, 390f, 696f), visibleBottom = 689f),
            BlockGeometry("more", BlockArea.MIDDLE, Rect(0f, 700f, 390f, 744f), visibleBottom = 729f),
            BlockGeometry("buttons", BlockArea.BOTTOM, Rect(0f, 748f, 390f, 844f)),
        ),
        panelAmount = amount(52f, 40f, 508f), dot = DotGeometry(Offset(46f, 586f), isFirst = true, isSelected = true),
        nextLine = NextLineGeometry("category", 538f, isRowOnly = true), primary = button, secondary = ignore, firstKeyTop = null,
    )

    private fun frame(route: StageRoute, open: Float, result: Float = 0f, isIgnored: Boolean = false, isSimple: Boolean = false) = stageFrame(
        geometry,
        StageValues(
            route, open, capsule = 1f, result = result, pull = 0f, panelHeight = 432f, dim = 0.12f,
            isIconFlying = true, isIgnored = isIgnored, resultColor = Color.Black, isSimple = isSimple,
        ),
    )

    @Test
    fun `降级时金额随内容一起出现，不会等到停稳才跳出来`() {
        for (i in 0..999) {
            val f = frame(StageRoute.CAPSULE, i / 1000f, isSimple = true)
            val whole = f.amount!![1]
            val target = if (i < 200) geometry.capsuleAmount!!.whole else geometry.panelAmount!!.whole
            assertEquals(target.centerX, whole.centerX, 0f)
            assertEquals(target.fontSize, whole.fontSize, 0f)
            assertEquals(if (i < 200) 0f else 1f, whole.thinAlpha, 0f)
            if (i >= 200) assertEquals(0f, whole.boldAlpha, 0f)
            assertEquals(f.block("buttons").alpha, f.block("amount").alpha, 0f)
        }
        assertEquals(1f, frame(StageRoute.CAPSULE, 0.9f, isSimple = true).block("amount").alpha, 0f)
        assertEquals(1f, frame(StageRoute.CAPSULE, 0f, isSimple = true).amount!![1].boldAlpha, 0f)
    }

    @Test
    fun `两头正好是胶囊和面板`() {
        val closed = frame(StageRoute.CAPSULE, 0f)
        assertEquals(geometry.capsule, closed.surface)
        assertEquals(20f, closed.radius, 0f)
        assertEquals(0f, closed.dim, 0f)
        assertEquals(geometry.capsuleIcon, closed.icon!!.center)
        assertTrue(closed.blocks.filterKeys { it != "amount" }.values.all { it.alpha == 0f })

        val open = frame(StageRoute.CAPSULE, 1f)
        assertEquals(Rect(0f, 412f, 390f, 872f), open.surface)
        assertEquals(0.12f, open.dim, 1e-6f)
        assertNull(open.amount)
        assertNull(open.icon)
        assertFalse(open.isDotHidden)
        open.blocks.values.forEach { assertTrue(it.alpha == 1f && it.dx == 0f && it.dy == 0f && it.scale == 1f) }
    }

    @Test
    fun `展开途中始终连续，没有一帧跳动`() {
        var before = frame(StageRoute.CAPSULE, 0f)
        for (i in 1..500) {
            val next = frame(StageRoute.CAPSULE, i / 500f)
            assertTrue(next.surface.top <= before.surface.top + 0.001f)
            assertTrue((before.surface.top - next.surface.top) < 1.5f)
            assertTrue((next.surface.right - before.surface.right) < 1.5f)
            next.blocks.forEach { (id, b) ->
                val a = before.block(id)
                assertTrue("$id 在 ${i / 500f} 跳了", kotlin.math.abs(a.dy - b.dy) < 3f && kotlin.math.abs(a.alpha - b.alpha) < 0.05f)
            }
            before = next
        }
    }

    @Test
    fun `按钮与上面一排在移动中不相碰`() {
        for (i in 90..99) {
            val f = frame(StageRoute.CAPSULE, i / 100f)
            val middle = geometry.middle.center.y
            val more = geometry.byId.getValue("more")
            val m = f.block("more")
            val inMiddle = more.rect.center.y + m.dy + (more.visibleBottom - more.rect.center.y) * m.scale
            val bottom = middle + (inMiddle - middle) * f.middle.scale + f.middle.dy
            val buttons = geometry.byId.getValue("buttons").rect.center.y
            val b = f.block("buttons")
            val top = buttons + b.dy + (button.rect.top - buttons) * b.scale
            assertTrue("q=${i / 100f}：$bottom / $top", top - bottom > 5f)
        }
    }

    @Test
    fun `记账时按下的按钮变成结果胶囊，忽略时换成忽略那颗`() {
        val pressed = frame(StageRoute.RESULT, 0.9999f, result = 1f).plate
        assertNotNull(pressed)
        assertEquals(button.rect.center.x, pressed!!.rect.center.x, 1f)
        assertEquals(button.rect.top, pressed.rect.top, 1f)
        assertEquals(ignore.rect.center.x, frame(StageRoute.RESULT, 0.9999f, 1f, isIgnored = true).plate!!.rect.center.x, 1f)

        val done = frame(StageRoute.RESULT, 0f, result = 1f)
        assertEquals(geometry.result, done.plate!!.rect)
        assertEquals(0f, done.surfaceAlpha, 0f)
        assertEquals(1f, done.resultContent!!.alpha, 0f)
        assertEquals(0f, done.plate.labelAlpha, 0f)
    }

    // ---- 防误触 ----

    private var time = 1000L
    private val guard = TouchGuard { time }

    @Test
    fun `点胶囊后的第二下无效，其他位置照常`() {
        val zone = Rect(120f, 636f, 270f, 684f)
        guard.arm(Offset(150f, 660f), zone)
        time += 250
        assertTrue(guard.isBlocked(Offset(160f, 665f), 24f, isOnKeypad = false))
        assertTrue(guard.isBlocked(Offset(260f, 640f), 24f, isOnKeypad = false))
        assertFalse(guard.isBlocked(Offset(250f, 790f), 24f, isOnKeypad = false))
        assertFalse(guard.canCloseOutside())
        time += 220
        assertFalse(guard.isBlocked(Offset(160f, 665f), 24f, isOnKeypad = false))
        assertTrue(guard.canCloseOutside())
    }

    @Test
    fun `换内容后同一位置的第二下无效，数字键除外`() {
        guard.onTap(Offset(100f, 700f))
        time += 30
        guard.onContentChanged()
        time += 200
        assertTrue(guard.isBlocked(Offset(110f, 700f), 24f, isOnKeypad = false))
        assertFalse(guard.isBlocked(Offset(110f, 700f), 24f, isOnKeypad = true))
        assertFalse(guard.isBlocked(Offset(200f, 700f), 24f, isOnKeypad = false))
        time += 250
        assertFalse(guard.isBlocked(Offset(110f, 700f), 24f, isOnKeypad = false))
    }

    @Test
    fun `不是点击引起的变化不影响之后的点击`() {
        guard.onTap(Offset(100f, 700f))
        time += 600
        guard.onContentChanged()
        assertFalse(guard.isBlocked(Offset(100f, 700f), 24f, isOnKeypad = false))
    }

    @Test
    fun `结果刚出现时撤销无效`() {
        guard.holdUndo()
        time += 399
        assertFalse(guard.canUndo())
        time += 1
        assertTrue(guard.canUndo())
    }

    @Test
    fun `撤销忽略之后打开键盘，记账按钮只画一个`() {
        val before = ButtonGeometry(Rect(24f, 700f, 366f, 752f), 26f, Color.Black, Color.White, 17f)
        val f = stageFrame(
            geometry,
            StageValues(
                StageRoute.RESULT, 1f, capsule = 1f, result = 1f, pull = 0f, panelHeight = 432f, dim = 0.12f,
                isIgnored = true, resultColor = Color.Black, morph = 0.5f, plateStart = before,
            ),
        )
        assertNotNull(f.plate)
        assertEquals(0f, f.primaryAlpha, 0f)
        assertEquals(1f, f.secondaryAlpha, 0f)
    }
}
