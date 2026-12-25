package io.github.twc528491.betterledger.sensing

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.core.graphics.createBitmap
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.ui.common.CategoryVisuals
import io.github.twc528491.betterledger.ui.common.categoryTone

/**
 * 把分类图标画成位图，用作通知右侧的大图标：与应用内分类圆标同一图标、同一色相。
 * 通知栏跟随系统深浅色，因此按系统而不是应用内的主题设置取色。
 */
internal object CategoryIconBitmap {

    private const val SIZE_DP = 48
    private const val CORNER_FRACTION = 0.22f
    private const val ICON_FRACTION = 0.58f

    fun render(context: Context, category: Category, colorSlots: Map<String, Int> = emptyMap()): Bitmap {
        val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val tone = categoryTone(category.id, dark, colorSlots)
        val size = (SIZE_DP * context.resources.displayMetrics.density).toInt()
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tone.badge.toArgb() }
        canvas.drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), size * CORNER_FRACTION, size * CORNER_FRACTION, paint)

        val icon = CategoryVisuals.iconFor(category.name, category.type, category.iconKey)
        val iconSize = size * ICON_FRACTION
        val offset = (size - iconSize) / 2f
        paint.color = tone.icon.toArgb()
        canvas.translate(offset, offset)
        canvas.scale(iconSize / icon.viewportWidth, iconSize / icon.viewportHeight)
        drawPaths(canvas, icon, paint)
        return bitmap
    }

    private fun drawPaths(canvas: Canvas, icon: ImageVector, paint: Paint) = drawGroup(canvas, icon.root, paint)

    /** 图标由描边和填充的路径组成，分组不带位移或旋转。画布已按 24 网格缩放，线宽直接用图标里的数值。 */
    private fun drawGroup(canvas: Canvas, group: VectorGroup, paint: Paint) {
        for (node in group) {
            when (node) {
                is VectorGroup -> drawGroup(canvas, node, paint)
                is VectorPath -> drawPath(canvas, node, paint)
            }
        }
    }

    private fun drawPath(canvas: Canvas, node: VectorPath, paint: Paint) {
        val path = node.pathData.toPath().asAndroidPath()
        if (node.fill != null) {
            path.fillType = if (node.pathFillType == PathFillType.EvenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
            paint.style = Paint.Style.FILL
            paint.alpha = (255 * node.fillAlpha).toInt()
            canvas.drawPath(path, paint)
        }
        if (node.stroke != null && node.strokeLineWidth > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = node.strokeLineWidth
            paint.strokeCap = when (node.strokeLineCap) {
                StrokeCap.Round -> Paint.Cap.ROUND
                StrokeCap.Square -> Paint.Cap.SQUARE
                else -> Paint.Cap.BUTT
            }
            paint.strokeJoin = when (node.strokeLineJoin) {
                StrokeJoin.Round -> Paint.Join.ROUND
                StrokeJoin.Bevel -> Paint.Join.BEVEL
                else -> Paint.Join.MITER
            }
            paint.strokeMiter = node.strokeLineMiter
            paint.alpha = (255 * node.strokeAlpha).toInt()
            canvas.drawPath(path, paint)
        }
    }
}
