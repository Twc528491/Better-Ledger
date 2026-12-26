package io.github.twc528491.betterledger.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.CategoryIconLibrary
import io.github.twc528491.betterledger.ui.common.CategoryVisuals
import io.github.twc528491.betterledger.ui.common.LibraryIcon
import io.github.twc528491.betterledger.ui.common.PairedButtons
import io.github.twc528491.betterledger.ui.common.PrimaryButton
import io.github.twc528491.betterledger.ui.common.SecondaryButton
import io.github.twc528491.betterledger.ui.common.SheetDragHandle
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing
import io.github.twc528491.betterledger.ui.theme.PageMargin

/** 分类图标选择面板：只选图标，选好回到编辑面板，跟着“保存”走。null 表示按名称自动匹配。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryIconSheet(
    name: String,
    type: CategoryType,
    initialIconKey: String?,
    /** 决定圆标颜色的分类 ID；新建时还没有。 */
    visualKey: String?,
    onDismiss: () -> Unit,
    onDone: (String?) -> Unit,
) {
    var selectedIconKey by remember { mutableStateOf(initialIconKey) }
    val previewName = name.trim().ifEmpty { stringResource(R.string.set_category_preview_name) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { SheetDragHandle() },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val maxSheetHeight = maxHeight * 0.9f
            val fontScale = LocalDensity.current.fontScale
            // 常规宽度 6 列；窄屏或大字体减少列数，保证每格 ≥ 48dp 且标签可读。
            val columns = when {
                maxWidth >= 352.dp && fontScale < 1.3f -> 6
                maxWidth >= 300.dp && fontScale < 1.6f -> 5
                else -> 4
            }
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = maxSheetHeight)
                    .padding(start = PageMargin, end = PageMargin, bottom = 16.dp),
            ) {
                Row(Modifier.padding(bottom = LedgerSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                    CategoryBadge(previewName, type, sizeDp = 44, visualKey = visualKey ?: previewName, iconKey = selectedIconKey)
                    Column(Modifier.weight(1f).padding(start = LedgerSpacing.sm)) {
                        Text(
                            stringResource(R.string.set_choose_icon),
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                        )
                        Text(
                            CategoryIconLibrary.find(selectedIconKey)?.label ?: stringResource(R.string.set_icon_auto_match),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    contentPadding = PaddingValues(bottom = LedgerSpacing.xs),
                ) {
                    item(key = "auto", span = { GridItemSpan(maxLineSpan) }) {
                        AutoIconOption(
                            icon = CategoryVisuals.iconFor(previewName, type, null),
                            selected = selectedIconKey == null,
                            onClick = { selectedIconKey = null },
                        )
                    }
                    CategoryIconLibrary.groups.forEach { (groupTitle, icons) ->
                        item(key = "group-$groupTitle", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                stringResource(groupTitle),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(
                                    start = LedgerSpacing.xxs,
                                    top = LedgerSpacing.sm,
                                    bottom = LedgerSpacing.xxs,
                                ),
                            )
                        }
                        items(icons, key = { it.key }) { icon ->
                            LibraryIconCell(
                                icon = icon,
                                selected = selectedIconKey == icon.key,
                                onClick = { selectedIconKey = icon.key },
                            )
                        }
                    }
                }
                PairedButtons(
                    Modifier.padding(top = LedgerSpacing.sm),
                    secondary = { SecondaryButton(stringResource(R.string.action_cancel), onDismiss) },
                    primary = { PrimaryButton(stringResource(R.string.action_done), { onDone(selectedIconKey) }) },
                )
            }
        }
    }
}

@Composable
private fun AutoIconOption(icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = LedgerSpacing.xxs, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconCircle(icon = icon, contentDescription = null, selected = selected)
        Column(Modifier.weight(1f).padding(start = LedgerSpacing.sm)) {
            Text(
                stringResource(R.string.set_icon_auto),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(R.string.set_icon_auto_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LibraryIconCell(icon: LibraryIcon, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconCircle(icon = icon.icon, contentDescription = icon.label, selected = selected)
        Text(
            icon.label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = LedgerSpacing.xxs, start = 2.dp, end = 2.dp)
                .clearAndSetSemantics { },
        )
    }
}

@Composable
private fun IconCircle(icon: ImageVector, contentDescription: String?, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val base = Modifier
        .size(44.dp)
        .clip(CircleShape)
        .background(if (selected) colors.primaryContainer else fillColor(), CircleShape)
    Box(
        modifier = if (selected) base.border(2.dp, colors.primary, CircleShape) else base,
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}
