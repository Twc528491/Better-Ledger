package io.github.twc528491.betterledger.ui.quickadd

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** 付款面板动画的参数与公式（纯计算）。弹簧一律临界阻尼，不回弹。 */
internal object PanelMotion {
    const val OPEN = 450f
    const val CLOSE = 560f
    const val SAVE = 480f
    const val RESIZE = 600f
    const val APPEAR = 420f
    const val PULL = 900f

    val Out: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val Accelerate: Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f)

    /** [x] 从 [a] 到 [b] 时由 0 平滑走到 1。 */
    fun window(x: Float, a: Float, b: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}

/** 一个会动的数值。任何时候改目标都从当前值和当前速度继续；时间以秒计，由调用方给出。 */
internal class Track(initial: Float = 0f) {
    private var from = initial
    private var speed = 0f
    private var stiffness = 0f
    private var seconds = 0f
    private var easing: Easing = LinearEasing
    private var startedAt = 0.0
    var target = initial
        private set
    var isRunning = false
        private set

    fun value(now: Double): Float {
        if (!isRunning) return from
        val t = (now - startedAt).toFloat()
        if (t <= 0f) return from
        if (stiffness == 0f) return PanelMotion.lerp(from, target, easing.transform((t / seconds).coerceIn(0f, 1f)))
        val w = sqrt(stiffness)
        val distance = from - target
        return target + (distance + (speed + w * distance) * t) * exp(-w * t)
    }

    /** 每秒变化量。 */
    fun velocity(now: Double): Float {
        if (!isRunning || stiffness == 0f) return 0f
        val t = (now - startedAt).toFloat()
        if (t <= 0f) return speed
        val w = sqrt(stiffness)
        val c = speed + w * (from - target)
        return (speed - w * c * t) * exp(-w * t)
    }

    fun put(value: Float) {
        from = value
        target = value
        speed = 0f
        isRunning = false
    }

    fun spring(now: Double, to: Float, stiffness: Float, velocity: Float? = null, delay: Double = 0.0) {
        val current = value(now)
        val v = velocity ?: velocity(now)
        if (current == to && v == 0f) return put(to)
        from = current
        speed = v
        target = to
        this.stiffness = stiffness
        startedAt = now + delay
        isRunning = true
    }

    fun tween(now: Double, to: Float, seconds: Float, easing: Easing = LinearEasing) {
        val current = value(now)
        if (current == to) return put(to)
        from = current
        speed = 0f
        target = to
        stiffness = 0f
        this.seconds = seconds
        this.easing = easing
        startedAt = now
        isRunning = true
    }

    /** 当前值加上 [by]，再回到 0：内容排到新位置后，从旧位置滑过来。 */
    fun shift(now: Double, by: Float) {
        val current = value(now) + by
        val v = velocity(now)
        put(current)
        spring(now, 0f, PanelMotion.RESIZE, v)
    }

    /** 接过 [other] 的当前值、速度和目标；两边各用自己的时钟。 */
    fun continueFrom(other: Track, otherNow: Double, now: Double) {
        put(other.value(otherNow))
        if (other.isRunning) spring(now, other.target, other.stiffness.takeIf { it > 0f } ?: PanelMotion.APPEAR, other.velocity(otherNow))
    }

    /** 已经走到时停下；返回是否还在动。[tolerance] 以内看作到了。 */
    fun advance(now: Double, tolerance: Float): Boolean {
        if (!isRunning) return false
        val t = now - startedAt
        val done = when {
            t < 0 -> false
            stiffness == 0f -> t >= seconds
            else -> abs(value(now) - target) < tolerance && abs(velocity(now)) < tolerance * 40
        }
        if (done) put(target)
        return isRunning
    }
}
