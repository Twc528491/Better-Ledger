package io.github.twc528491.betterledger.ui.quickadd

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.exp

/** 手势认出来之后要做的事；速度为每秒的进度，向上为正。 */
internal interface StageGestures {
    /** 点胶囊，或把它往上推。 */
    fun onCapsule(velocity: Float?) {}

    /** 往下拨走胶囊。 */
    fun onSwipeAway() {}
    fun onUndo() {}

    /** 点面板以外，或把面板拖下去。 */
    fun onClose(velocity: Float?) {}

    /** 松手后回到面板；收回的路上被按住时，先调用它再跟手。 */
    fun onReopen() {}

    /** 手指按下或离开。 */
    fun onPressed(isPressed: Boolean) {}

    /** 按下没有变成点击。 */
    fun onPressCancelled() {}
}

/**
 * 一个窗口的全部触摸：胶囊、结果胶囊、面板的拖动和点外面都在这里判断，其余交给里面的 Compose。
 *
 * 内容还在移动时，按手指看到的位置转给 Compose；被判为误触的一下整个丢掉，不会出现按下效果。
 */
@SuppressLint("ViewConstructor")
internal class StageTouchLayout(
    context: Context,
    private val stage: PanelStage,
    private val guard: TouchGuard,
    private val gestures: StageGestures,
) : FrameLayout(context) {

    /** 打字时不能拖面板。 */
    var isDragAllowed: () -> Boolean = { true }

    /** “撤销”从哪里开始，窗口坐标。 */
    var undoLeft: () -> Float = { 0f }

    private enum class Mode { NONE, CAPSULE, RESULT, OUTSIDE, PANEL, PAN }

    private var mode = Mode.NONE
    private var down = Offset.Zero

    /** 只跟第一根手指；它先抬起时换成还按着的那根。 */
    private var pointerId = 0
    private var shift = Offset.Zero
    private var isDelivered = false
    private var canPan = false
    /** 从收回的路上按住的。 */
    private var isCaught = false
    private var isValid = false
    private var startOpen = 0f
    private var startOffset = 0f
    private var isPulling = false
    private var tracker: VelocityTracker? = null
    private val dp get() = stage.density

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) pointerId = event.getPointerId(0)
        val index = event.findPointerIndex(pointerId).coerceAtLeast(0)
        val point = Offset(event.getX(index), event.getY(index))
        when (event.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> return false
            MotionEvent.ACTION_DOWN -> begin(point, event)
            MotionEvent.ACTION_MOVE -> move(point, event)
            MotionEvent.ACTION_UP -> end(point, event)
            MotionEvent.ACTION_CANCEL -> cancel(event)
            else -> {
                // 两根手指轮流按数字键时，第二根不能被当成拖动。
                if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) canPan = false
                if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && event.actionIndex == index) follow(event, point)
                if (isDelivered) deliver(event)
            }
        }
        return true
    }

    /** 跟着的手指抬起了：改跟另一根，拖动的位置不跳。 */
    private fun follow(event: MotionEvent, lifted: Offset) {
        val next = (0 until event.pointerCount).firstOrNull { it != event.actionIndex } ?: return
        pointerId = event.getPointerId(next)
        down += Offset(event.getX(next), event.getY(next)) - lifted
    }

    private fun begin(point: Offset, event: MotionEvent) {
        tracker?.recycle()
        tracker = VelocityTracker.obtain().also { it.addMovement(event) }
        down = point
        shift = Offset.Zero
        isDelivered = false
        isCaught = false
        isPulling = false
        canPan = false
        startOffset = 0f
        mode = Mode.NONE
        val q = stage.q
        val surface = stage.frame?.surface ?: Rect.Zero
        val near = 24 * dp
        if (stage.isOpen) {
            if (surface.contains(point)) {
                mode = Mode.PANEL
                val inMiddle = stage.middleRect.contains(point)
                canPan = isDragAllowed() && !(inMiddle && stage.scrolled > 0f)
                val isOnKeypad = stage.firstKeyTop?.let { point.y > it - 24 * dp } == true
                isDelivered = q > OPEN_ENOUGH && !guard.isBlocked(onScreen(point), near, isOnKeypad)
                if (isDelivered) {
                    shift = stage.restPosition(point) - point
                    deliver(event)
                }
            } else {
                mode = Mode.OUTSIDE
                isValid = guard.canCloseOutside()
            }
        } else if (stage.route == StageRoute.CAPSULE) {
            if (q > 0.12f && q < 0.97f) {
                if (surface.inflate(8 * dp).contains(point)) {
                    gestures.onReopen()
                    startOpen = stage.grab()
                    isCaught = true
                    mode = Mode.PAN
                }
            } else if (q <= 0.12f && touchRect(stage.capsuleRect).contains(point)) {
                mode = Mode.CAPSULE
            }
        } else if (stage.route == StageRoute.RESULT) {
            if (q < 0.05f && touchRect(stage.resultRect).contains(point) && point.x >= undoLeft() && guard.canUndo()) mode = Mode.RESULT
        }
        gestures.onPressed(true)
        if (mode == Mode.NONE) gestures.onPressCancelled()
    }

    private fun move(point: Offset, event: MotionEvent) {
        tracker?.addMovement(event)
        val dy = point.y - down.y
        val dx = point.x - down.x
        val isMoved = maxOf(abs(dx), abs(dy)) >= SLOP * dp
        when (mode) {
            Mode.CAPSULE -> {
                if (!isPulling) {
                    if (!isMoved) return
                    if (abs(dx) > abs(dy)) return abandon()
                    isPulling = true
                    if (dy > 0) gestures.onPressCancelled()
                }
                if (dy <= -PULL_UP * dp) {
                    val v = (-velocity() / (228 * dp)).coerceIn(0f, 14f)
                    mode = Mode.NONE
                    expand(v)
                } else {
                    stage.pullTo(if (dy > 0) 20 * dp * (1 - exp(-dy / (22 * dp))) else dy * 0.35f)
                }
            }
            Mode.PAN -> stage.dragTo(startOpen - (dy - startOffset) / stage.dragDistance)
            Mode.PANEL -> {
                if (canPan && isMoved) {
                    if (dy > 0 && dy >= abs(dx)) {
                        if (isDelivered) cancelChild(event)
                        mode = Mode.PAN
                        startOffset = dy
                        startOpen = stage.grab()
                        return
                    }
                    canPan = false
                }
                if (isDelivered) deliver(event)
            }
            Mode.RESULT, Mode.OUTSIDE -> if (isMoved) mode = Mode.NONE
            Mode.NONE -> Unit
        }
    }

    private fun abandon() {
        mode = Mode.NONE
        gestures.onPressCancelled()
    }

    private fun end(point: Offset, event: MotionEvent) {
        tracker?.addMovement(event)
        val dy = point.y - down.y
        when (mode) {
            Mode.CAPSULE -> when {
                !isPulling -> expand(null)
                dy > PULL_AWAY * dp || velocity() > 500 * dp -> gestures.onSwipeAway()
                else -> {
                    gestures.onPressCancelled()
                    stage.releasePull()
                }
            }
            Mode.RESULT -> {
                guard.arm(onScreen(down), onScreen(touchRect(stage.resultRect)))
                gestures.onUndo()
            }
            Mode.OUTSIDE -> if (isValid) gestures.onClose(null)
            Mode.PAN -> release(dy, velocity(), isCancelled = false)
            Mode.PANEL -> if (isDelivered) {
                guard.onTap(onScreen(down))
                deliver(event)
            }
            Mode.NONE -> Unit
        }
        finish()
    }

    private fun cancel(event: MotionEvent) {
        when (mode) {
            Mode.CAPSULE -> {
                gestures.onPressCancelled()
                stage.releasePull()
            }
            Mode.PAN -> release(0f, 0f, isCancelled = true)
            Mode.PANEL -> if (isDelivered) deliver(event)
            else -> Unit
        }
        finish()
    }

    private fun finish() {
        tracker?.recycle()
        tracker = null
        mode = Mode.NONE
        gestures.onPressed(false)
    }

    private fun release(dy: Float, velocity: Float, isCancelled: Boolean) {
        val isTap = isCaught && abs(dy) < SLOP * dp
        if (isTap) guard.arm(onScreen(down), null)
        val distance = stage.dragDistance
        val speed = -velocity / distance
        val isFar = (1 - stage.q) * distance > 64 * dp && velocity > -300 * dp
        if (!isTap && !isCancelled && (velocity > 600 * dp || isFar)) gestures.onClose(minOf(speed, 0f)) else stage.expand(speed)
    }

    private fun expand(velocity: Float?) {
        guard.arm(onScreen(down), onScreen(touchRect(stage.capsuleRect)))
        gestures.onCapsule(velocity)
    }

    private fun velocity(): Float = tracker?.run {
        computeCurrentVelocity(1000)
        yVelocity
    } ?: 0f

    /** 高 40 的胶囊按 48 接触摸。 */
    private fun touchRect(rect: Rect): Rect {
        val extra = (CAPSULE_TOUCH_HEIGHT - CAPSULE_HEIGHT) / 2 * dp
        return Rect(rect.left, rect.top - extra, rect.right, rect.bottom + extra)
    }

    private fun deliver(event: MotionEvent) {
        if (shift == Offset.Zero) {
            super.dispatchTouchEvent(event)
            return
        }
        val moved = MotionEvent.obtain(event)
        moved.offsetLocation(shift.x, shift.y)
        super.dispatchTouchEvent(moved)
        moved.recycle()
    }

    private fun cancelChild(event: MotionEvent) {
        val cancelled = MotionEvent.obtain(event)
        cancelled.action = MotionEvent.ACTION_CANCEL
        deliver(cancelled)
        cancelled.recycle()
        isDelivered = false
    }

    private fun onScreen(point: Offset): Offset = point + screenOrigin()

    private fun onScreen(rect: Rect): Rect = rect.translate(screenOrigin())

    private companion object {
        const val SLOP = 8
        const val PULL_UP = 14
        const val PULL_AWAY = 14
        /** 面板展开到这个程度后接受点击。 */
        const val OPEN_ENOUGH = 0.88f
    }
}

internal fun View.screenOrigin(): Offset {
    val location = IntArray(2)
    getLocationOnScreen(location)
    return Offset(location[0].toFloat(), location[1].toFloat())
}
