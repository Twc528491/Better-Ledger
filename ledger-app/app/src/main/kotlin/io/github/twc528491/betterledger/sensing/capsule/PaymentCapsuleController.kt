package io.github.twc528491.betterledger.sensing.capsule

import io.github.twc528491.betterledger.ui.quickadd.PanelView
import io.github.twc528491.betterledger.ui.quickadd.QuickAddActions
import io.github.twc528491.betterledger.ui.quickadd.QuickAddUiState
import io.github.twc528491.betterledger.ui.quickadd.settleAmount
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 胶囊背后的一笔待确认付款：内容、草稿与操作，悬浮窗和记账页用的是同一份。 */
interface CapsulePayment {
    val paymentId: String
    val uiState: StateFlow<QuickAddUiState>

    /** 面板停在哪里。 */
    val view: PanelView
    val actions: QuickAddActions

    fun reload()

    /** 撤销刚才的记账或忽略，回到填写状态。 */
    fun undo()
}

enum class CapsulePlace {
    /** 小胶囊，计时后自动消失。 */
    CAPSULE,

    /** 展开的面板，不计时。 */
    PANEL,

    /** 已记账或已忽略，短时间内可以撤销。 */
    RESULT,
}

data class CapsuleState(
    val payment: CapsulePayment,
    val place: CapsulePlace = CapsulePlace.CAPSULE,
    /** 排在这笔后面的付款数。 */
    val waiting: Int = 0,
    /** 记账页正在显示这一笔，悬浮窗什么都不画；为 null 时由悬浮窗显示。 */
    val screen: CapsuleScreen? = null,
    /** 系统没有让记账页弹出来：面板留在悬浮窗里，只是不能打字。 */
    val isBlocked: Boolean = false,
)

/** 正在显示一笔付款的记账页。 */
interface CapsuleScreen {
    /** 背景变暗与面板阴影画多少，0–1；悬浮窗还盖在上面时从 0 开始。 */
    var veil: Float

    /** 胶囊的阴影画多少，0–1；悬浮窗接过去时此消彼长。 */
    var capsuleShadow: Float

    /** 悬浮窗已在同一位置画好同样的胶囊：不再画任何内容，随后结束。 */
    fun vanish()
}

/** 胶囊要外界做的事，由 `SensingCoordinator` 实现。 */
interface CapsuleActions {
    /** 付款仍待确认时补一条通知；[silent] 为 true 时不响、不弹横幅。 */
    suspend fun leaveNotification(paymentId: String, silent: Boolean)

    /** 打开记账页，显示全版面板；[token] 原样交回 [PaymentCapsuleController.onScreenOpened]。 */
    fun openScreen(paymentId: String, token: Int)

    /** 不再显示这一笔，草稿可以按需清理。 */
    fun onReleased(paymentId: String)
}

/** 承载胶囊的悬浮窗。它观察 [PaymentCapsuleController.state]，自己负责动画和换窗口。 */
interface CapsuleHost {
    /** 现在能否显示：有权限、已解锁、亮屏、竖屏。 */
    fun canShow(): Boolean

    /**
     * 添加窗口；系统拒绝时返回 false。
     * [from] 不为空时，第一颗胶囊接在记账页已经画好的位置上，画好后让它消失。
     */
    fun attach(controller: PaymentCapsuleController, from: CapsuleScreen? = null): Boolean

    /** 记账页已经在悬浮窗下面画好同样的面板：平稳地让给它，完成后调用 [onDone]。 */
    fun yieldTo(screen: CapsuleScreen, onDone: () -> Unit) {
        screen.veil = 1f
        onDone()
    }

    /** 不让了，悬浮窗继续显示。 */
    fun stopYielding() = Unit

    /** 移除窗口；[isImmediate] 为 false 时先播完离开的动画。 */
    fun detach(isImmediate: Boolean)

    /** 按无障碍设置里的“操作等待时间”放宽 [baseMs]。 */
    fun timeoutMs(baseMs: Long): Long = baseMs
}

/** 记账页打开后该怎么做。 */
enum class ScreenEntry {
    /** 从胶囊展开来的：静止地接着显示，画好后调用 [PaymentCapsuleController.onScreenReady]。 */
    CONTINUE,

    /** 从通知、待确认列表进入：立即由记账页负责。 */
    DIRECT,

    /** 来晚了：付款已经处理、关掉，或面板决定留在悬浮窗里。应当直接结束，什么都不画。 */
    STALE,
}

/** 没有悬浮窗能力时使用：永远不显示。 */
object NoCapsuleHost : CapsuleHost {
    override fun canShow() = false
    override fun attach(controller: PaymentCapsuleController, from: CapsuleScreen?) = false
    override fun detach(isImmediate: Boolean) = Unit
}

/**
 * 付款弹窗的状态机：小胶囊 → 面板 → 结果（可撤销）。
 *
 * - 同一时间只显示一笔，其余排队依次显示；面板或记账页开着时队伍暂停，不清空；
 * - 胶囊消失不等于忽略：付款留在待确认收件箱，并补一条静音通知；
 * - 锁屏、横屏等不能再显示时 [interrupt]，全部改用通知；
 * - 同一笔付款不会既有胶囊又有通知：[offer] 返回 true 后由这里负责，离开时才发通知。
 *
 * 记账、忽略和撤销都由 [CapsulePayment] 自己完成，这里只看结果。所有方法都必须在主线程调用。
 */
class PaymentCapsuleController(
    private val scope: CoroutineScope,
    private val host: CapsuleHost,
    private val actions: CapsuleActions,
    /** 设置里的“悬浮胶囊”开着。 */
    private val isEnabled: () -> Boolean = { true },
) {
    private val _state = MutableStateFlow<CapsuleState?>(null)
    val state: StateFlow<CapsuleState?> = _state.asStateFlow()

    private val queue = ArrayDeque<CapsulePayment>()
    private var isAttached = false
    private var timer: Job? = null
    private var watch: Job? = null
    private var isHeld = false

    /** 这笔付款没有通知，离开时要补一条。从通知打开的付款，通知还在。 */
    private var owesNotification = false

    /** 正在等记账页打开；作废后迟到的记账页会自己结束。 */
    private class ScreenRequest(val payment: CapsulePayment, val token: Int) {
        var screen: CapsuleScreen? = null
    }

    private var request: ScreenRequest? = null
    private var requestTimeout: Job? = null
    private var lastToken = 0

    /** @return 胶囊是否接手这笔付款；false 时应改用通知。 */
    fun offer(payment: CapsulePayment): Boolean {
        val current = _state.value
        if (current?.payment?.paymentId == payment.paymentId) {
            // 同一笔付款有了新信息（例如与银行短信合并），内容由草稿自己更新。
            if (current.place == CapsulePlace.CAPSULE) startTimer()
            if (current.screen == null) owesNotification = true
            // 从胶囊展开到记账页的，离开时会补通知；从通知打开的，通知还在，由通知更新。
            return owesNotification
        }
        if (!host.canShow()) return false
        if (current == null) return show(payment, CapsulePlace.CAPSULE)
        if (queue.none { it.paymentId == payment.paymentId }) queue.addLast(payment)
        _state.value = current.copy(waiting = queue.size)
        return true
    }

    /** 点胶囊或上滑：展开成面板。收回的路上再点一次也是它。 */
    fun expand() {
        val current = _state.value ?: return
        if (current.place != CapsulePlace.CAPSULE) return
        timer?.cancel()
        current.payment.view.isAmountFresh = true
        _state.value = current.copy(place = CapsulePlace.PANEL)
    }

    /** ×、点面板以外、往下拖：缩回胶囊，重新计时。已经处理过的付款直接离开。 */
    fun close() {
        val current = _state.value ?: return
        if (current.place != CapsulePlace.PANEL || current.screen != null) return
        val shown = current.payment.uiState.value
        if (shown.isSaving) return
        cancelRequest()
        if (shown.alreadyHandled || shown.notFound) return advance()
        settleAmount(current.payment.view, current.payment.actions)
        _state.value = current.copy(place = CapsulePlace.CAPSULE, isBlocked = false)
        startTimer()
    }

    /** 往下拨走胶囊：付款改留通知。 */
    fun swipeAway() {
        when (_state.value?.place) {
            CapsulePlace.CAPSULE -> leaveAndAdvance()
            CapsulePlace.RESULT -> advance()
            CapsulePlace.PANEL, null -> Unit
        }
    }

    fun undo() {
        val current = _state.value ?: return
        if (current.place != CapsulePlace.RESULT) return
        timer?.cancel()
        current.payment.undo()
    }

    /** 手指按着时不计时；抬起后重新计时。 */
    fun hold(isPressed: Boolean) {
        if (isHeld == isPressed) return
        isHeld = isPressed
        if (isPressed) timer?.cancel() else startTimer()
    }

    /** 胶囊或结果已经停稳：从这时起算停留时间。 */
    fun onSettled() = startTimer()

    // ---- 记账页 ----

    /** 全版面板要用到键盘和返回键：打开记账页接着显示。由悬浮窗在面板停稳后调用。 */
    fun requestScreen() {
        val current = _state.value ?: return
        if (current.place != CapsulePlace.PANEL || current.screen != null || current.isBlocked || request != null) return
        val shown = current.payment.uiState.value
        if (shown.isSaving || shown.finished) return
        val created = ScreenRequest(current.payment, ++lastToken)
        request = created
        requestTimeout = scope.launch {
            delay(SCREEN_TIMEOUT_MS)
            if (request !== created) return@launch
            cancelRequest()
            _state.value = _state.value?.copy(isBlocked = true)
            created.payment.view.openPendingText()
        }
        actions.openScreen(created.payment.paymentId, created.token)
    }

    private fun cancelRequest() {
        if (request?.screen != null) host.stopYielding()
        request = null
        requestTimeout?.cancel()
    }

    /**
     * 记账页打开了一笔付款；[token] 为从胶囊打开时带上的编号。
     * 从通知、待确认列表进入时，正在显示的胶囊排到后面。
     */
    fun onScreenOpened(payment: CapsulePayment, screen: CapsuleScreen, token: Int? = null): ScreenEntry {
        val current = _state.value
        val isSame = current?.payment?.paymentId == payment.paymentId
        if (token != null) {
            if (request?.token == token && request?.payment === payment) return ScreenEntry.CONTINUE
            // 旋转后重建的记账页仍然带着原来的编号。
            if (!isSame || current?.screen == null) return ScreenEntry.STALE
        }
        cancelRequest()
        timer?.cancel()
        val wasQueued = queue.removeAll { it.paymentId == payment.paymentId }
        if (current != null && !isSame) {
            when {
                current.place == CapsulePlace.RESULT -> releaseFinished(current.payment)
                // 记账页里换了一笔。
                current.screen != null -> leave(current.payment.paymentId)
                else -> queue.addFirst(current.payment)
            }
        }
        // 排队的付款没有通知。
        if (!isSame) owesNotification = wasQueued
        _state.value = CapsuleState(payment, CapsulePlace.PANEL, queue.size, screen)
        watch(payment)
        detachHost(isImmediate = false)
        return ScreenEntry.DIRECT
    }

    /** 记账页还有没有事做：付款已经关掉、记好或换了一笔时没有，应当直接结束。 */
    fun needsScreen(payment: CapsulePayment, screen: CapsuleScreen): Boolean {
        val current = _state.value?.takeIf { it.payment === payment } ?: return false
        return current.screen === screen || request?.payment === payment
    }

    /** 记账页已经画好同样的面板：交给它显示。 */
    fun onScreenReady(screen: CapsuleScreen) {
        val ready = request ?: return
        requestTimeout?.cancel()
        ready.screen = screen
        host.yieldTo(screen) {
            val current = _state.value
            if (request !== ready || current?.payment !== ready.payment || current.place != CapsulePlace.PANEL) return@yieldTo
            request = null
            _state.value = current.copy(screen = screen)
        }
    }

    /** 能不能缩回胶囊；不能时（关了悬浮胶囊、没有权限、横屏）记账页整块收起，记完改用静音通知。 */
    fun canShowCapsule(): Boolean = isEnabled() && host.canShow()

    /** 记账页已经把面板收成胶囊或结果胶囊：悬浮窗在原处接着显示。 */
    fun onScreenCollapsed(screen: CapsuleScreen, place: CapsulePlace) {
        val current = _state.value?.takeIf { it.screen === screen } ?: return screen.vanish()
        owesNotification = true
        _state.value = current.copy(place = place, screen = null)
        if (!isAttached && !attachHost(from = screen)) {
            screen.vanish()
            if (place == CapsulePlace.RESULT) advance() else leaveAndAdvance()
            return
        }
        startTimer()
    }

    /** 记账页关掉了，没有回到胶囊。 */
    fun onScreenClosed(screen: CapsuleScreen) {
        // 还没换过去就被关掉：面板留在悬浮窗里。
        if (request?.screen === screen) cancelRequest()
        val current = _state.value?.takeIf { it.screen === screen } ?: return
        if (current.payment.uiState.value.finished || !owesNotification) advance() else leaveAndAdvance()
    }

    /** 重建的记账页还没接上就得结束（例如正好锁屏）：原来那个页面不会再来说明，由这里当作关掉。 */
    fun onScreenLost(paymentId: String) {
        val current = _state.value?.takeIf { it.payment.paymentId == paymentId } ?: return
        current.screen?.let(::onScreenClosed)
    }

    // ---- 其他 ----

    fun isShowing(paymentId: String): Boolean =
        _state.value?.payment?.paymentId == paymentId || queue.any { it.paymentId == paymentId }

    /** 付款已在别处记账、忽略或删除。 */
    fun onHandled(paymentId: String) {
        val current = _state.value ?: return
        if (current.payment.paymentId == paymentId) {
            val shown = current.payment.uiState.value
            // 正在保存或已经有结果的，是它自己记的。
            if (shown.isSaving || shown.finished) return
            if (current.place == CapsulePlace.CAPSULE) advance() else current.payment.reload()
            return
        }
        if (queue.removeAll { it.paymentId == paymentId }) {
            actions.onReleased(paymentId)
            _state.value = current.copy(waiting = queue.size)
        }
    }

    /** 锁屏、横屏、关闭开关等：立即收起，待确认的付款全部改用通知。记账页自己决定要不要关。 */
    fun interrupt() {
        val current = _state.value ?: return
        val waiting = queue.map { it.paymentId }
        queue.clear()
        detachHost(isImmediate = true)
        cancelRequest()
        if (current.screen != null) {
            _state.value = current.copy(waiting = 0)
        } else {
            timer?.cancel()
            watch?.cancel()
            _state.value = null
            if (current.payment.uiState.value.finished) releaseFinished(current.payment) else leave(current.payment.paymentId)
        }
        waiting.forEach { leave(it, silent = false) }
    }

    private fun show(payment: CapsulePayment, place: CapsulePlace): Boolean {
        owesNotification = true
        _state.value = CapsuleState(payment, place, queue.size)
        if (!isAttached && !attachHost(from = null)) {
            _state.value = null
            return false
        }
        watch(payment)
        startTimer()
        return true
    }

    private fun attachHost(from: CapsuleScreen?): Boolean {
        isAttached = host.canShow() && host.attach(this, from)
        return isAttached
    }

    private fun detachHost(isImmediate: Boolean) {
        if (isAttached) host.detach(isImmediate)
        isAttached = false
    }

    private fun watch(payment: CapsulePayment) {
        watch?.cancel()
        watch = scope.launch { payment.uiState.collect { onPaymentChanged(payment, it) } }
    }

    private fun onPaymentChanged(payment: CapsulePayment, shown: QuickAddUiState) {
        val current = _state.value?.takeIf { it.payment === payment } ?: return
        when {
            current.place == CapsulePlace.PANEL && current.screen == null && shown.finished -> {
                cancelRequest()
                _state.value = current.copy(place = CapsulePlace.RESULT)
                startTimer()
            }
            current.place == CapsulePlace.RESULT && !shown.isSaving -> if (shown.finished) {
                // 没撤成就仍是已记账，留着按钮可以再点。
                if (timer?.isActive != true) startTimer()
            } else {
                timer?.cancel()
                owesNotification = true
                _state.value = current.copy(place = CapsulePlace.PANEL)
            }
            current.place == CapsulePlace.CAPSULE && (shown.alreadyHandled || shown.notFound) -> advance()
        }
    }

    /** 不再显示已处理的付款；正在撤销时等它做完，撤成了就补一条通知。 */
    private fun releaseFinished(payment: CapsulePayment) {
        if (!payment.uiState.value.isSaving) return actions.onReleased(payment.paymentId)
        scope.launch {
            val shown = payment.uiState.first { !it.isSaving }
            when {
                isShowing(payment.paymentId) -> Unit
                shown.finished -> actions.onReleased(payment.paymentId)
                else -> leave(payment.paymentId)
            }
        }
    }

    private fun leave(paymentId: String, silent: Boolean = true) {
        actions.onReleased(paymentId)
        scope.launch { actions.leaveNotification(paymentId, silent) }
    }

    private fun leaveAndAdvance() {
        val paymentId = _state.value?.payment?.paymentId ?: return
        advance(releases = false)
        leave(paymentId)
    }

    /** 显示下一笔；没有了就移除窗口。 */
    private fun advance(releases: Boolean = true) {
        timer?.cancel()
        watch?.cancel()
        cancelRequest()
        val previous = _state.value?.payment
        while (true) {
            val next = queue.removeFirstOrNull()
            if (next == null) {
                _state.value = null
                detachHost(isImmediate = false)
                break
            }
            // 排队期间已经处理掉的不再显示。
            if (next.uiState.value.run { finished || alreadyHandled || notFound }) {
                actions.onReleased(next.paymentId)
                continue
            }
            if (show(next, CapsulePlace.CAPSULE)) break
            leave(next.paymentId, silent = false)
        }
        if (releases) previous?.let(::releaseFinished)
    }

    private fun startTimer() {
        timer?.cancel()
        val current = _state.value ?: return
        if (isHeld || current.screen != null) return
        // 正在撤销：手指抬起时不能又开始计时，否则面板回来后会突然消失。
        if (current.place == CapsulePlace.RESULT && current.payment.uiState.value.isSaving) return
        val (duration, onTimeout) = when (current.place) {
            CapsulePlace.CAPSULE -> CAPSULE_MS to ::leaveAndAdvance
            CapsulePlace.RESULT -> RESULT_MS to { advance() }
            CapsulePlace.PANEL -> return
        }
        timer = scope.launch {
            delay(host.timeoutMs(duration))
            timer = null
            onTimeout()
        }
    }

    companion object {
        const val CAPSULE_MS = 8_000L
        const val RESULT_MS = 3_000L

        /** 记账页这么久还没画出来，就当作被系统拦下了。 */
        const val SCREEN_TIMEOUT_MS = 1_000L
    }
}
