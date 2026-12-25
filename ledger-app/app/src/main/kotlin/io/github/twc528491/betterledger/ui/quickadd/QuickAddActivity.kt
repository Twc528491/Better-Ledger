package io.github.twc528491.betterledger.ui.quickadd

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.twc528491.betterledger.LedgerApplication
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.navigation.MainPage
import io.github.twc528491.betterledger.sensing.capsule.CapsulePlace
import io.github.twc528491.betterledger.sensing.capsule.CapsuleScreen
import io.github.twc528491.betterledger.sensing.capsule.PaymentCapsuleController
import io.github.twc528491.betterledger.sensing.capsule.ScreenEntry
import io.github.twc528491.betterledger.ui.common.rememberHapticSave
import io.github.twc528491.betterledger.ui.theme.LedgerTheme
import io.github.twc528491.betterledger.util.AppLanguage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 记账小窗：透明的独立 Activity，面板贴着屏幕底部。返回键和系统键盘在这里正常可用。
 *
 * - 在 Manifest 中配置 `excludeFromRecents="true"`、`taskAffinity=""`、`launchMode="singleInstance"`；
 * - 保存、忽略或关闭后直接 `finish()`，不拉起 `MainActivity`；
 * - 锁屏时立刻关闭，付款留在通知与待确认列表，填过的内容留在草稿里；
 * - 不展示账户余额、本月支出或任何历史账单；安全锁开启时没有已有商家可选。
 *
 * 背景变暗和进出动画都由面板自己画，系统的窗口动画全部关掉。
 */
class QuickAddActivity : ComponentActivity() {

    private lateinit var editors: QuickAddEditors
    private lateinit var stage: PanelStage
    private val cover = StageCover()
    private val guard = TouchGuard.shared
    private val activePaymentId = mutableStateOf<String?>(null)
    private val reloadNonce = mutableIntStateOf(0)
    private var closing: Job? = null
    private lateinit var controller: PaymentCapsuleController

    /** 从胶囊展开来的：收起时缩回胶囊；否则整块沉到屏幕下面。 */
    private var isFromCapsule = false
    private val screen = object : CapsuleScreen {
        override var veil: Float by cover::veil
        override var capsuleShadow: Float by cover::capsuleShadow

        override fun vanish() {
            cover.isDrawn = false
            lifecycleScope.launch {
                window.decorView.awaitCommit()
                finish()
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }

        // 锁屏禁弹：锁屏状态下立刻关闭，绝不展示记账小窗。
        val paymentId = intent?.getStringExtra(EXTRA_PAYMENT_ID)?.takeIf { it.isNotBlank() }
        val container = (application as LedgerApplication).container
        editors = container.sensingCoordinator.quickAddEditors
        controller = container.sensingCoordinator.capsule
        if (isDeviceLocked() || paymentId == null) {
            paymentId?.let(controller::onScreenLost)
            finish()
            return
        }
        activePaymentId.value = paymentId

        // 安全锁开启时同步阻止系统截取小窗缩略图/截屏（与 MainActivity 策略一致）。
        lifecycleScope.launch {
            container.settings.securityLockEnabled.collect { enabled ->
                applyRecentsPrivacy(enabled)
            }
        }

        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false

        stage = PanelStage(resources.displayMetrics.density)
        stage.isSimple = PanelPerformance.shouldSimplify(this)
        stage.onOpened = { frames -> PanelPerformance.record(frames, window.decorView.display?.refreshRate ?: 60f) }
        // 旋转、换深色后重建：直接是打开的样子。
        val isRestored = savedInstanceState != null
        val editor = editors.of(paymentId)
        val entry = controller.onScreenOpened(editor, screen, intent.token())
        if (entry == ScreenEntry.STALE) {
            finish()
            return
        }
        cover.veil = if (entry == ScreenEntry.CONTINUE) 0f else 1f
        isFromCapsule = entry == ScreenEntry.CONTINUE || savedInstanceState?.getBoolean(STATE_FROM_CAPSULE) == true
        stage.jumpTo(if (isFromCapsule) StageRoute.CAPSULE else StageRoute.SINK, isOpen = isRestored || isFromCapsule)
        editor.view.isFull = true
        if (!isRestored && !isFromCapsule) editor.view.openPage(PanelPage.HOME)

        val touches = StageTouchLayout(
            this, stage, guard,
            object : StageGestures {
                override fun onClose(velocity: Float?) = close(velocity)
                override fun onReopen() {
                    closing?.cancel()
                    currentView()?.isAmountFresh = true
                }
            },
        )
        touches.isDragAllowed = { currentView()?.page != PanelPage.TEXT }
        stage.onLayoutChanged = { isContentNew ->
            guard.holdOutside()
            if (isContentNew) guard.onContentChanged()
        }
        touches.addView(ComposeView(this).apply { setContent { Content(container.appearance, isRestored) } })
        setContentView(touches)
    }

    private fun currentView(): PanelView? = activePaymentId.value?.let(editors::find)?.view

    @Composable
    private fun Content(
        appearance: kotlinx.coroutines.flow.Flow<io.github.twc528491.betterledger.ui.theme.Appearance>,
        isRestored: Boolean,
    ) {
        val currentAppearance by appearance.collectAsStateWithLifecycle(initialValue = null)
        val currentPaymentId by activePaymentId
        val currentReloadNonce by reloadNonce
        val editor = currentPaymentId?.let { remember(it) { editors.of(it) } } ?: return
        LaunchedEffect(editor, currentReloadNonce) {
            // 从胶囊接着显示时内容已经在了，不重新读取。
            if (editor.uiState.value.loading || !isFromCapsule || currentReloadNonce > 0) editor.load()
        }
        val capsule by controller.state.collectAsStateWithLifecycle()
        LaunchedEffect(capsule, editor) {
            if (closing == null && !controller.needsScreen(editor, screen)) {
                cover.isDrawn = false
                finish()
            }
        }
        LaunchedEffect(capsule?.screen === screen) {
            if (capsule?.screen === screen) editor.view.openPendingText()
        }
        val state by editor.uiState.collectAsStateWithLifecycle()
        val look = currentAppearance ?: return
        LedgerTheme(look) {
            val hapticSave = rememberHapticSave()
            LaunchedEffect(Unit) {
                when {
                    isFromCapsule -> {
                        window.decorView.awaitCommit()
                        controller.onScreenReady(screen)
                    }
                    !isRestored -> {
                        // 一般几十毫秒就读完；等一下，升起来的就是完整的内容。
                        withTimeoutOrNull(120) { editor.uiState.first { !it.loading } }
                        stage.expand()
                    }
                }
            }
            LaunchedEffect(state.outcome) {
                val outcome = state.outcome ?: return@LaunchedEffect
                if (capsule?.screen !== screen) return@LaunchedEffect
                if (outcome is QuickAddOutcome.Recorded) hapticSave()
                showResult(state, outcome)
            }
            BackHandler {
                if (editor.view.page == PanelPage.HOME) close() else {
                    leaveAmount(editor.view, editor)
                    if (editor.view.page != PanelPage.HOME) editor.view.back()
                }
            }
            QuickAddContent(
                stage, cover, state, editor.view, editor, ::close, ::openAccounts, { reloadNonce.intValue += 1 }, capsule?.waiting ?: 0,
            )
        }
    }

    /** 收起：付款留在待确认，改过的内容留在草稿里。 */
    private fun close(velocity: Float? = null) {
        val editor = activePaymentId.value?.let(editors::find)
        val state = editor?.uiState?.value
        if (closing?.isActive == true) return
        if (state?.isSaving == true) return stage.expand()
        editor?.let { settleAmount(it.view, it) }
        val returns = isFromCapsule && controller.canShowCapsule() && state?.alreadyHandled != true && state?.notFound != true
        stage.collapse(if (returns) StageRoute.CAPSULE else StageRoute.SINK, velocity)
        closing = lifecycleScope.launch {
            stage.awaitRest()
            if (returns) controller.onScreenCollapsed(screen, CapsulePlace.CAPSULE) else {
                controller.onScreenClosed(screen)
                finish()
            }
        }
    }

    /** 按下的按钮变成结果胶囊，停稳后由悬浮窗接着显示；不能显示悬浮窗时用静音通知代替。 */
    private fun showResult(state: QuickAddUiState, outcome: QuickAddOutcome) {
        val payment = state.payment ?: return close()
        val showsCapsule = controller.canShowCapsule()
        if (showsCapsule) {
            guard.holdUndo()
            stage.finish(isIgnored = outcome == QuickAddOutcome.Ignored)
        } else {
            stage.collapse(StageRoute.SINK)
            (application as LedgerApplication).container.sensingCoordinator.notifyResult(
                payment.id, state.categories.firstOrNull { it.id == state.categoryId }?.name,
                state.type == TransactionType.TRANSFER, outcome,
            )
        }
        closing = lifecycleScope.launch {
            stage.awaitRest()
            if (showsCapsule) controller.onScreenCollapsed(screen, CapsulePlace.RESULT) else {
                controller.onScreenClosed(screen)
                finish()
            }
        }
    }

    /** 还没有账户：打开应用的资产页去建一个。 */
    private fun openAccounts() {
        (application as LedgerApplication).container.openMainPage(this, MainPage.ACCOUNTS)
        close()
    }

    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isDeviceLocked()) {
            finish()
            return
        }
        val paymentId = intent.getStringExtra(EXTRA_PAYMENT_ID)?.takeIf { it.isNotBlank() } ?: return
        if (!::stage.isInitialized) return
        val editor = editors.of(paymentId)
        val entry = controller.onScreenOpened(editor, screen, intent.token())
        if (entry == ScreenEntry.STALE) return
        closing?.cancel()
        closing = null
        cover.veil = if (entry == ScreenEntry.CONTINUE) 0f else 1f
        isFromCapsule = entry == ScreenEntry.CONTINUE
        editor.view.isFull = true
        activePaymentId.value = paymentId
        reloadNonce.intValue += 1
        cover.capsuleShadow = 1f
        cover.isDrawn = true
        if (isFromCapsule) {
            stage.jumpTo(StageRoute.CAPSULE, isOpen = true)
            lifecycleScope.launch {
                window.decorView.awaitCommit()
                controller.onScreenReady(screen)
            }
        } else {
            stage.route = StageRoute.SINK
            stage.expand()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_FROM_CAPSULE, isFromCapsule)
    }

    /** 回到桌面、熄屏或切到别的应用：不留在后台，草稿还在。 */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations || !::controller.isInitialized) return
        controller.onScreenClosed(screen)
        finish()
    }

    override fun onDestroy() {
        if (isFinishing && ::controller.isInitialized) {
            controller.onScreenClosed(screen)
            activePaymentId.value?.takeUnless(controller::isShowing)?.let(editors::release)
        }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        if (isDeviceLocked()) {
            finish()
        }
    }

    private fun isDeviceLocked(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isKeyguardLocked || km.isDeviceLocked
    }

    private fun applyRecentsPrivacy(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!hide)
        } else if (hide) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    companion object {
        const val EXTRA_PAYMENT_ID = "extra_payment_id"
        private const val EXTRA_TOKEN = "extra_token"
        private const val STATE_FROM_CAPSULE = "from_capsule"

        private fun Intent.token(): Int? = getIntExtra(EXTRA_TOKEN, 0).takeIf { it != 0 }

        /** [token] 只在从胶囊展开时带上。 */
        fun createIntent(context: Context, paymentId: String, token: Int? = null): Intent =
            Intent(context, QuickAddActivity::class.java).apply {
                putExtra(EXTRA_PAYMENT_ID, paymentId)
                token?.let { putExtra(EXTRA_TOKEN, it) }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
    }
}

/** 小窗里的面板；界面测试也用它。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickAddContent(
    stage: PanelStage,
    cover: StageCover,
    state: QuickAddUiState,
    view: PanelView,
    actions: QuickAddActions,
    onClose: () -> Unit,
    onAddAccount: () -> Unit = {},
    onReload: () -> Unit = {},
    waiting: Int = 0,
) {
    val density = LocalDensity.current
    val navigationBar = WindowInsets.navigationBarsIgnoringVisibility.getBottom(density)
    val keyboard = keyboardHeight(view)
    PanelWindow(
        stage, cover, state, view, actions,
        isIgnored = state.outcome == QuickAddOutcome.Ignored, navigationBar = navigationBar, waiting = waiting,
    ) { width, height ->
        PanelSurroundings(
            width = width, screenHeight = height,
            navigationBar = with(density) { navigationBar.toDp() }, keyboard = keyboard,
            onClose = onClose, onAddAccount = onAddAccount, onReload = onReload,
        )
    }
}

/**
 * 系统键盘升起后的高度。只读目标值，由面板用自己的动画走过去；
 * 键盘还没报出高度时先用上次的，面板只动一次。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun keyboardHeight(view: PanelView): Dp {
    val density = LocalDensity.current
    val target = with(density) { WindowInsets.imeAnimationTarget.getBottom(density).toDp() }
    val isTyping = view.page == PanelPage.TEXT
    var isExpected by remember(isTyping) { mutableStateOf(isTyping) }
    LaunchedEffect(isTyping, target > 0.dp) {
        if (target > 0.dp) {
            view.keyboard = target
            isExpected = false
        } else if (isExpected) {
            // 接了实体键盘时不会升起来。
            delay(600)
            isExpected = false
        }
    }
    return when {
        !isTyping -> 0.dp
        target > 0.dp -> target
        isExpected -> view.keyboard
        else -> 0.dp
    }
}
