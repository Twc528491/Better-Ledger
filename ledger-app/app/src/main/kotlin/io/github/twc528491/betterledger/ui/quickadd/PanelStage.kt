package io.github.twc528491.betterledger.ui.quickadd

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first

/** 不受裁剪和滚动影响的位置。 */
internal fun LayoutCoordinates.restBounds(): Rect = Rect(positionInRoot(), size.toSize())

/** 面板里一起移动的一块；内容录在自己的图层里，离开后还能淡出。 */
internal class StageBlock(val id: String, val area: BlockArea, val layer: GraphicsLayer?) {
    var rect: Rect = Rect.Zero
}

/**
 * 一个窗口里胶囊、面板和结果胶囊的动画。
 *
 * 排版永远是最终的样子；内容变化时比较前后两次排版，留下的块从旧位置滑来，新块淡入，旧块淡出。
 * 每帧只在绘制阶段读取进度，不重新组合、不重新排版。只在主线程使用。
 */
@Stable
internal class PanelStage(val density: Float) {

    /** 所在窗口的图层工厂；没有时（单元测试）离开的块直接消失。 */
    var graphics: GraphicsContext? = null

    val open = Track()
    val capsule = Track()
    val result = Track()
    val pull = Track()
    private val height = Track()
    private val dim = Track()
    private val morph = Track(1f)
    private val middleOffset = Track()
    private val offsets = HashMap<String, Track>()
    private val entering = HashMap<String, Double>()
    private val blinking = HashMap<String, Double>()

    var route = StageRoute.CAPSULE
    var isIgnored = false
        private set
    private var isResultReplaced = false
    private var plateStart: ButtonGeometry? = null

    /** 关闭了系统动画：全部直接到位。 */
    var isStill = false
    /** 降级：内容合成一层淡入。 */
    var isSimple = false

    /** 每帧加一，只在绘制阶段读。 */
    val tick = mutableLongStateOf(0L)
    var now = 0.0
        private set
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** 有东西在动，或刚下过指令还没开始动。 */
    var isMoving by mutableStateOf(false)
        private set

    /** 换页后内容正在归位；在绘制时写入，因此不是界面状态。 */
    private var isShifting = false

    // ---- 排版登记，由各块在排版之后写入 ----
    var capsuleRect = Rect.Zero
    var resultRect = Rect.Zero
    var capsuleAmount: AmountGeometry? = null
    var capsuleIcon = Offset.Zero
    var resultColor = Color.Black
    var isIconFlying = false
    var middleRect = Rect.Zero
    var scrolled = 0f
    var panelAmount: AmountGeometry? = null
    /** 候选圆标的中心，最后一个是“全部”；没有选中时 [selectedTile] 为 -1。 */
    val tiles = HashMap<Int, Offset>()
    var selectedTile = -1
    var primary: ButtonGeometry? = null
    var secondary: ButtonGeometry? = null
    var firstKeyTop: Float? = null
    var panelRect = Rect.Zero
    /** 块 → 首行文字的上沿，以及是否只淡这一行。 */
    val lines = HashMap<String, Pair<Float, Boolean>>()
    val visibleBottoms = HashMap<String, Float>()

    private val blocks = LinkedHashMap<String, StageBlock>()
    private val leaving = ArrayList<StageBlock>()
    private val ghosts = ArrayList<Ghost>()
    private var geometry: StageGeometry? = null
    var frame: StageFrame? = null
        private set

    private class Ghost(
        val block: StageBlock,
        val rect: Rect,
        val alpha: Float,
        val clip: Rect?,
        val panelTop: Float,
        val startedAt: Double,
    )

    val q: Float get() = open.value(now).coerceIn(0f, 1f)

    /** 正在展开、已经展开，或被手指按着；收回的路上为 false。 */
    var isOpen = false
        private set

    /** 一次展开停稳后调用，内容是每两帧的间隔（毫秒）。 */
    var onOpened: (List<Float>) -> Unit = {}
    private var openingFrames: ArrayList<Float>? = null

    /** 排版变了：有没有换上新内容、高度有没有变。 */
    var onLayoutChanged: (isContentNew: Boolean) -> Unit = {}

    // ---- 块 ----

    fun createBlock(id: String, area: BlockArea) = StageBlock(id, area, graphics?.createGraphicsLayer())

    fun enter(block: StageBlock) {
        blocks[block.id] = block
    }

    fun leave(block: StageBlock) {
        if (blocks[block.id] === block) blocks.remove(block.id)
        leaving += block
    }

    fun dispose() {
        (blocks.values + leaving + ghosts.map { it.block }).forEach(::release)
        blocks.clear()
        leaving.clear()
        ghosts.clear()
    }

    private fun release(block: StageBlock) {
        block.layer?.let { graphics?.releaseGraphicsLayer(it) }
    }

    // ---- 指令 ----

    private fun started() {
        isMoving = true
        wake.trySend(Unit)
    }

    private fun spring(track: Track, to: Float, stiffness: Float, velocity: Float? = null, delay: Double = 0.0) {
        if (isStill) track.put(to) else track.spring(now, to, stiffness, velocity, delay)
    }

    private fun tween(track: Track, to: Float, millis: Int, easing: androidx.compose.animation.core.Easing = androidx.compose.animation.core.LinearEasing) {
        if (isStill) track.put(to) else track.tween(now, to, millis / 1000f, easing)
    }

    /** 展开成面板；[velocity] 为每秒的进度。 */
    fun expand(velocity: Float? = null) {
        openingFrames = if (q < 0.1f) ArrayList() else null
        isOpen = true
        plateStart = null
        morph.put(1f)
        spring(capsule, 1f, PanelMotion.APPEAR)
        if (route == StageRoute.CAPSULE) spring(pull, 0f, PanelMotion.PULL)
        spring(open, 1f, PanelMotion.OPEN, velocity)
        started()
    }

    /** 收回普通胶囊，或沉到屏幕下面。 */
    fun collapse(to: StageRoute, velocity: Float? = null) {
        isOpen = false
        route = to
        result.put(0f)
        pull.put(0f)
        plateStart = null
        morph.put(1f)
        spring(capsule, 1f, PanelMotion.APPEAR)
        spring(open, 0f, PanelMotion.CLOSE, velocity)
        started()
    }

    /** 记账或忽略之后：按下的按钮变成结果胶囊。 */
    fun finish(isIgnored: Boolean) {
        isOpen = false
        plateStart = currentPlate()
        route = StageRoute.RESULT
        this.isIgnored = isIgnored
        isResultReplaced = false
        morph.put(1f)
        result.put(1f)
        spring(open, 0f, PanelMotion.SAVE)
        started()
    }

    /** 刚跳到某个状态：背景变暗也直接到位，不再渐变一次。 */
    private var isDimPending = false

    /** 不经动画直接处于某个状态：建窗口、旋转、换窗口时。 */
    fun jumpTo(route: StageRoute, isOpen: Boolean, isIgnored: Boolean = false) {
        this.isOpen = isOpen
        this.route = route
        this.isIgnored = isIgnored
        isResultReplaced = false
        plateStart = null
        morph.put(1f)
        open.put(if (isOpen) 1f else 0f)
        capsule.put(if (route == StageRoute.RESULT) 0f else 1f)
        result.put(if (route == StageRoute.RESULT) 1f else 0f)
        pull.put(0f)
        isDimPending = true
        started()
    }

    /** 新胶囊出现；还有结果胶囊时先让它淡出。 */
    fun appear() {
        val replaces = result.value(now) > 0f
        isOpen = false
        route = StageRoute.CAPSULE
        open.put(0f)
        pull.put(0f)
        capsule.put(0f)
        if (replaces) {
            isResultReplaced = true
            tween(result, 0f, 90)
        }
        spring(capsule, 1f, PanelMotion.APPEAR, delay = if (replaces) 0.08 else 0.0)
        started()
    }

    /** 到时消失。 */
    fun fadeAway() {
        isResultReplaced = false
        tween(if (route == StageRoute.RESULT) result else capsule, 0f, 160, PanelMotion.Accelerate)
        started()
    }

    fun pullTo(offset: Float) {
        pull.put(offset)
        redraw()
    }

    fun releasePull() {
        spring(pull, 0f, PanelMotion.PULL)
        started()
    }

    /** 手指按住面板开始拖：从现在的位置接过来。撤销之后再拖，回去的是普通胶囊。 */
    fun grab(): Float {
        val current = q
        isOpen = true
        open.put(current)
        if (route == StageRoute.RESULT) {
            route = StageRoute.CAPSULE
            result.put(0f)
            capsule.put(1f)
        }
        redraw()
        return current
    }

    fun dragTo(q: Float) {
        open.put(q.coerceIn(0f, 1f))
        redraw()
    }

    /** 拖多远算收完。 */
    val dragDistance: Float
        get() {
            val g = geometry ?: return 228 * density
            return if (route == StageRoute.SINK) g.panelHeight + 40 * density
                else max(160 * density, g.capsule.top - g.panelTop)
        }

    /** 背景变暗的目标值。 */
    fun dimTo(target: Float) {
        if (isDimPending) {
            isDimPending = false
            dim.put(target)
            return
        }
        if (dim.target == target) return
        if (isOpen && q > 0f) {
            tween(dim, target, 220, PanelMotion.Out)
            started()
        } else {
            dim.put(target)
        }
    }

    /** 让用户看到缺的是哪一行。 */
    fun blink(id: String) {
        blinking[id] = now
        started()
    }

    /** 接过另一个窗口里胶囊的状态，换窗口时没有跳动。 */
    fun continueCapsule(other: PanelStage) {
        isOpen = false
        route = other.route
        isIgnored = other.isIgnored
        open.put(0f)
        capsule.continueFrom(other.capsule, other.now, now)
        result.continueFrom(other.result, other.now, now)
        pull.continueFrom(other.pull, other.now, now)
        started()
    }

    fun redraw() {
        tick.longValue++
    }

    suspend fun awaitRest() {
        snapshotFlow { isMoving }.first { !it }
    }

    // ---- 逐帧 ----

    /** 在窗口的组合里一直运行；没有动画时挂起，不占帧。 */
    suspend fun drive() {
        val motion = currentCoroutineContext()[MotionDurationScale]
        isStill = motion?.scaleFactor == 0f
        while (true) {
            wake.receive()
            isMoving = true
            val scale = motion?.scaleFactor ?: 1f
            isStill = scale == 0f
            if (isStill) everything.forEach { it.put(it.target) }
            var last = 0L
            var running = true
            while (running) {
                withFrameNanos { time ->
                    if (last != 0L) openingFrames?.add((time - last) / 1e6f)
                    val passed = if (last == 0L) FIRST_STEP else ((time - last) / 1e9).coerceAtMost(MAX_STEP)
                    last = time
                    now += passed / if (scale > 0f) scale else 1f
                    running = step()
                    geometry?.let { frame = stageFrame(it, values()) }
                    tick.longValue++
                }
            }
            isMoving = false
            isShifting = false
            openingFrames?.let { if (isOpen && !isStill) onOpened(it) }
            openingFrames = null
        }
    }

    private val fractions = listOf(open, capsule, result, dim, morph)
    private val distances = listOf(pull, height, middleOffset)
    private val everything: List<Track> get() = fractions + distances + offsets.values

    private fun step(): Boolean {
        var running = false
        fractions.forEach { if (it.advance(now, 0.0006f)) running = true }
        (distances + offsets.values).forEach { if (it.advance(now, 0.1f * density)) running = true }
        entering.values.removeAll { now - it >= 0.22 }
        blinking.values.removeAll { now - it >= BLINK_SECONDS }
        val gone = ghosts.filter { now - it.startedAt >= GHOST_SECONDS }
        gone.forEach { release(it.block) }
        ghosts.removeAll(gone)
        return running || entering.isNotEmpty() || blinking.isNotEmpty() || ghosts.isNotEmpty()
    }

    /** 每次绘制开始时调用：先看排版有没有变，再算这一帧。 */
    fun prepare(width: Float, height: Float): StageFrame {
        val before = geometry
        val current = readGeometry(width, height)
        geometry = current
        if (before != null && (isOpen || q > 0.02f) && before.blocks.isNotEmpty() && current.blocks.isNotEmpty()) {
            transition(before, current)
        } else {
            this.height.put(current.panelHeight)
            offsets.clear()
            middleOffset.put(0f)
            entering.clear()
            leaving.forEach(::release)
            leaving.clear()
        }
        return stageFrame(current, values()).also { frame = it }
    }

    private fun values() = StageValues(
        route = route,
        open = q,
        capsule = capsule.value(now),
        result = result.value(now),
        pull = pull.value(now),
        panelHeight = height.value(now),
        dim = dim.value(now),
        morph = morph.value(now),
        offsets = offsets.mapValues { it.value.value(now) },
        middleOffset = middleOffset.value(now),
        entering = entering.mapValues { ((now - it.value) * 1000).toFloat() },
        isMiddleNew = isMiddleNew,
        isIconFlying = isIconFlying,
        isIgnored = isIgnored,
        isResultReplaced = isResultReplaced,
        plateStart = plateStart,
        resultColor = resultColor,
        isSimple = isSimple,
    )

    private var isMiddleNew = false

    private fun readGeometry(width: Float, height: Float): StageGeometry {
        val list = blocks.values.filter { it.rect.height > 0f }.map { b ->
            BlockGeometry(
                id = b.id, area = b.area, rect = b.rect,
                visibleBottom = visibleBottoms[b.id] ?: b.rect.bottom,
                restTop = if (b.area == BlockArea.MIDDLE) b.rect.top - middleRect.top + scrolled else b.rect.top,
            )
        }
        val amountBlock = list.firstOrNull { it.id == "amount" }
        val next = amountBlock?.let { amount ->
            list.filter { it.rect.top > amount.rect.center.y && it.area != BlockArea.BOTTOM }.minByOrNull { it.rect.top }
        }
        return StageGeometry(
            density = density, width = width, height = height,
            panelLeft = panelRect.left, panelRight = max(panelRect.right, panelRect.left + 1f),
            panelHeight = height - panelRect.top.coerceIn(0f, height),
            middle = middleRect, capsule = capsuleRect, result = resultRect,
            capsuleAmount = capsuleAmount, capsuleIcon = capsuleIcon,
            blocks = list, panelAmount = panelAmount, dot = dotGeometry(),
            nextLine = next?.let { b -> lines[b.id]?.let { NextLineGeometry(b.id, it.first, it.second) } },
            primary = primary, secondary = secondary, firstKeyTop = firstKeyTop,
        )
    }

    private fun dotGeometry(): DotGeometry? {
        val index = if (selectedTile >= 0) selectedTile else tiles.keys.maxOrNull() ?: return null
        return tiles[index]?.let { DotGeometry(it, isFirst = index == 0, isSelected = selectedTile >= 0) }
    }

    private fun transition(old: StageGeometry, new: StageGeometry) {
        var changed = false
        if (abs(new.panelHeight - old.panelHeight) > 0.5f) {
            if (isStill) height.put(new.panelHeight) else height.spring(now, new.panelHeight, PanelMotion.RESIZE)
            changed = true
        }
        fun shift(track: Track, by: Float) {
            if (abs(by) < 0.5f) return
            if (isStill) track.put(0f) else track.shift(now, by)
            changed = true
        }
        var isContentNew = false
        new.blocks.forEach { b ->
            val previous = old.byId[b.id]
            if (previous != null) {
                shift(offsets.getOrPut(b.id) { Track() }, previous.restTop - b.restTop)
            } else {
                isContentNew = true
                offsets.remove(b.id)
                if (!isStill) entering[b.id] = now
            }
        }
        val hadForm = "account" in old.byId
        val hasForm = "account" in new.byId
        if (isContentNew) isMiddleNew = !(hadForm && hasForm)
        if (hadForm && hasForm) {
            shift(middleOffset, old.middle.top - new.middle.top)
        } else if (isContentNew) {
            middleOffset.put(0f)
            offsets["header"]?.let { middleOffset.continueFrom(it, now, now) }
        }
        val top = new.height - height.value(now)
        leaving.forEach { block ->
            val previous = old.byId[block.id]
            if (isStill || block.id in blocks || previous == null) {
                release(block)
            } else {
                val shown = frame?.block(block.id) ?: BlockFrame.Rest
                val middle = if (block.area == BlockArea.MIDDLE) frame?.middle?.dy ?: 0f else 0f
                ghosts += Ghost(
                    block, previous.rect.translate(0f, shown.dy + middle), shown.alpha,
                    old.middle.takeIf { block.area == BlockArea.MIDDLE }?.translate(0f, middle), top, now,
                )
                changed = true
            }
        }
        leaving.clear()
        val a = old.primary
        val b = new.primary
        if (a != null && b != null && a.isTall != b.isTall && !isStill) {
            plateStart = currentPlate() ?: a
            morph.put(0f)
            morph.spring(now, 1f, PanelMotion.RESIZE)
            changed = true
        }
        if (changed || isContentNew) {
            isShifting = !isStill
            wake.trySend(Unit)
            onLayoutChanged(isContentNew)
        }
    }

    private fun currentPlate(): ButtonGeometry? = frame?.plate?.let {
        ButtonGeometry(it.rect, it.radius, it.color, it.labelColor, it.labelSize, it.label, primary?.isTall == true)
    }

    fun blinkAlpha(id: String): Float {
        val t = blinking[id]?.let { ((now - it) / BLINK_SECONDS).toFloat() } ?: return 1f
        val phase = (t * 4) % 2
        return 1f - 0.8f * PanelMotion.window(if (phase <= 1f) phase else 2f - phase, 0f, 1f)
    }

    /** 正在淡出的旧内容，画在面板里、新内容的下面。 */
    fun DrawScope.drawGhosts() {
        val surfaceTop = (geometry?.height ?: return) - height.value(now)
        ghosts.forEach { ghost ->
            val layer = ghost.block.layer ?: return@forEach
            val dy = if (ghost.block.area == BlockArea.BOTTOM) 0f else surfaceTop - ghost.panelTop
            layer.alpha = ghost.alpha * (1f - ((now - ghost.startedAt) / GHOST_SECONDS).toFloat()).coerceIn(0f, 1f)
            layer.scaleX = 1f
            layer.scaleY = 1f
            layer.translationX = ghost.rect.left
            layer.translationY = ghost.rect.top + dy
            val clip = ghost.clip
            if (clip == null) drawLayer(layer)
                else clipRect(clip.left, clip.top + min(dy, 0f), clip.right, clip.bottom) { drawLayer(layer) }
        }
    }

    /**
     * 手指落下时看到的东西，在最终排版里的位置：内容还在移动时按看到的算，不会点到将要移来的那一项。
     */
    fun restPosition(point: Offset): Offset {
        if (!isMoving && !isShifting) return point
        val g = geometry ?: return point
        val f = frame ?: return point
        g.blocks.forEach { b ->
            val m = f.block(b.id)
            if (m.alpha < 0.3f) return@forEach
            val dy = m.dy + if (b.area == BlockArea.MIDDLE) f.middle.dy else 0f
            val c = b.rect.center
            val x = c.x + (point.x - c.x - m.dx) / m.scale
            val y = c.y + (point.y - c.y - dy) / m.scale
            if (b.rect.contains(Offset(x, y))) return Offset(x, y)
        }
        return point
    }

    private companion object {
        /** 从静止开始的第一帧直接走这么久，不空等一帧。 */
        const val FIRST_STEP = 0.008
        /** 掉帧时宁可慢一点，也不跳一大步。 */
        const val MAX_STEP = 0.034
        const val GHOST_SECONDS = 0.07
        const val BLINK_SECONDS = 0.64
    }
}

/** 登记为一块；位移、缩放和透明度只影响绘制。 */
@Composable
internal fun Modifier.stageBlock(stage: PanelStage, id: String, area: BlockArea): Modifier {
    val block = remember(stage, id) { stage.createBlock(id, area) }
    DisposableEffect(block) {
        stage.enter(block)
        onDispose { stage.leave(block) }
    }
    return this
        .onGloballyPositioned { block.rect = it.restBounds() }
        .drawWithContent {
            stage.tick.longValue
            val f = stage.frame?.block(id) ?: BlockFrame.Rest
            val layer = block.layer
            if (layer == null) {
                drawContent()
                return@drawWithContent
            }
            layer.record { this@drawWithContent.drawContent() }
            layer.alpha = f.alpha * stage.blinkAlpha(id)
            layer.pivotOffset = Offset(size.width / 2, size.height / 2)
            layer.scaleX = f.scale
            layer.scaleY = f.scale
            layer.translationX = f.dx
            layer.translationY = f.dy
            drawLayer(layer)
        }
        // 内容自成一层，每帧只重画一次引用。
        .graphicsLayer()
}

/** 只在绘制时改透明度；[alpha] 读到的总是这一帧的值。 */
@Composable
internal fun Modifier.drawnAlpha(stage: PanelStage, alpha: (StageFrame) -> Float): Modifier {
    val layer = rememberGraphicsLayer()
    return drawWithContent {
        stage.tick.longValue
        layer.record { this@drawWithContent.drawContent() }
        layer.alpha = stage.frame?.let(alpha) ?: 1f
        drawLayer(layer)
    }
}

/** 以 [pivot] 为中心缩放后再移动。 */
internal inline fun DrawScope.moved(frame: BlockFrame, pivot: Offset, draw: DrawScope.() -> Unit) =
    withTransform({
        translate(frame.dx, frame.dy)
        scale(frame.scale, frame.scale, pivot)
    }) { draw() }
