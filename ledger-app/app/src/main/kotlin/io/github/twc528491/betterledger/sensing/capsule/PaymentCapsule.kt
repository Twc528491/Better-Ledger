package io.github.twc528491.betterledger.sensing.capsule

import io.github.twc528491.betterledger.ui.common.LedgerButton
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.common.CategoryBadge
import io.github.twc528491.betterledger.ui.common.cardColor
import io.github.twc528491.betterledger.ui.common.rememberHapticSave
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.ui.theme.LedgerSpacing
import kotlin.math.roundToInt

internal object CapsuleTestTags {
    const val CAPSULE = "payment_capsule"
    const val CARD = "payment_capsule_card"
    const val RECORDED = "payment_capsule_recorded"
    fun choice(categoryId: String) = "payment_capsule_choice_$categoryId"
}

/** 胶囊高约 38dp；上下各留 5dp 给阴影，合起来正好是 48dp 的最小触摸高度。 */
private val CAPSULE_HEIGHT = 38.dp
private val SHADOW_VERTICAL = 5.dp
private val SHADOW_HORIZONTAL = 8.dp

/** 窗口按内容取宽时系统最多给 320dp，减去两侧阴影。 */
private val CARD_MAX_WIDTH = 304.dp

@Composable
internal fun PaymentCapsule(state: CapsuleState, controller: PaymentCapsuleController) {
    val kind = when (state.phase) {
        CapsulePhase.Collapsed -> 0
        is CapsulePhase.Expanded -> 1
        is CapsulePhase.Recorded -> 2
    }
    // 换一笔或换一种形态时淡入；窗口尺寸直接到位，不做逐帧改变窗口大小的动画。
    key(state.item.paymentId, kind) {
        val alpha = remember { Animatable(0f) }
        LaunchedEffect(Unit) { alpha.animateTo(1f, tween(FADE_MS)) }
        Box(
            Modifier
                .graphicsLayer { this.alpha = alpha.value }
                .padding(horizontal = SHADOW_HORIZONTAL),
        ) {
            when (state.phase) {
                CapsulePhase.Collapsed -> CollapsedCapsule(state, controller::expand, controller::swipeAway)
                is CapsulePhase.Expanded -> ExpandedCard(state, state.phase.busy, controller)
                is CapsulePhase.Recorded ->
                    RecordedCapsule(state, state.phase.busy, controller::undo, controller::swipeAway)
            }
        }
    }
}

@Composable
private fun CollapsedCapsule(state: CapsuleState, onExpand: () -> Unit, onDismiss: () -> Unit) {
    val item = state.item
    val hint = when {
        state.needsReview -> stringResource(R.string.capsule_needs_review)
        item.type == TransactionType.TRANSFER -> stringResource(R.string.type_transfer)
        else -> state.selected?.let { stringResource(R.string.capsule_guess, it.label) }
            ?: stringResource(R.string.capsule_choose_category)
    }
    val waitingText = if (state.waiting > 0) {
        pluralStringResource(R.plurals.capsule_waiting, state.waiting, state.waiting)
    } else {
        null
    }
    val description = listOfNotNull(item.sourceText, item.amountText, hint, waitingText).joinToString("，")
    val expandLabel = stringResource(R.string.capsule_action_expand)
    val dismissLabel = stringResource(R.string.capsule_action_dismiss)
    Box(
        modifier = Modifier
            .testTag(CapsuleTestTags.CAPSULE)
            .swipeUpToDismiss(onDismiss)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onExpand,
            )
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                liveRegion = LiveRegionMode.Polite
                onClick(expandLabel) { onExpand(); true }
                customActions = listOf(CustomAccessibilityAction(dismissLabel) { onDismiss(); true })
            }
            .padding(vertical = SHADOW_VERTICAL),
    ) {
        Surface(
            shape = CircleShape,
            color = cardColor(),
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 4.dp,
            modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        ) {
            Row(
                modifier = Modifier.heightIn(min = CAPSULE_HEIGHT).padding(start = 6.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
            ) {
                PaymentBadge(state, sizeDp = 26)
                Text(
                    item.amountText,
                    style = LedgerNumerals.of(MaterialTheme.typography.titleSmall),
                    maxLines = 1,
                )
                Text(
                    hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 120.dp),
                )
                if (state.waiting > 0) {
                    Text(
                        "+${state.waiting}",
                        style = LedgerNumerals.of(MaterialTheme.typography.labelMedium),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpandedCard(state: CapsuleState, busy: Boolean, controller: PaymentCapsuleController) {
    val item = state.item
    val hapticSave = rememberHapticSave()
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cardColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
        modifier = Modifier
            .padding(top = SHADOW_VERTICAL, bottom = 10.dp)
            .widthIn(max = minOf(CARD_MAX_WIDTH, screenWidth - 32.dp))
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
            .testTag(CapsuleTestTags.CARD),
    ) {
        Column(
            modifier = Modifier.padding(LedgerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.xs),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.sm),
            ) {
                PaymentBadge(state, sizeDp = 40)
                Column {
                    Text(item.amountText, style = LedgerNumerals.of(MaterialTheme.typography.titleLarge), maxLines = 1)
                    Text(
                        item.sourceText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (state.needsReview) {
                Text(
                    listOfNotNull(item.reviewReason, stringResource(R.string.capsule_review_text)).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                )
                LedgerButton(
                    onClick = controller::openDetails,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.capsule_action_review)) }
                return@Column
            }
            if (item.type != TransactionType.TRANSFER) {
                val selected = state.selected
                Text(
                    when {
                        selected == null -> stringResource(R.string.prediction_none)
                        state.isPredicted -> stringResource(R.string.prediction_category, selected.fullLabel)
                        else -> selected.fullLabel
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item.choices.forEach { choice ->
                        ChoiceChip(
                            label = choice.label,
                            selected = choice.category.id == state.selectedId,
                            enabled = !busy,
                            onClick = { controller.select(choice.category.id) },
                            modifier = Modifier.testTag(CapsuleTestTags.choice(choice.category.id)),
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.sm)) {
                FilledTonalButton(
                    onClick = controller::openDetails,
                    enabled = !busy,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.quick_add_more), maxLines = 1) }
                LedgerButton(
                    onClick = {
                        hapticSave()
                        controller.record()
                    },
                    enabled = !busy && state.canRecord,
                    modifier = Modifier.weight(2f).heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.capsule_action_record), maxLines = 1) }
            }
        }
    }
}

/** 比标准 FilterChip 窄：五个两字分类要能排在一行里；触摸高度仍为 48dp。 */
@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick,
                interactionSource = remember { MutableInteractionSource() }, indication = null,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .background(if (selected) colors.primaryContainer else Color.Transparent, shape)
                .border(1.dp, if (selected) colors.primaryContainer else colors.outline, shape)
                .padding(horizontal = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RecordedCapsule(state: CapsuleState, busy: Boolean, onUndo: () -> Unit, onDismiss: () -> Unit) {
    val text = state.selected?.let { stringResource(R.string.capsule_recorded_to, it.label) }
        ?: stringResource(R.string.capsule_recorded)
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .testTag(CapsuleTestTags.RECORDED)
            .swipeUpToDismiss(onDismiss)
            .padding(vertical = SHADOW_VERTICAL),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = CircleShape, color = colors.primary, contentColor = colors.onPrimary, shadowElevation = 4.dp) {
            Row(
                modifier = Modifier.heightIn(min = CAPSULE_HEIGHT),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(start = LedgerSpacing.md)
                        .widthIn(max = 200.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(enabled = !busy, role = Role.Button, onClick = onUndo)
                        .heightIn(min = CAPSULE_HEIGHT)
                        .padding(horizontal = LedgerSpacing.md),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.action_undo),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.primaryContainer.takeIf { it != colors.primary } ?: colors.onPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

/** 选中的分类图标；还没有分类、转账或需要核对时用对应的符号。 */
@Composable
private fun PaymentBadge(state: CapsuleState, sizeDp: Int) {
    val category = state.selected?.category
    if (category != null && !state.needsReview) {
        CategoryBadge(
            name = category.name, type = category.type, sizeDp = sizeDp,
            visualKey = category.id, iconKey = category.iconKey,
        )
        return
    }
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.size(sizeDp.dp).background(colors.secondaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = when {
                state.needsReview -> Icons.Rounded.PriorityHigh
                state.item.type == TransactionType.TRANSFER -> Icons.Rounded.SwapHoriz
                else -> Icons.Rounded.Category
            },
            contentDescription = null,
            tint = colors.onSecondaryContainer,
            modifier = Modifier.size((sizeDp * 0.6f).dp),
        )
    }
}

/** 跟手上移，超过一小段距离松手即收起，否则弹回。 */
@Composable
private fun Modifier.swipeUpToDismiss(onDismiss: () -> Unit): Modifier {
    var dragged by remember { mutableFloatStateOf(0f) }
    return this
        .pointerInput(onDismiss) {
            val threshold = DISMISS_DISTANCE.toPx()
            detectVerticalDragGestures(
                onDragEnd = { if (dragged <= -threshold) onDismiss() else dragged = 0f },
                onDragCancel = { dragged = 0f },
            ) { change, amount ->
                change.consume()
                dragged = (dragged + amount).coerceAtMost(0f)
            }
        }
        .offset { IntOffset(0, dragged.roundToInt()) }
}

private val DISMISS_DISTANCE = 14.dp
private const val FADE_MS = 160
