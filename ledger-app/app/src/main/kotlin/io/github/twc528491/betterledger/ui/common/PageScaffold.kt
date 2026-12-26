package io.github.twc528491.betterledger.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LocalLedgerDarkTheme

/** 悬浮导航的高度，以及它与屏幕底部（或手势条、三键导航）的距离。 */
val FloatingBarHeight = 60.dp

/** 悬浮导航上方渐隐的高度。 */
val FloatingBarFade = 28.dp

@Composable
fun floatingBarBottomGap(): Dp =
    maxOf(20.dp, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 8.dp)

/** 四个主页面列表底部的留白：最后一行能完整滚到悬浮导航上方。 */
@Composable
fun floatingBarClearance(): Dp = floatingBarBottomGap() + FloatingBarHeight + 30.dp

/** 主页面的 Snackbar：放在悬浮导航的渐隐区域之上，否则下半截会被盖淡。 */
@Composable
fun TabSnackbarHost(state: SnackbarHostState) =
    LedgerSnackbarHost(state, Modifier.padding(bottom = floatingBarBottomGap() + FloatingBarHeight + FloatingBarFade))

/** 主页面顶栏：左侧标题（或可点的选择项），右侧图标按钮。 */
@Composable
fun PageTopBar(
    modifier: Modifier = Modifier,
    startPadding: Dp = 16.dp,
    title: @Composable RowScope.() -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .heightIn(min = 56.dp)
            .padding(start = startPadding, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically, content = title)
        actions()
    }
}

/** 顶栏标题；传入 [onClick] 时带向下箭头，点按打开选择。 */
@Composable
fun PageTitle(
    text: String,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    color: Color = Color.Unspecified,
    iconColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .then(
                if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else Modifier,
            )
            .heightIn(min = 48.dp)
            .padding(start = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = LedgerNumerals.of(MaterialTheme.typography.titleMedium).copy(fontSize = 16.sp),
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (onClick != null) {
            Spacer(Modifier.width(2.dp))
            Icon(LedgerIcons.ChevronDown, null, Modifier.size(20.dp), tint = iconColor)
        }
    }
}

/** 顶栏图标按钮：48dp 点按区域。 */
@Composable
fun PageAction(icon: ImageVector, description: String, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(22.dp), tint = tint)
    }
}

/** 纯文字标签：选中加粗，不画下划线或底色。 */
@Composable
fun TextTab(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .widthIn(min = 72.dp)
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** 整行宽的分段开关。[visualHeight] 小于 48dp 时，点按区域仍是 48dp。 */
@Composable
fun SegmentedControl(
    options: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    visualHeight: Dp = 48.dp,
    onSelect: (Int) -> Unit,
) {
    val selectedColor = if (LocalLedgerDarkTheme.current) MaterialTheme.colorScheme.surfaceBright else cardColor()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val base = LedgerNumerals.of(MaterialTheme.typography.bodyLarge)
    val inset = if (isLargeFont()) 2.dp else 8.dp
    BoxWithConstraints(modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
        // 各段用同一个字号：大字体或窄屏时按最长的一项和高度缩小，不切掉。
        val fontSize = remember(options, base, density, maxWidth, visualHeight, inset) {
            with(density) {
                val full = 14.sp.toPx()
                val widest = options.maxOf {
                    measurer.measure(it, base.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), softWrap = false, maxLines = 1).size.width
                }
                val width = (maxWidth / options.size - 8.dp - inset * 2).toPx()
                val height = (visualHeight - 8.dp).toPx()
                (full * minOf(1f, width * 0.98f / widest, height / (full * SEGMENT_LINE_HEIGHT))).toSp()
            }
        }
        Box(Modifier.fillMaxWidth().height(visualHeight).background(fillColor(), CircleShape))
        Row(Modifier.fillMaxSize().selectableGroup()) {
            options.forEachIndexed { index, text ->
                val isSelected = index == selected
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(isSelected, interactionSource = null, indication = null, role = Role.RadioButton) { onSelect(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(visualHeight)
                            .padding(4.dp)
                            .background(if (isSelected) selectedColor else Color.Transparent, CircleShape)
                            .padding(horizontal = inset),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text,
                            style = base.copy(fontSize = fontSize, lineHeight = fontSize * SEGMENT_LINE_HEIGHT),
                            color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

private const val SEGMENT_LINE_HEIGHT = 1.25f

/** 列表上方的小标题，下面有一条细线。 */
@Composable
fun ListCaption(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    androidx.compose.foundation.layout.Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            trailing()
        }
        Hairline()
    }
}

/** 内容够长、可以横向滑动。不够长时应关掉滑动，让手势落到外层的主页面切换。 */
@Composable
fun LazyListState.canScrollHorizontally(): Boolean {
    val scrollable by remember(this) { derivedStateOf { canScrollForward || canScrollBackward } }
    return scrollable
}

/** 横向列表滑到头之后，剩下的滑动不再带动外层的主页面。 */
fun Modifier.keepHorizontalDrag(): Modifier = nestedScroll(KeepHorizontalDrag)

private object KeepHorizontalDrag : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = Offset(available.x, 0f)

    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = Velocity(available.x, 0f)
}
