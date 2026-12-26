package io.github.twc528491.betterledger.ui.transaction

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.common.ChoiceChip
import io.github.twc528491.betterledger.ui.common.PairedButtons
import io.github.twc528491.betterledger.ui.common.PrimaryButton
import io.github.twc528491.betterledger.ui.common.SecondaryButton
import io.github.twc528491.betterledger.ui.common.SheetDragHandle
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.common.isLargeFont
import io.github.twc528491.betterledger.ui.common.rememberHapticTick
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.util.DateLabels
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.distinctUntilChanged

private val WheelItemHeight = 44.dp
private const val WheelVisibleItems = 5

/**
 * 年 / 月 / 日三列滚轮日期选择。只改日期，保留原来的本地时分；[withTime] 时再加时、分两列。
 * 各列共享一条选中带；快捷项（今天 / 昨天 / 前天）会带动滚轮平滑滚到目标日期。
 * [zone] 为解释日期用的时区（定时扣款按规则自己的时区）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateWheelSheet(
    initialTime: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
    withTime: Boolean = false,
) {
    val initial = remember(initialTime, zone) { Instant.ofEpochMilli(initialTime).atZone(zone) }
    val initialDate = initial.toLocalDate()
    val today = remember(zone) { LocalDate.now(zone) }
    val years = remember(initialDate, today) {
        (minOf(initialDate.year, today.year) - 20)..(maxOf(initialDate.year, today.year) + 5)
    }
    var year by remember(initialDate) { mutableIntStateOf(initialDate.year) }
    var month by remember(initialDate) { mutableIntStateOf(initialDate.monthValue) }
    var day by remember(initialDate) { mutableIntStateOf(initialDate.dayOfMonth) }
    var hour by remember(initial) { mutableIntStateOf(initial.hour) }
    var minute by remember(initial) { mutableIntStateOf(initial.minute) }
    val lastDay = DatePickerSelection.monthLength(year, month)
    val safeDay = day.coerceAtMost(lastDay)
    val selectedDate = LocalDate.of(year, month, safeDay)
    val shortcuts = remember(today) {
        listOf(
            R.string.label_today to today,
            R.string.label_yesterday to today.minusDays(1),
            R.string.label_day_before_yesterday to today.minusDays(2),
        )
    }
    val locale = LocalConfiguration.current.locales[0]
    val yearFormat = stringResource(R.string.add_wheel_year_value)
    val dayFormat = stringResource(R.string.add_wheel_day_value)
    val tick = rememberHapticTick()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { SheetDragHandle() },
    ) {
        val splitTime = withTime && (isLargeFont() || LocalConfiguration.current.screenWidthDp < 400)
        val visibleItems = if (splitTime) 3 else WheelVisibleItems
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 20.dp),
        ) {
            Text(
                stringResource(if (withTime) R.string.add_choose_date_time else R.string.add_choose_date),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
            )
            Text(
                DatePickerSelection.longLabel(selectedDate, locale) + if (withTime) " %02d:%02d".format(hour, minute) else "",
                style = LedgerNumerals.of(MaterialTheme.typography.bodyLarge),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (!withTime) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    shortcuts.forEach { (label, date) ->
                        ChoiceChip(
                            stringResource(label),
                            onClick = {
                                year = date.year
                                month = date.monthValue
                                day = date.dayOfMonth
                            },
                            modifier = Modifier.weight(1f),
                            selected = selectedDate == date,
                            fill = true,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            val timeWheels: @Composable RowScope.() -> Unit = {
                WheelColumn(
                    count = 24,
                    selectedIndex = hour,
                    label = { "%02d".format(it) },
                    description = stringResource(R.string.add_wheel_hour),
                    onSelected = { if (it != hour) { hour = it; tick() } },
                    modifier = Modifier.weight(1f),
                    visibleItems = visibleItems,
                )
                WheelColumn(
                    count = 60,
                    selectedIndex = minute,
                    label = { "%02d".format(it) },
                    description = stringResource(R.string.add_wheel_minute),
                    onSelected = { if (it != minute) { minute = it; tick() } },
                    modifier = Modifier.weight(1f),
                    visibleItems = visibleItems,
                )
            }
            WheelBand(visibleItems) {
                WheelColumn(
                    count = years.count(),
                    selectedIndex = year - years.first,
                    label = { yearFormat.format(years.first + it) },
                    description = stringResource(R.string.add_wheel_year),
                    onSelected = { index ->
                        val y = years.first + index
                        if (y != year) { year = y; tick() }
                    },
                    modifier = Modifier.weight(1.4f),
                    visibleItems = visibleItems,
                )
                WheelColumn(
                    count = 12,
                    selectedIndex = month - 1,
                    label = { DateLabels.month(it + 1, locale) },
                    description = stringResource(R.string.add_wheel_month),
                    onSelected = { index ->
                        if (index + 1 != month) { month = index + 1; tick() }
                    },
                    modifier = Modifier.weight(1f),
                    visibleItems = visibleItems,
                )
                WheelColumn(
                    count = lastDay,
                    selectedIndex = safeDay - 1,
                    label = { dayFormat.format(it + 1) },
                    description = stringResource(R.string.add_wheel_day),
                    onSelected = { index ->
                        if (index + 1 != safeDay) { day = index + 1; tick() }
                    },
                    modifier = Modifier.weight(1f),
                    visibleItems = visibleItems,
                )
                if (withTime && !splitTime) timeWheels()
            }
            if (splitTime) {
                Spacer(Modifier.height(8.dp))
                WheelBand(visibleItems, timeWheels)
            }
            PairedButtons(
                Modifier.padding(top = 16.dp),
                secondary = { SecondaryButton(stringResource(R.string.action_cancel), onDismiss) },
                primary = {
                    PrimaryButton(
                        stringResource(R.string.action_confirm),
                        onClick = {
                            onConfirm(
                                if (withTime) selectedDate.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
                                else DatePickerSelection.withPickedDate(initialTime, selectedDate, zone),
                            )
                        },
                    )
                },
            )
        }
    }
}

/** 几列滚轮共用一条选中带，视觉上是一行“当前日期”。 */
@Composable
private fun WheelBand(visibleItems: Int, columns: @Composable RowScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().height(WheelItemHeight * visibleItems)) {
        Box(
            Modifier.align(Alignment.Center).fillMaxWidth().height(WheelItemHeight)
                .background(fillColor(), MaterialTheme.shapes.medium),
        )
        Row(Modifier.fillMaxWidth(), content = columns)
    }
}

/**
 * 单列滚轮。滚动中实时回报居中项；外部选中值变化（快捷项、月份天数收缩）时平滑滚动对齐。
 */
@Composable
private fun WheelColumn(
    count: Int,
    selectedIndex: Int,
    label: (Int) -> String,
    description: String,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    visibleItems: Int = WheelVisibleItems,
) {
    val target = selectedIndex.coerceIn(0, count - 1)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = target)
    val itemPx = with(LocalDensity.current) { WheelItemHeight.toPx() }
    val centered by remember(state, itemPx) { derivedStateOf { state.centeredIndex(itemPx) } }
    val latestOnSelected by rememberUpdatedState(onSelected)
    val latestCount by rememberUpdatedState(count)

    // 程序滚动（快捷项 / 天数收缩）期间不回报中间值，避免动画途经的年份改写选择。
    val programmatic = remember { booleanArrayOf(false) }

    // 用户滚动时持续更新选中值（居中项）；滚动停止时再确认一次最终项。
    LaunchedEffect(state) {
        snapshotFlow { state.centeredIndex(itemPx) to state.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (index, _) ->
                if (!programmatic[0]) latestOnSelected(index.coerceIn(0, latestCount - 1))
            }
    }
    // 外部改值：非用户滚动时平滑对齐到目标项。
    LaunchedEffect(target, count) {
        if (state.isScrollInProgress && !programmatic[0]) return@LaunchedEffect
        if (state.centeredIndex(itemPx) != target) {
            programmatic[0] = true
            try {
                state.animateScrollToItem(target)
            } finally {
                programmatic[0] = false
            }
        }
    }

    val padding: Dp = WheelItemHeight * (visibleItems / 2)
    LazyColumn(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Center),
        contentPadding = PaddingValues(vertical = padding),
        modifier = modifier.height(WheelItemHeight * visibleItems)
            .semantics { contentDescription = description }
            .wheelEdgeFade(),
    ) {
        items(count = count, key = { it }) { index ->
            val selected = index == centered
            Box(Modifier.fillMaxWidth().height(WheelItemHeight), contentAlignment = Alignment.Center) {
                Text(
                    label(index),
                    style = LedgerNumerals.of(
                        if (selected) MaterialTheme.typography.titleMedium
                        else MaterialTheme.typography.bodyLarge,
                    ),
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 内容前后留白让第 N 项滚到顶部时恰好位于选中带；据此由首项与偏移推算居中项。 */
private fun LazyListState.centeredIndex(itemPx: Float): Int =
    firstVisibleItemIndex + if (firstVisibleItemScrollOffset > itemPx / 2) 1 else 0

/** 上下边缘渐隐，用透明度遮罩实现，与任何背景色都协调。 */
private fun Modifier.wheelEdgeFade(): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.3f to Color.Black,
                    0.7f to Color.Black,
                    1f to Color.Transparent,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
