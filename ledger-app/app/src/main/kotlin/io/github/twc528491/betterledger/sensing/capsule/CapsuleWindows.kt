package io.github.twc528491.betterledger.sensing.capsule

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.sensing.SensingPermissions
import io.github.twc528491.betterledger.ui.common.rememberHapticSave
import io.github.twc528491.betterledger.ui.quickadd.CAPSULE_BOTTOM
import io.github.twc528491.betterledger.ui.quickadd.CAPSULE_MARGIN_BOTTOM
import io.github.twc528491.betterledger.ui.quickadd.CapsuleWindow
import io.github.twc528491.betterledger.ui.quickadd.PanelPage
import io.github.twc528491.betterledger.ui.quickadd.PanelPerformance
import io.github.twc528491.betterledger.ui.quickadd.PanelStage
import io.github.twc528491.betterledger.ui.quickadd.PanelSurroundings
import io.github.twc528491.betterledger.ui.quickadd.PanelWindow
import io.github.twc528491.betterledger.ui.quickadd.QuickAddOutcome
import io.github.twc528491.betterledger.ui.quickadd.StageCover
import io.github.twc528491.betterledger.ui.quickadd.StageGestures
import io.github.twc528491.betterledger.ui.quickadd.StageRoute
import io.github.twc528491.betterledger.ui.quickadd.StageTouchLayout
import io.github.twc528491.betterledger.ui.quickadd.TouchGuard
import io.github.twc528491.betterledger.ui.quickadd.awaitCommit
import io.github.twc528491.betterledger.ui.quickadd.screenOrigin
import io.github.twc528491.betterledger.ui.theme.Appearance
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import io.github.twc528491.betterledger.util.LocaleContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 两个悬浮窗：小窗只有胶囊那么大，大窗铺满屏幕、画变暗的背景和面板。同一时刻只有一个在画。
 *
 * 展开前先由大窗在同一像素画好胶囊，画上屏后小窗才停画；收回时反过来。因此看不出换过窗口，
 * 动画进行时也从不改窗口大小和标志。所有方法都在主线程调用。
 */
internal class CapsuleWindows(
    private val context: Context,
    private val controller: PaymentCapsuleController,
    private val appearance: Flow<Appearance>,
    private var from: CapsuleScreen?,
    private val openAccounts: () -> Unit,
) {
    private enum class Active { NONE, SMALL, BIG }

    private val manager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val scope = CoroutineScope(SupervisorJob() + AndroidUiDispatcher.Main)
    private val density = context.resources.displayMetrics.density
    private val guard = TouchGuard.shared
    private var active = Active.NONE

    /** 正在换窗口：这时小窗上又按了一下，不能再去动已经接手的大窗。 */
    private var isSwapping = false
    private var isRemoved = false
    private var velocity: Float? = null
    private var transitions: Job? = null
    private var yielding: Job? = null
    private var isPressed by mutableStateOf(false)

    /** 当前这笔，以及正在显示结果的那笔；换下一笔时两者短暂不同。 */
    private var current by mutableStateOf<CapsuleState?>(null)
    private var finished by mutableStateOf<CapsulePayment?>(null)
    private var isIgnored by mutableStateOf(false)
    private var isResult by mutableStateOf(false)

    /** 导航栏高度，由小窗的实际位置量出来，两个窗口因此总是对齐。 */
    private var navigationBar by mutableIntStateOf(0)

    private val small = Pane("Better Ledger") { onUndoLeft -> SmallContent(onUndoLeft) }
    private var big: Pane? = null

    private inner class Pane(title: String, private val content: @Composable ((() -> Float) -> Unit) -> Unit) {
        val stage = PanelStage(density)
        val cover = StageCover()
        private val owner = OverlayViewOwner()
        val view = StageTouchLayout(
            ContextThemeWrapper(LocaleContext.of(context), R.style.Theme_Ledger), stage, guard, Gestures(),
        )
        val params = LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply { this.title = title }

        fun add() {
            view.setViewTreeLifecycleOwner(owner)
            view.setViewTreeSavedStateRegistryOwner(owner)
            view.addView(
                ComposeView(view.context).apply {
                    setContent {
                        val look by appearance.collectAsState(initial = null)
                        look?.let { LedgerTheme(it) { content { left -> view.undoLeft = left } } }
                    }
                },
            )
            manager.addView(view, params)
        }

        fun remove() {
            owner.destroy()
            runCatching { manager.removeViewImmediate(view) }
        }

        fun setTouchable(isTouchable: Boolean) {
            val flags = if (isTouchable) params.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                else params.flags or LayoutParams.FLAG_NOT_TOUCHABLE
            if (flags == params.flags) return
            params.flags = flags
            runCatching { manager.updateViewLayout(view, params) }
        }
    }

    // ---- 生命周期 ----

    fun show(): Boolean {
        val state = controller.state.value ?: return false
        place(state)
        small.params.apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (CAPSULE_BOTTOM * density).toInt() - Math.round(CAPSULE_MARGIN_BOTTOM * density)
            // 全屏页面藏起导航栏时，位置不跳。
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) isFitInsetsIgnoringVisibility = true
        }
        small.cover.isDrawn = false
        if (runCatching { small.add() }.isFailure) {
            remove()
            return false
        }
        transitions = scope.launch {
            controller.state.distinctUntilChanged { a, b ->
                a?.payment === b?.payment && a?.place == b?.place && (a?.screen == null) == (b?.screen == null)
            }.collectLatest { it?.let { state -> moveTo(state) } }
        }
        scope.launch { controller.state.collect { it?.let { state -> if (state.payment === current?.payment) current = state } } }
        return true
    }

    /** 播完离开的动画再移除。 */
    fun leave() {
        transitions?.cancel()
        scope.launch {
            when (active) {
                Active.SMALL -> {
                    small.setTouchable(false)
                    small.stage.fadeAway()
                    small.stage.awaitRest()
                }
                Active.BIG -> big?.run {
                    setTouchable(false)
                    stage.collapse(StageRoute.SINK, takeVelocity())
                    stage.awaitRest()
                }
                Active.NONE -> Unit
            }
            remove()
        }
    }

    fun remove() {
        isRemoved = true
        scope.cancel()
        small.remove()
        big?.remove()
        big = null
    }

    // ---- 状态变化 ----

    /** 换窗口要等几帧，等的时候可能又来了付款：排队的笔数以现在的为准。 */
    private fun latest(state: CapsuleState): CapsuleState =
        controller.state.value?.takeIf { it.payment === state.payment }
            ?.let { state.copy(waiting = it.waiting, isBlocked = it.isBlocked) } ?: state

    private fun place(state: CapsuleState) {
        current = latest(state)
        val outcome = state.payment.uiState.value.outcome
        isResult = state.place == CapsulePlace.RESULT
        if (isResult) {
            finished = state.payment
            isIgnored = outcome == QuickAddOutcome.Ignored
        }
    }

    private suspend fun moveTo(state: CapsuleState) {
        if (state.screen == null) stopYielding()
        val isSamePayment = current?.payment === state.payment
        when {
            state.screen != null -> {
                place(state)
                hideAll()
                from = state.screen
            }
            state.place == CapsulePlace.PANEL -> {
                // 收回的路上被手指按住：面板跟着手指，松手时才决定展开还是收回。
                // 快收完时按到的已经是胶囊，往上推照常展开。
                val isCaught = active == Active.BIG && isPressed && big?.stage?.isOpen == true
                if (active != Active.BIG) {
                    // 悬浮窗不能打字；上次停在打字的地方时回到主面板。
                    if (state.payment.view.page == PanelPage.TEXT) state.payment.view.openPage(PanelPage.HOME)
                    growFrom(state)
                }
                current = latest(state)
                if (!isCaught) big?.stage?.expand(takeVelocity())
                if (state.payment.view.isFull) requestScreenWhenStill()
            }
            active == Active.BIG && isSamePayment -> {
                val pane = big ?: return
                if (state.place == CapsulePlace.RESULT) {
                    finished = state.payment
                    isIgnored = state.payment.uiState.value.outcome == QuickAddOutcome.Ignored
                    guard.holdUndo()
                    pane.stage.finish(isIgnored)
                } else {
                    pane.stage.collapse(StageRoute.CAPSULE, takeVelocity())
                }
                pane.stage.awaitRest()
                shrinkTo(state, fades = { pane.cover.capsuleShadow = it }) { pane.cover.isDrawn = false }
                rest()
            }
            else -> {
                if (active == Active.BIG) {
                    big?.run {
                        stage.collapse(StageRoute.SINK, takeVelocity())
                        stage.awaitRest()
                    }
                }
                // 只有同一笔才接在记账页画好的位置上；换了一笔就正常出现。
                val screen = from.takeIf { isSamePayment }
                from = null
                if (active == Active.SMALL && screen == null) {
                    place(state)
                    hideIdleBig()
                    small.stage.appear()
                } else {
                    // 这几帧里记账页可能已经改去显示另一笔，那就不能再动它。
                    fun left() = screen?.takeIf { controller.state.value?.screen !== it }
                    shrinkTo(state, appears = screen == null, fades = { left()?.capsuleShadow = it }) {
                        big?.cover?.isDrawn = false
                        left()?.vanish()
                    }
                }
                small.stage.awaitRest()
                rest()
            }
        }
    }

    /** 胶囊停稳：开始计时，并提前备好大窗，点下去就能动。 */
    private suspend fun rest() {
        controller.onSettled()
        delay(PREPARE_AFTER_MS)
        prepareBig()
    }

    /** 记账页启动时会占用主线程，等面板停稳再打开，动画才不会卡住。 */
    private suspend fun requestScreenWhenStill() {
        withFrameNanos { }
        val stage = big?.stage ?: return
        snapshotFlow { stage.isMoving || isPressed }.first { !it }
        controller.requestScreen()
    }

    private fun takeVelocity(): Float? = velocity.also { velocity = null }

    private fun measureNavigationBar() {
        val bottom = small.view.screenOrigin().y + small.view.height
        @Suppress("DEPRECATION")
        val screen = android.graphics.Point().also { manager.defaultDisplay.getRealSize(it) }
        if (small.view.height > 0) navigationBar = (screen.y - bottom - small.params.y).toInt().coerceAtLeast(0)
    }

    private fun prepareBig(): Pane? {
        big?.let { return it }
        measureNavigationBar()
        val pane = Pane("Better Ledger panel") { onUndoLeft -> BigContent(onUndoLeft) }
        pane.params.apply {
            width = LayoutParams.MATCH_PARENT
            height = LayoutParams.MATCH_PARENT
            flags = flags or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or LayoutParams.FLAG_NOT_TOUCHABLE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                else -> 0
            }.also { if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return@apply }
        }
        @Suppress("DEPRECATION")
        manager.defaultDisplay.supportedModes.maxOfOrNull { it.refreshRate }?.let { pane.params.preferredRefreshRate = it }
        pane.view.visibility = View.INVISIBLE
        pane.cover.isDrawn = false
        pane.view.isDragAllowed = { current?.payment?.view?.page != PanelPage.TEXT }
        pane.stage.onLayoutChanged = { isContentNew ->
            guard.holdOutside()
            if (isContentNew) guard.onContentChanged()
        }
        if (runCatching { pane.add() }.isFailure) {
            pane.remove()
            return null
        }
        big = pane
        return pane
    }

    /** 小窗 → 大窗。做到一半不能停，否则会出现两颗胶囊或一颗都没有。 */
    private suspend fun growFrom(state: CapsuleState) = withContext(NonCancellable) {
        val pane = prepareBig() ?: return@withContext controller.interrupt()
        isSwapping = true
        pane.cover.isDrawn = false
        if (!state.payment.uiState.value.finished) current = latest(state)
        pane.view.visibility = View.VISIBLE
        // 不接触摸的悬浮窗会被系统降到八成不透明，所以画内容之前就要先接触摸。
        pane.setTouchable(true)
        commit(pane)
        measureNavigationBar()
        pane.stage.isSimple = PanelPerformance.shouldSimplify(context)
        pane.stage.onOpened = { frames -> PanelPerformance.record(frames, pane.view.display?.refreshRate ?: 60f) }
        pane.stage.continueCapsule(small.stage)
        pane.cover.capsuleShadow = 0f
        pane.cover.isDrawn = true
        commit(pane)
        small.cover.isDrawn = false
        pane.cover.capsuleShadow = 1f
        commit(pane)
        small.view.visibility = View.INVISIBLE
        active = Active.BIG
        isSwapping = false
        endPress()
    }

    /** 被手指按着的窗口隐藏后收不到抬起，当作已经抬起，否则计时和换窗口会一直等。 */
    private fun endPress() {
        isPressed = false
        controller.hold(false)
    }

    /**
     * 大窗或记账页 → 小窗；[fades] 让原来的窗口淡掉胶囊的阴影，[yields] 让它停画。
     * 两个窗口上屏可能差一帧：胶囊本身两边都画着看不出来，阴影分几帧此消彼长，也就不会闪。
     */
    private suspend fun shrinkTo(
        state: CapsuleState, appears: Boolean = false, fades: (Float) -> Unit, yields: () -> Unit,
    ) = withContext(NonCancellable) {
        place(state)
        val route = if (isResult) StageRoute.RESULT else StageRoute.CAPSULE
        small.stage.jumpTo(route, isOpen = false, isIgnored = isIgnored)
        small.cover.capsuleShadow = if (appears) 1f else 0f
        small.cover.isDrawn = !appears
        small.view.visibility = View.VISIBLE
        commit(small)
        if (!appears) {
            for (step in 1..SHADOW_STEPS) {
                if (isRemoved) break
                withFrameNanos { }
                small.cover.capsuleShadow = step / SHADOW_STEPS.toFloat()
                fades(1f - small.cover.capsuleShadow)
            }
            commit(small)
        }
        yields()
        small.cover.isDrawn = true
        if (appears) small.stage.appear()
        commit(small)
        big?.run {
            view.visibility = View.INVISIBLE
            setTouchable(false)
            stage.jumpTo(StageRoute.CAPSULE, isOpen = false)
        }
        active = Active.SMALL
        endPress()
    }

    /**
     * 记账页在下面画好了同样的面板：背景变暗和阴影在 120 毫秒里此消彼长，合起来的亮度不变。
     * 面板还在动或手指按着时停下来等。
     */
    fun yieldTo(screen: CapsuleScreen, onDone: () -> Unit) {
        yielding?.cancel()
        yielding = scope.launch {
            val pane = big ?: return@launch
            pane.cover.isYielding = true
            // 记账页刚打开时会掉几帧；等画面平稳了再换，否则两边差一帧就会闪。
            awaitSteadyFrames()
            var shown = 0f
            var last = 0L
            while (shown < 1f) {
                if (pane.stage.isMoving || isPressed) {
                    snapshotFlow { !pane.stage.isMoving && !isPressed }.first { it }
                    last = 0L
                }
                withFrameNanos { time ->
                    if (last != 0L) shown += ((time - last) / 1e6f).coerceAtMost(YIELD_STEP_MS) / YIELD_MS
                    if (pane.stage.isStill) shown = 1f
                    last = time
                    shown = shown.coerceAtMost(1f)
                    screen.veil = shown
                    pane.cover.veil = 1f - shown
                }
            }
            onDone()
        }
    }

    /** 连续三帧都没有拖延；最多等十二帧。 */
    private suspend fun awaitSteadyFrames() {
        var last = withFrameNanos { it }
        var steady = 0
        repeat(12) {
            if (steady == 3) return
            val time = withFrameNanos { it }
            steady = if (time - last < 25_000_000L) steady + 1 else 0
            last = time
        }
    }

    fun stopYielding() {
        yielding?.cancel()
        yielding = null
        big?.cover?.run {
            isYielding = false
            veil = 1f
        }
    }

    /** 记账页接着显示：两个窗口都让开。 */
    private suspend fun hideAll() = withContext(NonCancellable) {
        big?.run {
            cover.isDrawn = false
            commit(this)
            view.visibility = View.INVISIBLE
            setTouchable(false)
            stage.jumpTo(StageRoute.CAPSULE, isOpen = false)
        }
        stopYielding()
        small.cover.isDrawn = false
        small.view.visibility = View.INVISIBLE
        active = Active.NONE
        endPress()
    }

    private suspend fun commit(pane: Pane) {
        if (isRemoved) return
        Snapshot.sendApplyNotifications()
        pane.stage.redraw()
        pane.view.awaitCommit()
    }

    // ---- 手势与内容 ----

    /** 没有展开就松手了：铺满屏幕的窗口不能留着，否则下面的应用会当作被遮挡。 */
    private fun hideIdleBig() {
        if (active != Active.SMALL || isSwapping || isPressed || controller.state.value?.place == CapsulePlace.PANEL) return
        big?.view?.visibility = View.INVISIBLE
    }

    private inner class Gestures : StageGestures {
        override fun onCapsule(velocity: Float?) {
            this@CapsuleWindows.velocity = velocity
            controller.expand()
        }

        override fun onSwipeAway() = controller.swipeAway()
        override fun onUndo() = controller.undo()

        override fun onClose(velocity: Float?) {
            this@CapsuleWindows.velocity = velocity
            controller.close()
            // 正在保存时关不掉：回到面板。
            if (controller.state.value?.place == CapsulePlace.PANEL) big?.stage?.expand()
        }

        override fun onReopen() = controller.expand()

        override fun onPressed(isPressed: Boolean) {
            this@CapsuleWindows.isPressed = isPressed
            controller.hold(isPressed)
            // 按下就让大窗先完成一帧，内容全透明。
            if (active != Active.SMALL || isSwapping) return
            if (isPressed) {
                big?.run {
                    cover.isDrawn = false
                    view.visibility = View.VISIBLE
                }
                return
            }
            val payment = controller.state.value?.payment
            if (payment?.uiState?.value?.isSaving != true) return hideIdleBig()
            // 正在撤销，多半马上就要展开；没撤成再收起来。
            scope.launch {
                val shown = payment.uiState.first { !it.isSaving }
                if (shown.finished) hideIdleBig()
            }
        }

        override fun onPressCancelled() {
            if (active == Active.SMALL && !isSwapping) big?.view?.visibility = View.INVISIBLE
        }
    }

    @Composable
    private fun SmallContent(onUndoLeft: (() -> Float) -> Unit) {
        val state = current
        val shown = state?.payment?.uiState?.collectAsState()?.value
        val result = finished?.let { key(it) { it.uiState.collectAsState().value } }
        CapsuleWindow(
            small.stage, small.cover, shown, state?.waiting ?: 0, result, isIgnored, isResult,
            screenWidth = LocalDensity.current.run { context.resources.displayMetrics.widthPixels },
            onExpand = controller::expand, onDismiss = controller::swipeAway, onUndo = controller::undo, onUndoLeft = onUndoLeft,
        )
    }

    @Composable
    private fun BigContent(onUndoLeft: (() -> Float) -> Unit) {
        val pane = big ?: return
        val state = current ?: return
        key(state.payment) {
            val shown by state.payment.uiState.collectAsState()
            val hapticSave = rememberHapticSave()
            LaunchedEffect(shown.outcome) {
                if (shown.outcome is QuickAddOutcome.Recorded && active == Active.BIG) hapticSave()
            }
            val bar = with(LocalDensity.current) { navigationBar.toDp() }
            PanelWindow(
                pane.stage, pane.cover, shown, state.payment.view, state.payment.actions, isIgnored,
                navigationBar, state.waiting, onUndoLeft,
            ) { width, height ->
                PanelSurroundings(
                    width = width, screenHeight = height, navigationBar = bar, waiting = state.waiting, canType = false,
                    isTypingBlocked = state.isBlocked,
                    onOpenPermission = {
                        controller.close()
                        SensingPermissions.openXiaomiPermissionEditor(context)
                    },
                    onClose = controller::close, onNeedsWindow = { scope.launch { requestScreenWhenStill() } },
                    onAddAccount = {
                        controller.close()
                        openAccounts()
                    },
                    onReload = state.payment::reload,
                )
            }
        }
    }

    private companion object {
        const val PREPARE_AFTER_MS = 400L
        const val YIELD_MS = 120f
        /** 每帧最多走这么多：两个窗口上屏差一帧时，亮度的差别也小到看不出。 */
        const val YIELD_STEP_MS = 8.5f
        const val SHADOW_STEPS = 6
    }
}

/** Compose 需要的生命周期；悬浮窗不属于任何 Activity，因此自带一份。 */
private class OverlayViewOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)

    init {
        controller.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}
