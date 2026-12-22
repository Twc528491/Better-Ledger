package io.github.twc528491.betterledger.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import io.github.twc528491.betterledger.ui.common.FIGURE_TRANSITION_MS
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 四个主页面，顺序与底部导航一致。 */
enum class MainPage { HOME, BILLS, STATISTICS, ACCOUNTS }

/**
 * 四个主页面的位置。左右滑动时页面与导航的选中底色都跟着手指；点按导航时，相邻页滑过去，
 * 隔着的页直接淡入，不把中间的页面依次闪一遍。
 */
@Stable
class MainPagerState internal constructor(internal val pager: PagerState, private val scope: CoroutineScope) {
    private var jump by mutableFloatStateOf(0f)
    private var jumping by mutableStateOf(false)
    private var ticket = 0
    private var job: Job? = null

    /** 隔页切换时的淡出淡入。 */
    internal var contentAlpha by mutableFloatStateOf(1f)
        private set

    /** 当前页：滑过一半时就变。 */
    val current: MainPage get() = MainPage.entries[pager.currentPage]

    /** 导航里选中底色的位置，0 为首页；滑动时连续变化。 */
    val position: Float get() = if (jumping) jump else pager.currentPage + pager.currentPageOffsetFraction

    fun goTo(page: MainPage) {
        val target = page.ordinal
        val from = position
        val mine = ++ticket
        job?.cancel()
        jumping = abs(target - from) > 1f
        jump = from
        if (!jumping) contentAlpha = 1f
        job = scope.launch {
            try {
                if (!jumping) {
                    pager.animateScrollToPage(target, animationSpec = tween(FIGURE_TRANSITION_MS))
                } else {
                    coroutineScope {
                        launch { animate(from, target.toFloat(), animationSpec = tween(FIGURE_TRANSITION_MS)) { value, _ -> jump = value } }
                        animate(contentAlpha, 0f, animationSpec = tween(80)) { value, _ -> contentAlpha = value }
                        pager.scrollToPage(target)
                        animate(0f, 1f, animationSpec = tween(180)) { value, _ -> contentAlpha = value }
                    }
                }
            } finally {
                // 被手指打断时也要恢复；已经有新的切换时由它接手。
                if (mine == ticket) {
                    jumping = false
                    contentAlpha = 1f
                }
            }
        }
    }
}

@Composable
fun rememberMainPagerState(): MainPagerState {
    val pager = rememberPagerState { MainPage.entries.size }
    val scope = rememberCoroutineScope()
    return remember(pager, scope) { MainPagerState(pager, scope) }
}

/**
 * 可以跟手滑动的四个主页面。[swipeEnabled] 为 false 时（账单多选、搜索）不能滑走；[isIdle] 为 false 时（正在从其他页面返回）先不准备看不见的页面。
 * [page] 的第二个参数为该页是不是当前页：相邻页面同时存在，返回键、焦点和自动弹窗只能由当前页处理。
 * 它是函数而不是值，只在用到的小范围里读取：换页时不重组整页，否则滑到一半会卡一下。
 */
@Composable
fun MainPager(
    state: MainPagerState,
    swipeEnabled: () -> Boolean,
    isIdle: () -> Boolean,
    modifier: Modifier = Modifier,
    page: @Composable (MainPage, isCurrent: () -> Boolean) -> Unit,
) {
    val pager = state.pager
    val focus = LocalFocusManager.current

    // 先画当前页，再趁空闲逐个准备其余页面，第一次滑过去就不会白屏。准备一页要占用好几帧，
    // 所以手指按着、页面在动、或正从其他页面返回时都先等着。
    var ready by remember { mutableIntStateOf(0) }
    var touching by remember { mutableStateOf(false) }
    val latestIdle by rememberUpdatedState(isIdle)
    LaunchedEffect(pager) {
        while (ready < MainPage.entries.size - 1) {
            delay(PREPARE_INTERVAL_MS)
            snapshotFlow { !touching && !pager.isScrollInProgress && latestIdle() }.first { it }
            ready++
        }
    }
    // 离开的页面不能留着输入焦点和键盘。
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.drop(1).collect { focus.clearFocus() } }

    // 在页面自己的返回处理（搜索、多选）之前注册，优先级低于它们。
    BackToHome(state)

    val canSwipe by remember(swipeEnabled) { derivedStateOf(swipeEnabled) }

    HorizontalPager(
        state = pager,
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) touching = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
                }
            }
            .graphicsLayer { alpha = state.contentAlpha },
        beyondViewportPageCount = ready,
        key = { MainPage.entries[it].name },
        userScrollEnabled = canSwipe,
    ) { index ->
        val isCurrent = remember(pager, index) { { pager.currentPage == index } }
        page(MainPage.entries[index], isCurrent)
    }
}

@Composable
private fun BackToHome(state: MainPagerState) =
    BackHandler(enabled = state.current != MainPage.HOME) { state.goTo(MainPage.HOME) }

private const val PREPARE_INTERVAL_MS = 120L
