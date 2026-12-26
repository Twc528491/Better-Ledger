package io.github.twc528491.betterledger.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Exposure
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.ui.common.MINUS
import io.github.twc528491.betterledger.ui.common.fillColor
import io.github.twc528491.betterledger.ui.theme.LedgerNumerals
import io.github.twc528491.betterledger.util.Money

/**
 * 实际余额的输入草稿。正负号单独保存：很多数字键盘没有负号键，欠款账户靠界面上的正负切换；
 * 直接键入或粘贴带负号的金额同样有效。
 */
internal data class BalanceInput(val negative: Boolean = false, val digits: String = "") {

    val isBlank: Boolean get() = digits.isEmpty()

    /** 最小货币单位；未填或不完整时为 null。 */
    val minor: Long? get() = Money.parseToMinor(digits.removeSuffix("."))?.let { if (negative) -it else it }

    fun typed(text: String): BalanceInput {
        val cleaned = text.filter { it.isDigit() || it == '.' }
        val sign = negative || text.any { it == '-' || it == '−' || it == '－' }
        if (cleaned.isEmpty()) return copy(negative = sign, digits = "")
        val whole = cleaned.substringBefore('.').trimStart('0').ifEmpty { "0" }.take(MAX_WHOLE_DIGITS)
        val normalized = if ('.' in cleaned) {
            whole + "." + cleaned.substringAfter('.').filter(Char::isDigit).take(2)
        } else {
            whole
        }
        return BalanceInput(sign, normalized)
    }

    fun toggledSign(): BalanceInput = copy(negative = !negative)

    companion object {
        private const val MAX_WHOLE_DIGITS = 12

        /** 账面为负（欠款）的账户默认按负数填写。 */
        fun startingFrom(bookBalance: Long) = BalanceInput(negative = bookBalance < 0)
    }
}

/** 余额输入框：币种符号与正负号由左侧显示，右侧按钮切换正负。 */
@Composable
internal fun BalanceField(
    input: BalanceInput,
    onChange: (BalanceInput) -> Unit,
    currency: String,
    /** 当前账本的本位币：相同时不写币种符号。 */
    base: String?,
    /** 读屏标签；视觉上的标签由调用方自行放置。 */
    description: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.headlineSmall,
    /** 未填时显示的提示；为空时显示灰色的 0.00。 */
    blankHint: String? = null,
    imeAction: ImeAction = ImeAction.Done,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    // 规范化后的文本可能与键入的不同（如去掉多余小数）：光标随之移到末尾，其余情况保留用户的光标。
    var field by remember { mutableStateOf(TextFieldValue(input.digits, TextRange(input.digits.length))) }
    val shown = if (field.text == input.digits) field else TextFieldValue(input.digits, TextRange(input.digits.length))
    val textStyle = LedgerNumerals.of(style).copy(
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.SemiBold,
    )
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = shown,
            onValueChange = { typed ->
                val next = input.typed(typed.text)
                field = if (typed.text == next.digits) typed else TextFieldValue(next.digits, TextRange(next.digits.length))
                if (next != input) onChange(next)
            },
            modifier = Modifier.weight(1f).semantics { contentDescription = description },
            singleLine = true,
            textStyle = textStyle,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
            keyboardActions = keyboardActions,
            decorationBox = { inner ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val faded = MaterialTheme.colorScheme.outline
                    if (!input.isBlank || blankHint == null) {
                        Text(
                            (if (input.negative) MINUS else "") + if (base == null || currency == base) "" else Money.symbolFor(currency),
                            style = textStyle,
                            color = if (input.isBlank && !input.negative) faded else textStyle.color,
                        )
                    }
                    Box {
                        if (input.isBlank) {
                            Text(
                                blankHint ?: "0.00",
                                style = if (blankHint == null) textStyle else style,
                                color = faded,
                                maxLines = 1,
                            )
                        }
                        inner()
                    }
                }
            },
        )
        IconButton(onClick = { onChange(input.toggledSign()) }, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.Outlined.Exposure,
                contentDescription = stringResource(R.string.account_calibrate_toggle_sign),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** [BalanceField] 的浅色圆角底。 */
@Composable
internal fun Modifier.balanceFieldBackground(): Modifier =
    background(fillColor(), MaterialTheme.shapes.medium).heightIn(min = 48.dp).padding(start = 14.dp, end = 4.dp)
