package io.github.twc528491.betterledger.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.Category
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.CategoryChipBadge
import io.github.twc528491.betterledger.ui.common.ChipRole
import io.github.twc528491.betterledger.ui.common.ChoiceChip
import io.github.twc528491.betterledger.ui.common.EditSheet
import io.github.twc528491.betterledger.ui.common.EditSheetState
import io.github.twc528491.betterledger.ui.common.LedgerIcons
import io.github.twc528491.betterledger.ui.common.SheetHeaderAction
import io.github.twc528491.betterledger.ui.common.SheetLabel
import io.github.twc528491.betterledger.ui.common.SheetTextField
import io.github.twc528491.betterledger.ui.common.cardColor
import io.github.twc528491.betterledger.ui.common.rememberEditSheetState
import io.github.twc528491.betterledger.ui.common.rememberHideKeyboard
import io.github.twc528491.betterledger.util.userMessage
import kotlinx.coroutines.launch

/** 编辑或新建分类时还没保存的内容。放在面板外面，选图标、添加二级分类时不丢。 */
@Stable
internal class CategoryDraft(val category: Category?, val type: CategoryType, val parent: Category?) {
    var name by mutableStateOf(category?.name.orEmpty())
    var iconKey by mutableStateOf(category?.iconKey)
    var pickingIcon by mutableStateOf(false)

    val dirty: Boolean get() = name.trim() != category?.name.orEmpty().trim() || iconKey != category?.iconKey

    /** 决定圆标颜色：自己；新建的二级跟随一级。 */
    val visualKey: String? get() = category?.id ?: parent?.id
}

/** 新建分类：选图标时先收起编辑面板，底下不会叠两层。 */
@Composable
internal fun NewCategorySheet(
    draft: CategoryDraft,
    save: suspend (name: String, iconKey: String?) -> Result<*>,
    onDismiss: () -> Unit,
) {
    if (!draft.pickingIcon) CategorySheet(draft, save, rememberEditSheetState(draft), onDismiss)
    CategoryIconPicker(draft)
}

@Composable
internal fun CategoryIconPicker(draft: CategoryDraft) {
    if (!draft.pickingIcon) return
    CategoryIconSheet(
        name = draft.name,
        type = draft.type,
        initialIconKey = draft.iconKey,
        visualKey = draft.visualKey,
        onDismiss = { draft.pickingIcon = false },
        onDone = {
            draft.iconKey = it
            draft.pickingIcon = false
        },
    )
}

/** 分类的编辑面板；[children] 为 null 时没有“二级分类”一栏（新建，或编辑的就是二级分类）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CategorySheet(
    draft: CategoryDraft,
    save: suspend (name: String, iconKey: String?) -> Result<*>,
    state: EditSheetState,
    onDismiss: () -> Unit,
    children: List<Category>? = null,
    onDelete: ((Category, onFailed: (String) -> Unit) -> Unit)? = null,
    onEditChild: (Category) -> Unit = {},
    onAddChild: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val category = draft.category
    EditSheet(
        title = stringResource(
            when {
                category != null -> if (draft.parent == null) R.string.set_category_edit else R.string.set_category_edit_sub
                draft.parent == null -> R.string.set_category_new
                else -> R.string.set_category_new_sub
            },
        ),
        dirty = draft.dirty,
        busy = busy,
        canSave = draft.name.isNotBlank(),
        saveLabel = stringResource(if (category == null) R.string.action_create else R.string.action_save),
        state = state,
        onDismiss = onDismiss,
        action = if (category == null || onDelete == null) null else {
            SheetHeaderAction(stringResource(R.string.action_delete), danger = true) { onDelete(category) { error = it } }
        },
        onSave = {
            busy = true
            scope.launch {
                save(draft.name, draft.iconKey).onSuccess { state.close() }.onFailure {
                    error = it.userMessage(context, if (category == null) R.string.set_create_failed else R.string.set_save_failed)
                    busy = false
                }
            }
        },
    ) {
        val hideKeyboard = rememberHideKeyboard()
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .padding(top = 28.dp, end = 14.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.set_change_icon)) {
                        hideKeyboard()
                        draft.pickingIcon = true
                    },
            ) {
                val previewName = draft.name.trim().ifEmpty { stringResource(R.string.set_category_preview_name) }
                CategoryBadge(previewName, draft.type, sizeDp = 56, visualKey = draft.visualKey ?: previewName, iconKey = draft.iconKey)
                Box(
                    Modifier.align(Alignment.BottomEnd).size(20.dp).background(cardColor(), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(LedgerIcons.Edit, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            SheetTextField(
                label = stringResource(R.string.field_name),
                value = draft.name,
                onValueChange = {
                    draft.name = it
                    error = null
                },
                modifier = Modifier.weight(1f),
                error = error,
                autoFocus = category == null && draft.name.isEmpty(),
                enabled = !busy,
            )
        }
        draft.parent?.let {
            Text(
                stringResource(R.string.set_category_parent, it.name),
                Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (children != null) {
            SheetLabel(stringResource(R.string.set_category_children))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                children.forEach { child ->
                    ChoiceChip(
                        child.name,
                        onClick = { onEditChild(child) },
                        role = ChipRole.BUTTON,
                        leading = { CategoryChipBadge(child.name, child.type, child.id, child.iconKey) },
                    )
                }
                ChoiceChip(
                    stringResource(R.string.action_add),
                    onClick = {
                        hideKeyboard()
                        onAddChild()
                    },
                    role = ChipRole.BUTTON, icon = LedgerIcons.Add, outlined = true,
                )
            }
        }
    }
}
