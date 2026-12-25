package io.github.twc528491.betterledger.ui.quickadd

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.view.Choreographer
import android.view.View
import android.view.ViewTreeObserver
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** 等这个窗口的下一帧提交上屏。窗口被系统遮住、画不出来时不会一直等。 */
internal suspend fun View.awaitCommit() {
    withTimeoutOrNull(COMMIT_TIMEOUT_MS) {
        suspendCancellableCoroutine { waiting ->
            afterCommit { if (waiting.isActive) waiting.resume(Unit) }
        }
    }
}

private const val COMMIT_TIMEOUT_MS = 400L

private fun View.afterCommit(run: () -> Unit) {
    val next = { Choreographer.getInstance().postFrameCallback { run() } }
    val observer = viewTreeObserver
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        observer.registerFrameCommitCallback { post { next() } }
    } else {
        observer.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
            private var isDone = false
            override fun onDraw() {
                if (isDone) return
                isDone = true
                post {
                    viewTreeObserver.removeOnDrawListener(this)
                    next()
                }
            }
        })
    }
    invalidate()
}

/** 什么时候用简化的动画：面板内容合成一层淡入，图标不飞。 */
internal object PanelPerformance {
    private val recent = ArrayDeque<Float>()

    /** 一次展开里每两帧的间隔，毫秒；看有多少没赶上屏幕刷新。 */
    fun record(intervals: List<Float>, refreshRate: Float) {
        if (intervals.size < 5 || refreshRate <= 0f) return
        recent.addLast(intervals.count { it > 1.5f * 1000f / refreshRate } / intervals.size.toFloat())
        if (recent.size > 3) recent.removeFirst()
    }

    fun shouldSimplify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true ||
            (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true ||
            recent.size == 3 && recent.average() > 0.2
}
