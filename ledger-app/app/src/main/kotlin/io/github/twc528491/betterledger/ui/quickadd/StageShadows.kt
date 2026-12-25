package io.github.twc528491.betterledger.ui.quickadd

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import io.github.twc528491.betterledger.ui.theme.LocalLedgerDarkTheme
import kotlin.math.ceil
import kotlin.math.min

/**
 * 一层模糊阴影，九宫格：模糊只算一次，存成位图；动画中四角不动，只拉伸边。
 * 形状之内挖空，半透明时底下不会发黑。
 */
internal class ShadowPatch(radius: Float, blur: Float, offsetY: Float, color: Color, coreWidth: Float, coreHeight: Float) {
    private val spread = ceil(blur * 1.5f + kotlin.math.abs(offsetY)).toInt()
    private val cornerX = spread + ceil(coreWidth / 2).toInt()
    private val cornerY = spread + ceil(coreHeight / 2).toInt()
    private val bitmap: Bitmap = Bitmap.createBitmap(cornerX * 2 + 1, cornerY * 2 + 1, Bitmap.Config.ARGB_8888)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val source = android.graphics.Rect()
    private val target = RectF()

    init {
        val canvas = android.graphics.Canvas(bitmap)
        val shape = RectF(spread.toFloat(), spread.toFloat(), (bitmap.width - spread).toFloat(), (bitmap.height - spread).toFloat())
        val hole = android.graphics.Path().apply {
            val inset = min(3f * radius / 20f, shape.height() / 4)
            addRoundRect(RectF(shape).apply { inset(inset, inset) }, radius - inset, radius - inset, android.graphics.Path.Direction.CW)
        }
        canvas.clipOutPathCompat(hole)
        // CSS 的模糊值是标准差的两倍；BlurMaskFilter 的标准差约为半径的 0.577 倍。
        val sigma = blur / 2
        val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toArgb()
            maskFilter = BlurMaskFilter((sigma - 0.5f).coerceAtLeast(0.3f) / 0.57735f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawRoundRect(RectF(shape).apply { offset(0f, offsetY) }, radius, radius, shade)
    }

    /** 沿 [rect] 画一圈；放不下四角时四角等比缩小。 */
    fun DrawScope.draw(rect: Rect, alpha: Float) {
        if (alpha <= 0.002f) return
        val outer = Rect(rect.left - spread, rect.top - spread, rect.right + spread, rect.bottom + spread)
        val cx = min(cornerX.toFloat(), outer.width / 2)
        val cy = min(cornerY.toFloat(), outer.height / 2)
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        val xs = floatArrayOf(outer.left, outer.left + cx, outer.right - cx, outer.right)
        val ys = floatArrayOf(outer.top, outer.top + cy, outer.bottom - cy, outer.bottom)
        val sx = intArrayOf(0, cornerX, cornerX + 1, bitmap.width)
        val sy = intArrayOf(0, cornerY, cornerY + 1, bitmap.height)
        drawIntoCanvas { canvas ->
            for (row in 0..2) for (column in 0..2) {
                if (row == 1 && column == 1) continue
                if (xs[column + 1] - xs[column] <= 0f || ys[row + 1] - ys[row] <= 0f) continue
                source.set(sx[column], sy[row], sx[column + 1], sy[row + 1])
                target.set(xs[column], ys[row], xs[column + 1], ys[row + 1])
                canvas.nativeCanvas.drawBitmap(bitmap, source, target, paint)
            }
        }
    }

    private fun android.graphics.Canvas.clipOutPathCompat(path: android.graphics.Path) {
        @Suppress("DEPRECATION")
        clipPath(path, android.graphics.Region.Op.DIFFERENCE)
    }
}

/** 胶囊和面板的阴影与描边。 */
internal class StageShadows(density: Float, private val isDark: Boolean) {
    private val lift = ShadowPatch(
        radius = 20 * density, blur = 24 * density, offsetY = 8 * density,
        color = if (isDark) Color.Black.copy(alpha = 0.5f) else Ink.copy(alpha = 0.14f),
        coreWidth = 88 * density, coreHeight = 40 * density,
    )
    private val small = if (isDark) null else ShadowPatch(
        radius = 20 * density, blur = 5 * density, offsetY = 2 * density, color = Ink.copy(alpha = 0.08f),
        coreWidth = 56 * density, coreHeight = 40 * density,
    )
    private val panel = ShadowPatch(
        radius = 28 * density, blur = 32 * density, offsetY = -6 * density,
        color = if (isDark) Color.Black.copy(alpha = 0.4f) else Ink.copy(alpha = 0.14f),
        coreWidth = 128 * density, coreHeight = 128 * density,
    )
    private val ring = if (isDark) Color.White.copy(alpha = 0.09f) else Ink.copy(alpha = 0.05f)
    private val line = 1f * density

    fun DrawScope.drawCapsuleShadow(rect: Rect, radius: Float, lift: Float, float: Float) {
        with(this@StageShadows.lift) { draw(rect, lift) }
        small?.run { draw(rect, float) }
        if (float > 0.002f) {
            val r = rect.inflate(line / 2)
            drawRoundRect(ring, r.topLeft, r.size, CornerRadius(radius + line / 2), Stroke(line), alpha = float.coerceIn(0f, 1f))
        }
    }

    fun DrawScope.drawPanelShadow(rect: Rect, alpha: Float) = with(panel) { draw(rect, alpha) }

    /** 深色下面板上沿的一道亮边。 */
    fun DrawScope.drawRim(rect: Rect, radius: Float, alpha: Float) {
        if (!isDark || alpha <= 0.002f) return
        val r = rect.deflate(line / 2)
        drawRoundRect(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.08f * alpha), Color.Transparent), r.top, r.top + radius,
            ),
            r.topLeft, r.size, CornerRadius(radius - line / 2), style = Stroke(line),
        )
    }

    private companion object {
        val Ink = Color(0xFF111214)
    }
}

@Composable
internal fun rememberStageShadows(): StageShadows {
    val density = LocalDensity.current.density
    val isDark = LocalLedgerDarkTheme.current
    return remember(density, isDark) { StageShadows(density, isDark) }
}
