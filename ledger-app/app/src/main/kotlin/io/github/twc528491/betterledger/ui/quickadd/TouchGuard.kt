package io.github.twc528491.betterledger.ui.quickadd

import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/**
 * 防误触：点胶囊、点“撤销”的那一下，连点的第二下不能改到刚出现的内容。
 *
 * 都在手指按下的时刻判断，坐标按整块屏幕算；悬浮窗与小窗共用一份，换窗口不丢。读屏操作不经过这里。
 */
class TouchGuard(private val clock: () -> Long = SystemClock::uptimeMillis) {
    private var armedUntil = 0L
    private var armedPoint: Offset? = null
    private var armedZone: Rect? = null
    private var repeatUntil = 0L
    private var repeatPoint: Offset? = null
    private var outsideFrom = 0L
    private var undoFrom = 0L
    private var lastTap: Offset? = null
    private var lastTapAt = 0L

    /** 展开或撤销：[point] 附近、[zone]（原来那颗胶囊）里的点击在一小段时间内无效，点外面也不关闭。 */
    fun arm(point: Offset?, zone: Rect?) {
        armedUntil = clock() + OPEN_MS
        armedPoint = point
        armedZone = zone
        outsideFrom = maxOf(outsideFrom, armedUntil)
    }

    /** 简版换全版、面板变矮之后，点外面晚一点才关闭。 */
    fun holdOutside() {
        outsideFrom = maxOf(outsideFrom, clock() + RESIZE_MS)
    }

    fun onTap(point: Offset) {
        lastTap = point
        lastTapAt = clock()
    }

    /** 内容刚换过：如果是上一次点击引起的，同一位置的第二次点击无效。 */
    fun onContentChanged() {
        val now = clock()
        if (now - lastTapAt > CAUSED_BY_TAP_MS) return
        repeatPoint = lastTap
        repeatUntil = now + REPEAT_MS
    }

    /** [near] 为 24dp 的像素数；数字键盘上的连点照常。 */
    fun isBlocked(point: Offset, near: Float, isOnKeypad: Boolean): Boolean {
        val now = clock()
        if (now < armedUntil && (armedPoint.isNear(point, near) || armedZone?.contains(point) == true)) return true
        return now < repeatUntil && !isOnKeypad && repeatPoint.isNear(point, near)
    }

    /** 结果胶囊刚出现：手还在按钮上，先不接受“撤销”。 */
    fun holdUndo() {
        undoFrom = clock() + RESULT_MS
    }

    fun canUndo(): Boolean = clock() >= undoFrom

    fun canCloseOutside(): Boolean = clock() >= outsideFrom

    private fun Offset?.isNear(point: Offset, near: Float) = this != null && (this - point).getDistance() < near

    companion object {
        /** 悬浮窗与记账页共用，换窗口不丢。 */
        val shared = TouchGuard()

        const val OPEN_MS = 460L
        const val RESIZE_MS = 560L
        const val REPEAT_MS = 400L
        const val RESULT_MS = 400L
        private const val CAUSED_BY_TAP_MS = 250L
    }
}
