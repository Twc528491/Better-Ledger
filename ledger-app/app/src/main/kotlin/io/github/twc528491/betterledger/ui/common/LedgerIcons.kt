package io.github.twc528491.betterledger.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** 导航、顶栏与变化量用的线性图标（24 网格、圆头描边），与设计稿一致。分类图标在 [CategoryIconLibrary]。 */
object LedgerIcons {
    val Home by lazy { stroke("Home", "M4 11l8-7 8 7v8a1 1 0 0 1-1 1h-4v-6H9v6H5a1 1 0 0 1-1-1z") }
    val Bills by lazy { stroke("Bills", "M5 7h14M5 12h14M5 17h9") }
    val Statistics by lazy { stroke("Statistics", "M6 20v-7M12 20V5M18 20V10") }
    val Assets by lazy {
        stroke("Assets", "M17 6H6a2 2 0 0 0 0 4h13a1 1 0 0 1 1 1v7a1 1 0 0 1-1 1H6a2 2 0 0 1-2-2V8M16 14.5h.01")
    }
    val Add by lazy { stroke("Add", "M12 5v14M5 12h14", width = 2f) }
    val Settings by lazy {
        stroke(
            "Settings",
            "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z" +
                "M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-2.82 1.18V21" +
                "a2 2 0 0 1-4 0v-.09A1.65 1.65 0 0 0 7.18 19.73l-.06.06a2 2 0 0 1-2.83-2.83l.06-.06A1.65 1.65 0 0 0 3.09 14H3" +
                "a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.27 7.18l-.06-.06a2 2 0 0 1 2.83-2.83l.06.06A1.65 1.65 0 0 0 10 3.09V3" +
                "a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 2.82 1.18l.06-.06a2 2 0 0 1 2.83 2.83l-.06.06A1.65 1.65 0 0 0 20.91 10H21" +
                "a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z",
        )
    }
    val Search by lazy { stroke("Search", "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM16 16l4.5 4.5") }
    val Filter by lazy { stroke("Filter", "M4 7h16M7 12h10M10 17h4") }
    val Trash by lazy { stroke("Trash", "M5 7h14M9 7V5a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2M7 7l1 12a1 1 0 0 0 1 1h6a1 1 0 0 0 1-1l1-12") }
    val Close by lazy { stroke("Close", "M6 6l12 12M18 6L6 18") }
    val Back by lazy { stroke("Back", "M19 12H5M11 6l-6 6 6 6", autoMirror = true) }
    val ChevronDown by lazy { stroke("ChevronDown", "M7 10l5 5 5-5") }
    val ChevronLeft by lazy { stroke("ChevronLeft", "M14 7l-5 5 5 5", autoMirror = true) }
    val ChevronRight by lazy { stroke("ChevronRight", "M10 7l5 5-5 5", autoMirror = true) }
    val Transfer by lazy { stroke("Transfer", "M7 4L3 8l4 4M3 8h18M17 12l4 4-4 4M21 16H3") }
    val TransferBold by lazy { stroke("TransferBold", "M7 4L3 8l4 4M3 8h18M17 12l4 4-4 4M21 16H3", width = 2.2f) }
    val AllCategories by lazy { stroke("AllCategories", "M5 5h5v5H5zM14 5h5v5h-5zM5 14h5v5H5zM14 14h5v5h-5z") }
    val Check by lazy { stroke("Check", "M5 12.5l4.500 4.500L19 7.500") }
    val Swap by lazy { stroke("Swap", "M8 20V5M4 9l4-4 4 4M16 4v15M12 15l4 4 4-4") }
    val Up by lazy { stroke("Up", "M6 18L18 6M8.4 6H18v9.6", width = 2.4f) }
    val Down by lazy { stroke("Down", "M6 6l12 12M18 8.4V18H8.4", width = 2.4f) }
    val Flat by lazy { stroke("Flat", "M5 12h14", width = 2.4f) }

    private fun stroke(name: String, path: String, width: Float = LINE_WIDTH, autoMirror: Boolean = false): ImageVector =
        lineIcon("Ledger.$name", path, width = width, autoMirror = autoMirror)
}

private const val LINE_WIDTH = 1.7f

/** 线性图标里的实心点（车灯、眼睛、轮子等），24 网格坐标。 */
internal data class IconDot(val x: Float, val y: Float, val radius: Float)

/** 线性图标：24 网格、圆头描边，外加少量实心点；分类、账户与导航共用。 */
internal fun lineIcon(
    name: String,
    path: String,
    dots: List<IconDot> = emptyList(),
    width: Float = LINE_WIDTH,
    autoMirror: Boolean = false,
): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = autoMirror).apply {
        addPath(
            pathData = addPathNodes(path),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        dots.forEach { (x, y, r) ->
            addPath(addPathNodes("M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"), fill = SolidColor(Color.Black))
        }
    }.build()
