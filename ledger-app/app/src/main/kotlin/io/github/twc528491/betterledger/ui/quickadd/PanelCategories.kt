package io.github.twc528491.betterledger.ui.quickadd

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.ui.common.CategoryDot
import io.github.twc528491.betterledger.ui.common.CategoryVisuals
import io.github.twc528491.betterledger.ui.common.categoryTone
import io.github.twc528491.betterledger.ui.transaction.CategorySelection

/** “全部分类”的一行。 */
internal sealed interface CategoryRow {
    /** 一级分类和它的二级分类。 */
    data class Group(val root: Category, val children: List<Category>) : CategoryRow

    /** 连续几个没有二级的一级分类，排成三列。 */
    data class Singles(val roots: List<Category>) : CategoryRow
}

/** 按用户自己的顺序排列，不重新分组（纯函数）。 */
internal fun categoryRows(categories: List<Category>): List<CategoryRow> = buildList {
    CategorySelection.roots(categories).sortedBy { it.sortOrder }.forEach { root ->
        val children = CategorySelection.children(categories, root.id).sortedBy { it.sortOrder }
        val last = lastOrNull()
        when {
            children.isNotEmpty() -> add(CategoryRow.Group(root, children))
            last is CategoryRow.Singles -> set(lastIndex, CategoryRow.Singles(last.roots + root))
            else -> add(CategoryRow.Singles(listOf(root)))
        }
    }
}

/** 把项放进三列；放不下名称的占两列（纯函数）。返回每行的“项, 占几列”。 */
internal fun <T> packThreeColumns(items: List<T>, isWide: (T) -> Boolean): List<List<Pair<T, Int>>> {
    val rows = mutableListOf(mutableListOf<Pair<T, Int>>())
    items.forEach { item ->
        val span = if (isWide(item)) 2 else 1
        if (rows.last().sumOf { it.second } + span > 3) rows += mutableListOf<Pair<T, Int>>()
        rows.last() += item to span
    }
    return rows.filter { it.isNotEmpty() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AllCategories(
    categories: List<Category>,
    selectedId: String?,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** 选中的那一项排在窗口的什么高度，用来滚到它。 */
    onSelectedPlaced: (Float) -> Unit = {},
) {
    val rows = remember(categories) { categoryRows(categories) }
    val measurer = rememberTextMeasurer()
    val style = panelText(15, FontWeight.SemiBold)
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 4.dp).selectableGroup()) {
        val column = maxWidth / 3
        fun nameWidth(category: Category) = with(density) { measurer.measure(category.name, style, maxLines = 1).size.width.toDp() }
        val rootColumn = scaledDp(60f, 34f)
        Column {
            rows.forEach { row ->
                when (row) {
                    is CategoryRow.Group -> {
                        // 名称长过一般的两三个字时独占一行，二级排在下面。
                        val isLong = nameWidth(row.root) > rootColumn - 46.dp
                        val children: @Composable (Modifier) -> Unit = { childModifier ->
                            FlowRow(childModifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                row.children.forEach { child ->
                                    ChoicePill(
                                        child.name, child.id == selectedId, { onPick(child.id) },
                                        Modifier.testTag(QuickAddTestTags.category(child.id)).reportWhen(child.id == selectedId, onSelectedPlaced),
                                    )
                                }
                            }
                        }
                        if (isLong) {
                            Column(Modifier.padding(vertical = 4.dp)) {
                                RootCategory(row.root, row.root.id == selectedId, onPick, Modifier.fillMaxWidth().reportWhen(row.root.id == selectedId, onSelectedPlaced), hasChildren = true)
                                children(Modifier.padding(start = rootColumn))
                            }
                        } else {
                            Row(Modifier.padding(vertical = 4.dp)) {
                                RootCategory(row.root, row.root.id == selectedId, onPick, Modifier.width(rootColumn).reportWhen(row.root.id == selectedId, onSelectedPlaced), hasChildren = true)
                                children(Modifier.weight(1f))
                            }
                        }
                    }
                    is CategoryRow.Singles -> {
                        val packed = packThreeColumns(row.roots) { nameWidth(it) > column - 50.dp }
                        Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            packed.forEach { line ->
                                Row {
                                    line.forEach { (root, span) ->
                                        RootCategory(
                                            root, root.id == selectedId, onPick,
                                            Modifier.weight(span.toFloat()).reportWhen(root.id == selectedId, onSelectedPlaced),
                                        )
                                    }
                                    val used = line.sumOf { it.second }
                                    if (used < 3) Spacer(Modifier.weight((3 - used).toFloat()))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.reportWhen(isSelected: Boolean, report: (Float) -> Unit): Modifier =
    if (isSelected) onGloballyPositioned { report(it.restBounds().center.y) } else this

@Composable
private fun RootCategory(
    category: Category,
    selected: Boolean,
    onPick: (String) -> Unit,
    modifier: Modifier,
    hasChildren: Boolean = false,
) {
    val tone = categoryTone(category.id)
    val description = if (hasChildren) stringResource(R.string.quick_add_cd_record_to_root, category.name) else null
    Row(
        modifier
            .heightIn(min = 44.dp)
            .testTag(QuickAddTestTags.category(category.id))
            .selectable(selected, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { onPick(category.id) }
            .semantics { if (description != null) contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CategoryDot(
            CategoryVisuals.iconFor(category.name, category.type, category.iconKey),
            tone.badge, tone.icon, selected, 36.dp, iconSize = 20.dp,
        )
        Text(
            category.name,
            style = panelText(15, FontWeight.SemiBold, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
