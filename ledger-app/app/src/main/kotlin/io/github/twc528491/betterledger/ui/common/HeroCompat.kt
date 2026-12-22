package io.github.twc528491.betterledger.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp

/** 过渡用：各页换成新版式后删除。 */
@Composable
fun LedgerHeroCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth(), content = content)

enum class HeroTone { INCOME, BALANCE, NEGATIVE }

@Composable
@Suppress("UNUSED_PARAMETER")
fun HeroFigure(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    tone: HeroTone? = null,
    divider: Boolean = false,
) = SummaryFigure(label, value, modifier, valueSize = if (large) 40.sp else 16.sp)
