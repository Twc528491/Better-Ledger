package io.github.twc528491.betterledger.ui.common

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.util.Money

/** 用系统数字键盘输入的正金额：最多十位整数、两位小数。输入不合规则时保持原样。 */
internal object AmountDraft {
    private val Pattern = Regex("""\d{0,10}(\.\d{0,2})?""")

    fun edit(old: String, new: String): String {
        val decimalComma = '.' !in new && Regex("""\d+,\d{0,2}""").matches(new)
        val plain = new.trim().let { if (decimalComma) it.replace(',', '.') else it.replace(",", "") }
        val text = if (plain.startsWith(".")) "0$plain" else plain
        return if (Pattern.matches(text)) text else old
    }

    fun of(minor: Long?): String = minor?.let { Money.formatMinor(it).replace(",", "").removeSuffix(".00") }.orEmpty()

    fun minorOf(text: String): Long? = Money.parseToMinor(text.removeSuffix("."))
}

/** 编辑面板最上面的大数字：点它就能输入；没在输入时按“7,000.00”显示，空着显示灰色 0.00。 */
@Composable
fun SheetAmountField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    currency: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    autoFocus: Boolean = false,
    enabled: Boolean = true,
) {
    val focus = remember { FocusRequester() }
    val hideKeyboard = rememberHideKeyboard()
    var focused by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
    val muted = MaterialTheme.colorScheme.outline
    val shown = when {
        focused && value.isNotEmpty() -> value
        value.isNotEmpty() -> AmountDraft.minorOf(value)?.let(Money::formatMinor) ?: value
        else -> "0.00"
    }
    val text = bigAmountText(
        symbol = Money.symbolFor(currency),
        whole = shown.substringBefore('.'),
        fraction = if ('.' in shown) "." + shown.substringAfter('.') else "",
        muted = if (value.isEmpty()) muted else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column(modifier) {
        BasicTextField(
            value = field,
            onValueChange = { new ->
                val edited = AmountDraft.edit(value, new.text)
                // 光标只停在末尾：显示的数字带大小不同的小数，不逐字对位。
                field = TextFieldValue(edited, TextRange(edited.length))
                if (edited != value) onValueChange(edited)
            },
            enabled = enabled,
            singleLine = true,
            cursorBrush = SolidColor(Color.Transparent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { hideKeyboard() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .semantics {
                    contentDescription = label
                    if (error != null) error(error)
                },
            decorationBox = { inner ->
                Box(Modifier.heightIn(min = 60.dp), contentAlignment = Alignment.CenterStart) {
                    Box(Modifier.alpha(0f)) { inner() }
                    ShrinkToFit(
                        text,
                        44.sp,
                        Modifier.fillMaxWidth().clearAndSetSemantics {},
                        reservePx = with(LocalDensity.current) { 6.dp.roundToPx() },
                        color = if (value.isEmpty()) muted else MaterialTheme.colorScheme.onSurface,
                        trailing = { size -> if (focused) AmountCaret(size) },
                    )
                }
            },
        )
        FieldError(error)
    }
}

@Composable
private fun AmountCaret(size: TextUnit) {
    val blink by rememberInfiniteTransition(label = "caret").animateFloat(
        1f, 0f, infiniteRepeatable(keyframes { durationMillis = 1000; 1f at 0; 1f at 500; 0f at 501; 0f at 1000 }), label = "caret",
    )
    val height = with(LocalDensity.current) { size.toDp() } * 0.86f
    Box(
        Modifier.padding(start = 3.dp).size(width = 2.dp, height = height)
            .graphicsLayer { alpha = blink }
            .background(MaterialTheme.colorScheme.primary),
    )
}
