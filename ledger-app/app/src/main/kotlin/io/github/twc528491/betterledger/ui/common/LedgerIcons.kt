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

    // 设置与各返回页
    val Book by lazy { stroke("Book", "M5 4.5h11.5A2.5 2.5 0 0 1 19 7v12.5H7.5A2.5 2.5 0 0 1 5 17zM5 17a2.5 2.5 0 0 1 2.5-2.5H19") }
    val Categories by lazy { stroke("Categories", "M12 3.5l4 6.5H8zM4.5 14h6v6h-6zM17 13.7a3.3 3.3 0 1 0 0 6.6 3.3 3.3 0 0 0 0-6.6z") }
    val Merchant by lazy { stroke("Merchant", "M4 9.5L5.5 4h13L20 9.5M4 9.5a2.7 2.7 0 0 0 5.3 0 2.7 2.7 0 0 0 5.4 0 2.7 2.7 0 0 0 5.3 0M5.5 12.5V20h13v-7.5") }
    val Tag by lazy { stroke("Tag", "M4 4h7.5l8.5 8.5-7.5 7.5L4 11.5zM8 8h.01") }
    val Budget by lazy { stroke("Budget", "M12 4a8 8 0 1 0 8 8h-8zM15.5 3.5v5h5A5.5 5.5 0 0 0 15.5 3.5z") }
    val Bolt by lazy { stroke("Bolt", "M13 3.5L6 13.5h5l-1 7 7-10h-5z") }
    val Repeat by lazy { stroke("Repeat", "M5 11V9a3 3 0 0 1 3-3h11M16 3l3 3-3 3M19 13v2a3 3 0 0 1-3 3H5M8 21l-3-3 3-3") }
    val Backup by lazy { stroke("Backup", "M7 18.5a4.5 4.5 0 0 1-.5-9 6 6 0 0 1 11.5 1.5 3.8 3.8 0 0 1-.5 7.5zM12 16v-5M9.8 13l2.2-2.2 2.2 2.2") }
    val Palette by lazy { stroke("Palette", "M12 4a8 8 0 1 0 0 16c1.5 0 2-1 1.5-2.2-.6-1.3.3-2.3 1.5-2.3h2a3 3 0 0 0 3-3C20 7.5 16.5 4 12 4zM8 11h.01M11 7.8h.01M15 8.5h.01") }
    val Globe by lazy { stroke("Globe", "M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM4 12h16M12 4c2.5 2.5 3.5 5 3.5 8s-1 5.5-3.5 8c-2.5-2.5-3.5-5-3.5-8S9.5 6.5 12 4z") }
    val Lock by lazy { stroke("Lock", "M6 11h12v9H6zM8.5 11V8a3.5 3.5 0 0 1 7 0v3") }
    val Info by lazy { stroke("Info", "M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM12 11v5M12 8h.01") }
    val Sort by lazy { stroke("Sort", "M8 5v14M8 19l-3-3M8 19l3-3M16 19V5M16 5l-3 3M16 5l3 3") }
    val Edit by lazy { stroke("Edit", "M4 20h4L19 9l-4-4L4 16zM13 7l4 4") }
    val Inbox by lazy { stroke("Inbox", "M4 13l2.5-8h11L20 13v6H4zM4 13h4.5l1 2.5h5l1-2.5H20") }
    val Capsule by lazy { stroke("Capsule", "M4 9.5h16v6H4zM7.5 12.5h4") }
    val Clock by lazy { stroke("Clock", "M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM12 8v4.5l3 1.5") }
    val Eye by lazy { stroke("Eye", "M3 12c2.5-4.5 5.5-6 9-6s6.5 1.5 9 6c-2.5 4.5-5.5 6-9 6s-6.5-1.5-9-6zM12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z") }
    val Bell by lazy { stroke("Bell", "M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 1.5h-15zM10 20.5h4") }
    val Help by lazy { stroke("Help", "M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM9.8 10a2.2 2.2 0 1 1 3.2 2c-.7.4-1 .8-1 1.5M12 16.3h.01") }
    val Chart by lazy { stroke("Chart", "M5 19.5v-6M10 19.5V7M15 19.5v-9M20 19.5V4.5") }
    val Document by lazy { stroke("Document", "M7 4h7l4 4v12H7zM10 12h5M10 15.5h5") }
    val Download by lazy { stroke("Download", "M12 4v11M8 11l4 4 4-4M5 19.5h14") }
    val Restore by lazy { stroke("Restore", "M4.5 12a7.5 7.5 0 1 0 2.5-5.6L4.5 8.7M4.5 4.5v4.2h4.2") }
    val More by lazy { stroke("More", "M5.5 12h.01M12 12h.01M18.5 12h.01", width = 2.4f) }
    val ChevronUp by lazy { stroke("ChevronUp", "M7 14l5-5 5 5") }
    val Folder by lazy { stroke("Folder", "M4 6.500h5.500l2 2.500H20v10H4z") }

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
