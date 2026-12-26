package io.github.twc528491.betterledger.ui.common

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.theme.PageMargin

/*
 * 所有返回页（设置、分类、账户详情等）的公用骨架和行：
 * 内容直接铺在背景上，用小标题和细线分组；文字、图标、细线全部从 PageMargin 开始，点按底色通到屏幕两边。
 */

/** 字体放大到这个倍数以上时，并排的内容改成上下排。 */
const val LARGE_FONT_SCALE = 1.3f

@Composable
fun isLargeFont(): Boolean = LocalDensity.current.fontScale >= LARGE_FONT_SCALE

/**
 * 返回页骨架：56dp 顶栏、返回箭头、标题、右侧图标；列表从手势条下面穿过。
 *
 * [topBar] 整个替换顶栏（多选、搜索）；[header] 固定在列表上方；[bottomBar] 固定在底部，由这里避让导航栏和键盘。
 * [ready] 为 false 时还没读到数据，只留空白，不闪“暂无……”。
 */
@Composable
fun LedgerSubPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    listState: LazyListState = rememberLazyListState(),
    ready: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
    topBar: (@Composable () -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    Scaffold(
        // 横屏时三键导航栏和挖孔在两侧。
        modifier = modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { if (topBar != null) topBar() else SubPageTopBar(title, onBack, actions) },
        bottomBar = {
            if (bottomBar != null) {
                Column(Modifier.background(MaterialTheme.colorScheme.background).imePadding().navigationBarsPadding()) {
                    Hairline()
                    bottomBar()
                }
            }
        },
        snackbarHost = {
            LedgerSnackbarHost(snackbar, if (bottomBar == null) Modifier.imePadding().navigationBarsPadding() else Modifier)
        },
    ) { padding ->
        val navigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        // 列表从手势条下面穿过；底部有固定栏或键盘时列表到它们上面为止，正在输入的那一行才会滚到可见处。
        val covered = when {
            bottomBar != null -> padding.calculateBottomPadding()
            keyboard > navigation -> keyboard
            else -> 0.dp
        }
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            header?.invoke()
            if (ready) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(bottom = covered),
                    contentPadding = PaddingValues(top = 4.dp, bottom = (if (covered > 0.dp) 0.dp else navigation) + 24.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
fun SubPageTopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) = PageTopBar(
    startPadding = SubPageBarStart,
    title = {
        Box(Modifier.padding(end = 4.dp)) { BackAction(onBack) }
        Text(
            title,
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
            maxLines = if (isLargeFont()) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
    },
    actions = actions,
)

/** 22dp 的图标在 48dp 点按区里居中：从这里开始，图标正好落在 24dp 左边距上。 */
val SubPageBarStart = 11.dp

@Composable
fun BackAction(onBack: () -> Unit) = PageAction(
    LedgerIcons.Back, stringResource(R.string.action_back), tint = MaterialTheme.colorScheme.onSurface, onClick = onBack,
)

/** 顶栏右侧的文字按钮（“全部忽略”、排序时的“完成”）。 */
@Composable
fun PageTextAction(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(text, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** 返回页底部的提示条：墨色，动作用反色的主题色。 */
@Composable
fun LedgerSnackbarHost(state: SnackbarHostState, modifier: Modifier = Modifier) = SnackbarHost(state, modifier) {
    Snackbar(it, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp), shape = RoundedCornerShape(26.dp))
}

/** 新的提示顶掉旧的，不排队。 */
suspend fun SnackbarHostState.showMessage(message: String) {
    currentSnackbarData?.dismiss()
    showSnackbar(message)
}

/** 带“撤销”的提示；返回用户是否点了撤销。 */
suspend fun SnackbarHostState.offerUndo(message: String, undoLabel: String): Boolean {
    currentSnackbarData?.dismiss()
    return showSnackbar(message, undoLabel, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed
}

/** 小标题下、列表末尾的说明文字。 */
@Composable
fun PageHint(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) = Text(
    text,
    modifier.padding(horizontal = PageMargin, vertical = 8.dp),
    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
    color = color,
)

/** 分组之间的细线，左右对齐页边距。 */
@Composable
fun GroupDivider(modifier: Modifier = Modifier) =
    Hairline(modifier.padding(horizontal = PageMargin).padding(top = 4.dp))

/** 行首的线性图标。 */
@Composable
fun RowIcon(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.onSurface) =
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))

/**
 * 返回页的一行。[value] 最多占半行，大字体时换到名称下面，不会把名称挤没。
 * [chevron] 只给点了会去另一处的行：进入另一页、打开选择面板、打开系统页面。
 */
@Composable
fun PageRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    leading: (@Composable () -> Unit)? = icon?.let { { RowIcon(it) } },
    subtitle: String? = null,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    subtitleMaxLines: Int = 3,
    value: String? = null,
    valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailing: (@Composable () -> Unit)? = null,
    chevron: Boolean = false,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    titleWeight: FontWeight? = null,
    minHeight: Dp = 52.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = PageMargin, vertical = 6.dp),
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val large = isLargeFont()
    val halfWidth = (LocalConfiguration.current.screenWidthDp.dp - PageMargin * 2) / 2
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = minHeight)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = titleColor,
                fontWeight = titleWeight,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = subtitleColor, maxLines = subtitleMaxLines, overflow = TextOverflow.Ellipsis)
            }
            if (large && !value.isNullOrEmpty()) {
                Text(value, style = MaterialTheme.typography.bodyMedium, color = valueColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!large && !value.isNullOrEmpty()) {
            Text(
                value,
                Modifier.padding(start = 10.dp).widthIn(max = halfWidth),
                style = MaterialTheme.typography.bodyMedium,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            trailing()
        }
        if (chevron) RowChevron()
    }
}

@Composable
fun RowChevron() = Icon(
    LedgerIcons.ChevronRight,
    contentDescription = null,
    tint = MaterialTheme.colorScheme.outline,
    modifier = Modifier.padding(start = 8.dp).size(18.dp),
)

/** 开关行：整行可点，读屏读作一个开关。 */
@Composable
fun PageSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    subtitle: String? = null,
    enabled: Boolean = true,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    contentPadding: PaddingValues = PaddingValues(horizontal = PageMargin, vertical = 6.dp),
) = PageRow(
    title = title,
    titleColor = titleColor,
    modifier = modifier
        .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
        .alpha(if (enabled) 1f else 0.5f),
    icon = icon,
    subtitle = subtitle,
    trailing = { LedgerSwitch(checked) },
    contentPadding = contentPadding,
)

/** 只负责显示，点按由所在的行处理。 */
@Composable
fun LedgerSwitch(checked: Boolean) = Switch(
    checked = checked,
    onCheckedChange = null,
    // 有内容的滑块两种状态一样大。
    thumbContent = {},
    colors = SwitchDefaults.colors(
        uncheckedThumbColor = Color.White,
        uncheckedTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
        uncheckedBorderColor = Color.Transparent,
    ),
)

/** 页尾默认收起的“已删除 / 已归档”分组标题：右侧写数量。 */
@Composable
fun CollapsedGroupHeader(title: String, count: Int, expanded: Boolean, onToggle: () -> Unit) {
    val angle by animateFloatAsState(if (expanded) 180f else 0f, label = "group-chevron")
    val state = stringResource(if (expanded) R.string.group_expanded else R.string.group_collapsed)
    PageRow(
        title = title,
        titleColor = MaterialTheme.colorScheme.onSurfaceVariant,
        value = count.toString(),
        trailing = {
            Icon(
                LedgerIcons.ChevronDown, null, Modifier.size(18.dp).rotate(angle), tint = MaterialTheme.colorScheme.outline,
            )
        },
        modifier = Modifier.semantics { stateDescription = state },
        onClick = onToggle,
    )
}

/** 页尾的“已删除 / 已归档”分组：默认收起，没有就不显示。 */
fun <T> LazyListScope.removedGroup(
    @StringRes titleRes: Int,
    items: List<T>,
    expanded: Boolean,
    onToggle: () -> Unit,
    key: (T) -> Any,
    row: @Composable (T) -> Unit,
) {
    if (items.isEmpty()) return
    item(key = "removed-header") {
        GroupDivider()
        CollapsedGroupHeader(stringResource(titleRes), items.size, expanded, onToggle)
    }
    if (expanded) items(items, key = { "removed-" + key(it) }) { row(it) }
}

/** 已删除 / 已归档的一项：行本身不可点，只有“恢复”和“彻底删除”；大字体时按钮换到名称下面。 */
@Composable
fun RemovedRow(
    name: String,
    leading: @Composable () -> Unit,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val large = isLargeFont()
    val buttons: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            InlineTextButton(stringResource(R.string.action_restore), name, MaterialTheme.colorScheme.primary, onRestore)
            InlineTextButton(stringResource(R.string.action_purge), name, MaterialTheme.colorScheme.error, onPurge)
        }
    }
    Column(modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin - 8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.alpha(0.6f)) { leading() }
            Text(
                name,
                Modifier.weight(1f).padding(start = 14.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!large) buttons()
        }
        if (large) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { buttons() }
    }
}

/** 行内的文字按钮：点按区 48dp，读屏读“恢复，出差”。 */
@Composable
fun InlineTextButton(text: String, target: String?, color: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
    val spoken = if (target == null) text else stringResource(R.string.action_on_target_cd, text, target)
    Box(
        Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            Modifier.semantics { contentDescription = spoken },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = color,
            maxLines = 1,
        )
    }
}

/** 需要马上处理的提醒：浅橙底，一次只显示一条。 */
@Composable
fun NoticeBlock(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    more: String? = null,
    actions: List<Pair<String, () -> Unit>> = emptyList(),
) {
    val accent = overspendColor()
    val aside = actions.size == 1 && more == null && !isLargeFont()
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = PageMargin, vertical = 8.dp)
            .background(noticeColor(), RoundedCornerShape(20.dp))
            .padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = if (aside || actions.isEmpty()) 14.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), fontWeight = FontWeight.SemiBold)
            Text(
                text,
                Modifier.padding(top = 2.dp, end = 8.dp),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!aside && actions.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        more.orEmpty(),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    actions.forEach { (label, onClick) -> InlineTextButton(label, null, accent, onClick) }
                }
            }
        }
        if (aside) actions.forEach { (label, onClick) -> InlineTextButton(label, null, accent, onClick) }
    }
}
