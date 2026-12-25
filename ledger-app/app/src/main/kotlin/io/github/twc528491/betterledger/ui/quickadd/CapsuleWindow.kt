package io.github.twc528491.betterledger.ui.quickadd

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.transaction.AmountEntry
import io.github.twc528491.betterledger.util.Money

/** 小窗在胶囊四周留的空，画阴影用；里面的触摸不做任何事。 */
internal const val CAPSULE_MARGIN_SIDE = 24
internal const val CAPSULE_MARGIN_TOP = 22
internal const val CAPSULE_MARGIN_BOTTOM = 32

internal object CapsuleTestTags {
    const val CAPSULE = "capsule"
    const val RESULT = "capsule_result"
    const val UNDO = "capsule_undo"
}

/**
 * 小悬浮窗的内容：胶囊或结果胶囊，窗口只比它大一圈。
 * [result] 与 [capsule] 可以是两笔付款：上一笔的结果淡出时，下一笔已经进来。
 */
@Composable
internal fun CapsuleWindow(
    stage: PanelStage,
    cover: StageCover,
    capsule: QuickAddUiState?,
    waiting: Int,
    result: QuickAddUiState?,
    isIgnored: Boolean,
    /** 正在显示的是结果。 */
    isResult: Boolean,
    /** 屏幕宽度，像素。 */
    screenWidth: Int,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    onUndo: () -> Unit,
    onUndoLeft: (() -> Float) -> Unit = {},
) {
    val density = LocalDensity.current
    val side = with(density) { CAPSULE_MARGIN_SIDE.dp.roundToPx() }
    val top = with(density) { CAPSULE_MARGIN_TOP.dp.roundToPx() }
    val bottom = with(density) { CAPSULE_MARGIN_BOTTOM.dp.roundToPx() }
    val height = with(density) { CAPSULE_HEIGHT.dp.roundToPx() }
    val limit = (screenWidth - side * 2).toFloat()
    val face = capsule?.let { rememberCapsuleFace(it, waiting, limit) }
    val resultFace = result?.let { rememberResultFace(it, isIgnored, limit) }
    val target = ((if (isResult) resultFace?.width else face?.width) ?: 0f).toInt()
    // 换内容时先保持较宽的，停稳后再收窄；多出来的是偶数，胶囊仍在正中。
    var held by remember { mutableIntStateOf(0) }
    val width = if (held > target) target + (held - target + 1) / 2 * 2 else target
    LaunchedEffect(target) {
        if (target > held) held = target
        stage.awaitRest()
        held = target
    }
    SideEffect { if (resultFace != null) onUndoLeft { stage.resultRect.left + resultFace.undoLeft } }

    with(density) {
        PanelRoot(
            stage, cover, face, resultFace, bottom.toFloat(),
            Modifier.size((width + side * 2).toDp(), (top + height + bottom).toDp()),
        ) {
            val extra = (CAPSULE_TOUCH_HEIGHT - CAPSULE_HEIGHT) / 2
            val touch = Modifier
                .offset(((width - target) / 2 + side).toDp(), (CAPSULE_MARGIN_TOP - extra).dp)
                .size(target.toDp(), CAPSULE_TOUCH_HEIGHT.dp)
            if (isResult && result != null && resultFace != null) {
                val sentence = resultSentence(result, isIgnored)
                val undo = stringResource(R.string.action_undo)
                Row(touch.testTag(CapsuleTestTags.RESULT)) {
                    Spacer(
                        Modifier.size(resultFace.undoLeft.toDp(), CAPSULE_TOUCH_HEIGHT.dp).semantics {
                            contentDescription = sentence
                            liveRegion = LiveRegionMode.Polite
                        },
                    )
                    Spacer(
                        Modifier.weight(1f).fillMaxHeight().testTag(CapsuleTestTags.UNDO).semantics {
                            role = Role.Button
                            contentDescription = undo
                            onClick {
                                onUndo()
                                true
                            }
                        },
                    )
                }
            } else if (!isResult && capsule != null) {
                val described = capsuleDescription(capsule, waiting)
                val expand = stringResource(R.string.capsule_action_expand)
                val dismiss = stringResource(R.string.capsule_action_dismiss)
                Box(
                    touch.testTag(CapsuleTestTags.CAPSULE).semantics {
                        role = Role.Button
                        contentDescription = described
                        liveRegion = LiveRegionMode.Polite
                        onClick(expand) {
                            onExpand()
                            true
                        }
                        customActions = listOf(
                            CustomAccessibilityAction(dismiss) {
                                onDismiss()
                                true
                            },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun capsuleDescription(state: QuickAddUiState, waiting: Int): String {
    val minor = Money.parseToMinor(AmountEntry.forSaving(state.amountText)) ?: 0L
    return listOfNotNull(
        stringResource(typeName(state.type)),
        Money.formatWithCurrency(minor, state.baseCurrency),
        capsuleHint(state).takeIf { state.type != TransactionType.TRANSFER || state.needsDecision() },
        if (waiting > 0) pluralStringResource(R.plurals.panel_waiting, waiting, waiting) else null,
    ).joinToString("，")
}
