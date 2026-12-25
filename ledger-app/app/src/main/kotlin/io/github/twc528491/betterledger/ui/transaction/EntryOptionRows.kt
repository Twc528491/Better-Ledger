package io.github.twc528491.betterledger.ui.transaction

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.Account
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.ShrinkingAmount
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.PageMargin
import io.github.twc528491.betterledger.util.DateLabels
import java.time.LocalDate

/** 小标题一列的宽度（含左边距），账户与日期两行的选项因此左对齐。 */
internal val LabelColumn = 69.dp

@Composable
private fun OptionDivider() = Box(Modifier.size(1.dp, 14.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)))

/** 一排账户，点一下就选好；太多时横向滑动，打开时已滚到选中的那个。 */
@Composable
internal fun AccountOptions(
    label: String,
    accounts: List<Account>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** 提示这一行需要核对或补上时用醒目的颜色。 */
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    labelWeight: FontWeight = FontWeight.Normal,
    listState: LazyListState = rememberLazyListState(),
) {
    val selectedIndex = accounts.indexOfFirst { it.id == selectedId }
    LaunchedEffect(selectedIndex, accounts.size) {
        if (selectedIndex < 0) return@LaunchedEffect
        val layout = listState.layoutInfo
        val info = layout.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
        val hidden = info == null || info.offset < 0 || info.offset + info.size > layout.viewportEndOffset
        if (hidden) listState.scrollToItem((selectedIndex - 1).coerceAtLeast(0))
    }
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(LabelColumn).padding(start = PageMargin, end = 4.dp)) {
            ShrinkingAmount(label, labelColor, 12.sp, weight = labelWeight)
        }
        OptionDivider()
        LazyRow(
            state = listState,
            modifier = Modifier.weight(1f).selectableGroup().semantics { contentDescription = label },
            contentPadding = PaddingValues(start = 6.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(accounts, key = { it.id }) { account ->
                val selected = account.id == selectedId
                Box(
                    Modifier
                        .clip(CircleShape)
                        .selectable(selected = selected, role = Role.RadioButton) { onSelect(account.id) }
                        .heightIn(min = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        account.name,
                        Modifier
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 日期条显示的一段日期，共 [DAYS] 天（纯计算）。 */
internal object DateStripWindow {
    const val DAYS = 28

    /**
     * 最右一天。选中的日期在最近 28 天内时总是今天；否则（在滚轮里选了更早或未来的日期，或在编辑旧账单）
     * 换到包含它的一段。[currentEnd] 为现在显示的一段：仍包含选中日期时不动，点选相邻日期不会跳。
     */
    fun endFor(selected: LocalDate, today: LocalDate, currentEnd: LocalDate?): LocalDate = when {
        contains(today, selected) -> today
        currentEnd != null && contains(currentEnd, selected) -> currentEnd
        selected > today -> selected
        else -> selected.plusDays(DAYS / 2L)
    }

    fun daysEndingAt(end: LocalDate): List<LocalDate> = (DAYS - 1 downTo 0).map { end.minusDays(it.toLong()) }

    private fun contains(end: LocalDate, date: LocalDate) = date <= end && date > end.minusDays(DAYS.toLong())
}

/** 一排日期，今天在最右；左侧月份点开滚轮，选更早或未来的日期。 */
@Composable
internal fun DateOptions(
    selected: LocalDate,
    today: LocalDate,
    onSelect: (LocalDate) -> Unit,
    onOpenPicker: () -> Unit,
    modifier: Modifier = Modifier,
    /** 换窗口接着显示时，最左边是哪一天、滑出去多少像素；为空时对准选中的日期。 */
    firstDate: Pair<LocalDate, Int>? = null,
    onScrolled: (Pair<LocalDate, Int>) -> Unit = {},
) {
    val locale = LocalConfiguration.current.locales[0]
    var end by remember { mutableStateOf(DateStripWindow.endFor(selected, today, null)) }
    val wanted = DateStripWindow.endFor(selected, today, end)
    if (wanted != end) end = wanted
    val days = remember(end) { DateStripWindow.daysEndingAt(end) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val available = maxWidth - LabelColumn - 1.dp - 18.dp
        // 每格不小于 48dp，且正好排满：滑动停下时两端都是完整的日期。
        val visible = (available / 48.dp).toInt().coerceIn(3, 7)
        val cellWidth = available / visible
        val index = days.indexOf(selected)
        val kept = remember { days.indexOf(firstDate?.first).takeIf { it >= 0 } }
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = (kept ?: (index - visible + 1)).coerceIn(0, days.size - visible),
            initialFirstVisibleItemScrollOffset = if (kept != null) firstDate?.second ?: 0 else 0,
        )
        var isKept by remember { mutableStateOf(kept != null) }
        LaunchedEffect(listState, days) {
            // 只记停稳的位置，否则换窗口后会停在两天中间。
            snapshotFlow {
                if (listState.isScrollInProgress) null else listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
            }.collect { rest -> rest?.let { (at, offset) -> days.getOrNull(at)?.let { onScrolled(it to offset) } } }
        }
        LaunchedEffect(end, index) {
            if (isKept) {
                isKept = false
                return@LaunchedEffect
            }
            val first = listState.firstVisibleItemIndex
            if (index < first || index >= first + visible) {
                listState.scrollToItem((index - visible / 2).coerceIn(0, days.size - visible))
            }
        }
        val shownMonth by remember(days, visible) {
            derivedStateOf { days[(listState.firstVisibleItemIndex + visible / 2).coerceAtMost(days.lastIndex)] }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .width(LabelColumn)
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.add_choose_date), onClick = onOpenPicker)
                    .heightIn(min = 52.dp)
                    .padding(start = PageMargin),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f, fill = false)) {
                    val color = MaterialTheme.colorScheme.onSurfaceVariant
                    ShrinkingAmount(DateLabels.month(shownMonth.monthValue, locale), color, 12.sp, weight = FontWeight.Normal)
                    if (shownMonth.year != today.year) ShrinkingAmount("${shownMonth.year}", color, 10.sp, weight = FontWeight.Normal)
                }
                Icon(LedgerIcons.ChevronDown, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OptionDivider()
            LazyRow(
                state = listState,
                modifier = Modifier.padding(start = 6.dp).width(available).selectableGroup(),
                flingBehavior = rememberSnapFlingBehavior(listState, SnapPosition.Start),
            ) {
                items(days, key = { it.toEpochDay() }) { date ->
                    val isSelected = date == selected
                    val name = when (date) {
                        today -> stringResource(R.string.label_today)
                        today.minusDays(1) -> stringResource(R.string.label_yesterday)
                        else -> DateLabels.weekday(date.dayOfWeek, locale)
                    }
                    val description = "${DateLabels.shortDate(date, today, locale)} $name"
                    val color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    Column(
                        Modifier
                            .width(cellWidth)
                            .padding(horizontal = 2.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(date) }
                            .heightIn(min = 50.dp)
                            .clearAndSetSemantics { contentDescription = description },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        ShrinkingAmount(name, color, 11.sp, weight = FontWeight.Normal)
                        Text(
                            "${date.dayOfMonth}",
                            style = LedgerNumerals.of(MaterialTheme.typography.bodyLarge),
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = color,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                        )
                    }
                }
            }
        }
    }
}
