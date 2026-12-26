package io.github.twc528491.betterledger.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.twc528491.betterledger.R
import io.github.twc528491.betterledger.domain.model.AccountType
import io.github.twc528491.betterledger.domain.model.CategoryType
import io.github.twc528491.betterledger.domain.model.TransactionType
import io.github.twc528491.betterledger.ui.theme.LocalLedgerDarkTheme
import io.github.twc528491.betterledger.domain.calc.CategoryColorSlots
import io.github.twc528491.betterledger.domain.calc.CategoryNameKeys
import io.github.twc528491.betterledger.ui.theme.LocalCategorySlots

/**
 * UI 视觉语义（配色 / 分类与账户图标），按主题分支。
 * 表面保持中性，语义色只落在金额、变化量和分类圆标上。
 * 收入 / 支出除颜色外始终配合 + / − 号，转账配合双向箭头（UI.md 第 9 节）。
 */

/** 浮层容器色：卡片、面板、导航。 */
@Composable fun cardColor(): Color = MaterialTheme.colorScheme.surfaceContainerLow

/** 填充块：输入格、未选中的圆标、次级分区。 */
@Composable fun fillColor(): Color = MaterialTheme.colorScheme.surfaceVariant

/** 收入，以及“变好”的变化量（支出减少、净资产增加）。 */
@Composable fun incomeColor(): Color =
    if (LocalLedgerDarkTheme.current) Color(0xFF86D39A) else Color(0xFF1E7B3A)

/** 花得更多、超出预算，以及“变差”的变化量。 */
@Composable fun overspendColor(): Color =
    if (LocalLedgerDarkTheme.current) Color(0xFFFFA66B) else Color(0xFFB54E08)

/** 需要马上处理的提醒的底色，配 [overspendColor] 的动作文字。 */
@Composable fun noticeColor(): Color =
    if (LocalLedgerDarkTheme.current) Color(0xFF33241A) else Color(0xFFFBEFE6)

/** 删除、彻底删除等按钮的红色实底，文字为白色。 */
@Composable fun dangerColor(): Color =
    if (LocalLedgerDarkTheme.current) Color(0xFFB3261E) else Color(0xFFC0271D)

/** 转账：固定蓝色，不随主题色变化。 */
@Composable fun transferColor(): Color = MaterialTheme.colorScheme.tertiary

@Composable fun transferContainerColor(): Color = MaterialTheme.colorScheme.tertiaryContainer

/** 金额颜色：支出用正文色（靠负号区分），收入绿色，转账蓝色。 */
@Composable
fun amountColor(type: TransactionType): Color = when (type) {
    TransactionType.EXPENSE -> MaterialTheme.colorScheme.onSurface
    TransactionType.INCOME -> incomeColor()
    TransactionType.TRANSFER -> transferColor()
}

/** 预算进度颜色：<80% 用 [fallback]，80~100% 橙，超出也是橙；红色只留给删除和错误。 */
@Composable
fun budgetColor(permille: Int?, fallback: Color): Color = when {
    permille == null || permille < 800 -> fallback
    else -> overspendColor()
}

/** 分类 emoji（种子分类与自定义分类均使用可预测的名称 / 类型映射）。 */
object CategoryVisuals {
    private val emojiByKey = mapOf(
        "餐饮" to "🍜", "交通" to "🚌", "购物" to "🛒", "居住" to "🏠",
        "娱乐" to "🎮", "医疗" to "🏥", "其他" to "📦",
        "工资" to "💰", "其他收入" to "🎁",
    )

    private val keywordMappings = listOf(
        listOf("餐", "饭", "食", "外卖", "咖啡", "早餐", "午餐", "晚餐") to "🍜",
        listOf("交通", "公交", "地铁", "打车", "出租", "加油", "停车", "出行") to "🚌",
        listOf("购物", "买", "超市", "商场", "衣", "服饰") to "🛒",
        listOf("住", "房", "租", "居家", "家居", "水电") to "🏠",
        listOf("娱乐", "游戏", "电影", "音乐", "旅行", "旅游") to "🎮",
        listOf("医", "药", "医院", "健康", "保健") to "🏥",
        listOf("工资", "薪", "奖金", "收入", "报销", "兼职") to "💰",
        listOf("礼", "红包", "赠", "利息", "股息") to "🎁",
    )

    /** 名称对应的图标 key；规则见 [CategoryNameKeys]。 */
    fun iconKeyFor(name: String, type: CategoryType): String = CategoryNameKeys.keyFor(name, type)

    /** 用户在图标库中选择的 [iconKey] 优先；否则按名称 / 关键词映射。 */
    fun iconFor(name: String, type: CategoryType, iconKey: String? = null): ImageVector =
        (CategoryIconLibrary.find(iconKey) ?: CategoryIconLibrary.find(iconKeyFor(name, type)))?.icon
            ?: CategoryIconLibrary.fallback

    @Suppress("UNUSED_PARAMETER")
    fun emojiFor(name: String, type: CategoryType, visualKey: String = name): String {
        val normalized = name.trim()
        emojiByKey[normalized]?.let { return it }
        keywordMappings.firstOrNull { (keywords, _) ->
            keywords.any { normalized.contains(it) }
        }?.second?.let { return it }
        // visualKey 仅保留在 API 中以兼容旧调用；图标不再按随机/ID 哈希变化。
        return if (type == CategoryType.INCOME) "💵" else "📦"
    }
}

/** 一种分类颜色：图表用的浓色、圆标底色、图标色（也用作图表旁的文字）。直接查表，不再用透明度混合。 */
internal data class CategoryTone(val chart: Color, val badge: Color, val icon: Color)

internal data class CategoryTones(val light: CategoryTone, val dark: CategoryTone) {
    fun of(dark: Boolean): CategoryTone = if (dark) this.dark else light
}

/** 由 [CategoryColorSlots] 分配的 31 种颜色，最后一种是“其他”专用的灰色。注释是固定使用它的预置支出分类。 */
internal val CategoryPalette = listOf(
    CategoryTones(
        light = CategoryTone(Color(0xFFEB7535), Color(0xFFFFE7DC), Color(0xFF9F440B)),
        dark = CategoryTone(Color(0xFFE4762C), Color(0xFF3F210F), Color(0xFFFAA879)),
    ), // 0 餐饮：橙
    CategoryTones(
        light = CategoryTone(Color(0xFF008E7D), Color(0xFFDAF3ED), Color(0xFF005A4F)),
        dark = CategoryTone(Color(0xFF009584), Color(0xFF0C312B), Color(0xFF83CFC0)),
    ), // 1 交通：青
    CategoryTones(
        light = CategoryTone(Color(0xFFE379AE), Color(0xFFFFE5F0), Color(0xFF983E6E)),
        dark = CategoryTone(Color(0xFFE47EB2), Color(0xFF3E1E2E), Color(0xFFFDB0D5)),
    ), // 2 购物：粉
    CategoryTones(
        light = CategoryTone(Color(0xFF5E94F8), Color(0xFFE3EDFF), Color(0xFF345FAE)),
        dark = CategoryTone(Color(0xFF4490F2), Color(0xFF172B45), Color(0xFF93C1FE)),
    ), // 3 居住：蓝
    CategoryTones(
        light = CategoryTone(Color(0xFF9259D1), Color(0xFFF1E8FE), Color(0xFF5D3588)),
        dark = CategoryTone(Color(0xFF9854DA), Color(0xFF302340), Color(0xFFCEABFA)),
    ), // 4 娱乐：紫
    CategoryTones(
        light = CategoryTone(Color(0xFF9E2B3D), Color(0xFFFEE6E7), Color(0xFF872232)),
        dark = CategoryTone(Color(0xFFC13F5B), Color(0xFF411E23), Color(0xFFFE9EAB)),
    ), // 5 医疗：深红
    CategoryTones(
        light = CategoryTone(Color(0xFFE6B01E), Color(0xFFF7ECD4), Color(0xFF7E5E00)),
        dark = CategoryTone(Color(0xFFEFBC3A), Color(0xFF362803), Color(0xFFF7D382)),
    ), // 6 日用：金
    CategoryTones(
        light = CategoryTone(Color(0xFF3F3E7E), Color(0xFFE9EBFE), Color(0xFF454580)),
        dark = CategoryTone(Color(0xFF4F5C99), Color(0xFF24293E), Color(0xFFAEBBEC)),
    ), // 7 服饰：靛蓝
    CategoryTones(
        light = CategoryTone(Color(0xFF62BFD2), Color(0xFFDBF2F7), Color(0xFF0B6F80)),
        dark = CategoryTone(Color(0xFF62CFE8), Color(0xFF0C2F37), Color(0xFF9CE5F7)),
    ), // 8 通讯：天青
    CategoryTones(
        light = CategoryTone(Color(0xFF787200), Color(0xFFEFEED8), Color(0xFF544F00)),
        dark = CategoryTone(Color(0xFF7D7600), Color(0xFF2D2B0D), Color(0xFFC5C181)),
    ), // 9 教育：橄榄
    CategoryTones(
        light = CategoryTone(Color(0xFF597330), Color(0xFFE8F0DE), Color(0xFF3F5618)),
        dark = CategoryTone(Color(0xFF5E7F3E), Color(0xFF232E19), Color(0xFFADC898)),
    ), // 10 运动：苔绿
    CategoryTones(
        light = CategoryTone(Color(0xFFC09EF0), Color(0xFFF1E8FD), Color(0xFF705393)),
        dark = CategoryTone(Color(0xFFC3A6F6), Color(0xFF2E253D), Color(0xFFDECEFF)),
    ), // 11 旅行：淡紫
    CategoryTones(
        light = CategoryTone(Color(0xFF897F6B), Color(0xFFF0ECE5), Color(0xFF554C3B)),
        dark = CategoryTone(Color(0xFFA79D8A), Color(0xFF2E2A22), Color(0xFFCAC3B5)),
    ), // 12 宠物：灰驼
    CategoryTones(
        light = CategoryTone(Color(0xFFFFA2A3), Color(0xFFFEE6E6), Color(0xFF95494C)),
        dark = CategoryTone(Color(0xFFFCB0AF), Color(0xFF3A2323), Color(0xFFFEC8C7)),
    ), // 13 人情：珊瑚
    CategoryTones(
        light = CategoryTone(Color(0xFF6E451A), Color(0xFFF8EADE), Color(0xFF69441D)),
        dark = CategoryTone(Color(0xFF86581D), Color(0xFF372715), Color(0xFFDBB68F)),
    ), // 14 汽车：深棕
    CategoryTones(
        light = CategoryTone(Color(0xFF676E84), Color(0xFFEAEDF5), Color(0xFF464C5F)),
        dark = CategoryTone(Color(0xFF929CC4), Color(0xFF262937), Color(0xFFBBC2E0)),
    ), // 15 数码：蓝灰
    CategoryTones(
        light = CategoryTone(Color(0xFFD0A98C), Color(0xFFF9EADF), Color(0xFF835836)),
        dark = CategoryTone(Color(0xFFE8BF98), Color(0xFF34271B), Color(0xFFEFD1B5)),
    ), // 16 育儿：浅驼
    CategoryTones(
        light = CategoryTone(Color(0xFF88AAC1), Color(0xFFE4EFF6), Color(0xFF4A677B)),
        dark = CategoryTone(Color(0xFF8DAFC6), Color(0xFF202C34), Color(0xFFBBD4E5)),
    ), // 17 办公：雾蓝
    CategoryTones(
        light = CategoryTone(Color(0xFF006F97), Color(0xFFDCF1FC), Color(0xFF005474)),
        dark = CategoryTone(Color(0xFF3F7D90), Color(0xFF192E34), Color(0xFF9AC6D5)),
    ), // 18 水电：深蓝
    CategoryTones(
        light = CategoryTone(Color(0xFFA83072), Color(0xFFFFE5EF), Color(0xFF802456)),
        dark = CategoryTone(Color(0xFFB6267E), Color(0xFF3E1E2F), Color(0xFFF59FCA)),
    ), // 19 美容：玫红
    CategoryTones(
        light = CategoryTone(Color(0xFF285559), Color(0xFFE2F0F1), Color(0xFF2C5558)),
        dark = CategoryTone(Color(0xFF366969), Color(0xFF1C2E2E), Color(0xFFA1C6C6)),
    ), // 20 保险：墨青
    CategoryTones(
        light = CategoryTone(Color(0xFF615D49), Color(0xFFEEEDE5), Color(0xFF514D3C)),
        dark = CategoryTone(Color(0xFF6B6A58), Color(0xFF2B2B23), Color(0xFFBFBFB0)),
    ), // 21 维修：灰褐
    CategoryTones(
        light = CategoryTone(Color(0xFF9977A3), Color(0xFFF3E9F6), Color(0xFF62456B)),
        dark = CategoryTone(Color(0xFF99849A), Color(0xFF2F272F), Color(0xFFC8B8C8)),
    ), // 22 税费：灰紫
    CategoryTones(
        light = CategoryTone(Color(0xFF8885C3), Color(0xFFEBEBFD), Color(0xFF555186)),
        dark = CategoryTone(Color(0xFF8E7CB8), Color(0xFF2C263A), Color(0xFFC2B5E3)),
    ), // 23 订阅：藕荷蓝
    CategoryTones(
        light = CategoryTone(Color(0xFF8CB672), Color(0xFFE6F1DF), Color(0xFF4C6F34)),
        dark = CategoryTone(Color(0xFF93B66E), Color(0xFF232E18), Color(0xFFBFD9A5)),
    ), // 24 生鲜：嫩绿
    CategoryTones(
        light = CategoryTone(Color(0xFFEE545A), Color(0xFFFEE6E5), Color(0xFF9A3538)),
        dark = CategoryTone(Color(0xFFFF6461), Color(0xFF411E1C), Color(0xFFFEABA5)),
    ), // 25 零食：番茄红
    CategoryTones(
        light = CategoryTone(Color(0xFF906252), Color(0xFFF8E9E4), Color(0xFF694234)),
        dark = CategoryTone(Color(0xFFA17A6C), Color(0xFF342621), Color(0xFFD5B6AB)),
    ), // 26 咖啡：赭
    CategoryTones(
        light = CategoryTone(Color(0xFF7AC9B2), Color(0xFFDEF2EB), Color(0xFF28725F)),
        dark = CategoryTone(Color(0xFF7CBA9F), Color(0xFF1B2F26), Color(0xFFB0DDC8)),
    ), // 27 家政：薄荷
    CategoryTones(
        light = CategoryTone(Color(0xFFA07B48), Color(0xFFF6EBDD), Color(0xFF684819)),
        dark = CategoryTone(Color(0xFFAB9351), Color(0xFF312914), Color(0xFFCEBC8E)),
    ), // 28 快递：土黄
    CategoryTones(
        light = CategoryTone(Color(0xFF9D6E79), Color(0xFFF8E8EB), Color(0xFF67404A)),
        dark = CategoryTone(Color(0xFFAF6E77), Color(0xFF392326), Color(0xFFE1AEB4)),
    ), // 29 捐赠：豆沙
    CategoryTones(
        light = CategoryTone(Color(0xFF562730), Color(0xFFF9E8EA), Color(0xFF6B3E45)),
        dark = CategoryTone(Color(0xFF904E43), Color(0xFF3A231F), Color(0xFFE5AFA5)),
    ), // 30 烟酒：酒红
    CategoryTones(
        light = CategoryTone(Color(0xFF9DA1A9), Color(0xFFEAEDF1), Color(0xFF60636A)),
        dark = CategoryTone(Color(0xFF7D818A), Color(0xFF282A2F), Color(0xFFBBBEC5)),
    ), // 31 其他：其他灰
)

/** 分类的一组颜色；未分类、并入“其他”的扇区和查不到的分类传 null 或未知 ID，得到灰色。 */
internal fun categoryTone(categoryId: String?, dark: Boolean, slots: Map<String, Int>): CategoryTone =
    CategoryPalette[slots[categoryId] ?: CategoryColorSlots.OTHER].of(dark)

@Composable
@ReadOnlyComposable
internal fun categoryTone(categoryId: String?): CategoryTone =
    categoryTone(categoryId, LocalLedgerDarkTheme.current, LocalCategorySlots.current)

/** 账户类型图标：与分类同一套线性图标，都不是真实商标；统一用中性色。 */
object AccountVisuals {
    private val icons: Map<AccountType, ImageVector> = mapOf(
        AccountType.CASH to lineIcon(
            "Account.cash",
            "M5.2 6h13.6a2.2 2.2 0 0 1 2.2 2.2v7.6a2.2 2.2 0 0 1-2.2 2.2h-13.6a2.2 2.2 0 0 1-2.2-2.2v-7.6a2.2 2.2 0 0 1 2.2-2.2zM9.3 12a2.7 2.7 0 1 0 5.4 0a2.7 2.7 0 1 0-5.4 0z",
            listOf(IconDot(6.4f, 12f, 1f), IconDot(17.6f, 12f, 1f)),
        ),
        AccountType.BANK to lineIcon(
            "Account.bank",
            "M3.5 9.5L12 4l8.5 5.5zM3.5 20h17M6 9.5V17M10 9.5V17M14 9.5V17M18 9.5V17",
        ),
        AccountType.ALIPAY to lineIcon(
            "Account.wallet",
            "M4 8.5V17a2.5 2.5 0 0 0 2.5 2.5H18a2 2 0 0 0 2-2V10a2 2 0 0 0-2-2H6a2 2 0 0 1 0-4h10.5V8M20 11.7h-4a2 2 0 0 0 0 4h4",
        ),
        AccountType.WECHAT to lineIcon(
            "Account.chat",
            "M12 4c5 0 9 3.2 9 7.4s-4 7.4-9 7.4c-1.1 0-2.2-0.2-3.2-0.5L4.5 20l1-3.5C3.9 15.2 3 13.4 3 11.4 3 7.2 7 4 12 4zM9.84 8.2l2.16 3.04 2.16-3.04M12 11.24v3.36M10.08 12.6h3.84",
        ),
        AccountType.CREDIT_CARD to lineIcon(
            "Account.credit",
            "M5.2 5.2h13.6a2.2 2.2 0 0 1 2.2 2.2v9.2a2.2 2.2 0 0 1-2.2 2.2h-13.6a2.2 2.2 0 0 1-2.2-2.2v-9.2a2.2 2.2 0 0 1 2.2-2.2zM3 9.7h18M6.5 14.8h3.5",
        ),
        AccountType.SAVINGS to lineIcon(
            "Account.savings",
            "M4.3 11.5c0.8-2.9 3.6-4.7 7.2-4.7 1 0 2 0.1 2.9 0.4l2.9-1.7v3.2c1 0.8 1.7 1.7 2.1 2.8H21v4h-1.9a7 7 0 0 1-2.1 2.2v2.3h-3v-1.2a11 11 0 0 1-4.5 0V20h-3v-2.5C4.8 16.2 4 14.7 4 13c0-0.5 0.1-1 0.3-1.5zM4.2 12C3.2 11.5 2.7 10.6 3 9.5M9 10.3c1.3-0.4 2.7-0.4 4 0",
            listOf(IconDot(15.8f, 11.6f, 1.1f)),
        ),
        AccountType.INVESTMENT to lineIcon(
            "Account.invest",
            "M4.2 9.5h2.1a0.8 0.8 0 0 1 0.8 0.8v4.9a0.8 0.8 0 0 1-0.8 0.8h-2.1a0.8 0.8 0 0 1-0.8-0.8v-4.9a0.8 0.8 0 0 1 0.8-0.8zM10.95 6.5h2.1a0.8 0.8 0 0 1 0.8 0.8v5.4a0.8 0.8 0 0 1-0.8 0.8h-2.1a0.8 0.8 0 0 1-0.8-0.8v-5.4a0.8 0.8 0 0 1 0.8-0.8zM17.7 9h2.1a0.8 0.8 0 0 1 0.8 0.8v3.9a0.8 0.8 0 0 1-0.8 0.8h-2.1a0.8 0.8 0 0 1-0.8-0.8v-3.9a0.8 0.8 0 0 1 0.8-0.8zM5.25 6.3v3.2M5.25 16v3.7M12 3.5v3M12 13.5v4.5M18.75 5v4M18.75 14.5V18.5",
        ),
        AccountType.LOAN to lineIcon(
            "Account.loan",
            "M6.2 5.2h11.6a2.5 2.5 0 0 1 2.5 2.5v10.1a2.5 2.5 0 0 1-2.5 2.5h-11.6a2.5 2.5 0 0 1-2.5-2.5v-10.1a2.5 2.5 0 0 1 2.5-2.5zM8 3v4M16 3v4M9.62 10.08l2.38 3.34 2.38-3.34M12 13.42v3.7M9.89 14.92h4.22",
        ),
        AccountType.OTHER to lineIcon(
            "Account.other",
            "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0z",
            listOf(IconDot(8f, 12f, 1.2f), IconDot(12f, 12f, 1.2f), IconDot(16f, 12f, 1.2f)),
        ),
    )

    fun iconFor(type: AccountType): ImageVector = icons.getValue(type)
}

/** 账户类型显示名资源（各界面共用）。 */
@get:StringRes
val AccountType.labelRes: Int
    get() = when (this) {
        AccountType.CASH -> R.string.core_account_type_cash
        AccountType.BANK -> R.string.core_account_type_bank
        AccountType.ALIPAY -> R.string.core_account_type_alipay
        AccountType.WECHAT -> R.string.core_account_type_wechat
        AccountType.CREDIT_CARD -> R.string.core_account_type_credit_card
        AccountType.SAVINGS -> R.string.core_account_type_savings
        AccountType.INVESTMENT -> R.string.core_account_type_investment
        AccountType.LOAN -> R.string.core_account_type_loan
        AccountType.OTHER -> R.string.core_account_type_other
    }

/** 账户类型显示名（当前语言）。 */
@Composable
@ReadOnlyComposable
fun accountTypeLabel(type: AccountType): String = stringResource(type.labelRes)

/** 交易类型显示名资源：支出 / 收入 / 转账。 */
@get:StringRes
val TransactionType.labelRes: Int
    get() = when (this) {
        TransactionType.EXPENSE -> R.string.type_expense
        TransactionType.INCOME -> R.string.type_income
        TransactionType.TRANSFER -> R.string.type_transfer
    }

/** 交易类型显示名（当前语言）。 */
@Composable
@ReadOnlyComposable
fun transactionTypeLabel(type: TransactionType): String = stringResource(type.labelRes)

/** 分类类型显示名资源：支出 / 收入。 */
@get:StringRes
val CategoryType.labelRes: Int
    get() = when (this) {
        CategoryType.EXPENSE -> R.string.core_category_type_expense
        CategoryType.INCOME -> R.string.core_category_type_income
    }

/** 分类类型显示名（当前语言）。 */
@Composable
@ReadOnlyComposable
fun categoryTypeLabel(type: CategoryType): String = stringResource(type.labelRes)

/** 带色底圆标的 emoji 图标。 */
@Composable
fun EmojiBadge(
    emoji: String,
    background: Color,
    modifier: Modifier = Modifier,
    sizeDp: Int = 36,
) {
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .background(background, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, fontSize = (sizeDp * 0.55f).sp)
    }
}

/** 圆标：浅色调圆底 + 同色相图标，分类与账户共用。 */
@Composable
fun TonalIconBadge(
    icon: ImageVector,
    background: Color,
    tint: Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    sizeDp: Int = 36,
) {
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .background(background, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size((sizeDp * 0.55f).coerceAtLeast(16f).dp),
        )
    }
}

/** 分类圆标；[iconKey] 为用户在图标库中选择的图标，缺省按名称映射。 */
@Composable
fun CategoryBadge(
    name: String,
    type: CategoryType,
    modifier: Modifier = Modifier,
    sizeDp: Int = 36,
    visualKey: String = name,
    iconKey: String? = null,
) {
    val tone = categoryTone(visualKey)
    TonalIconBadge(
        icon = CategoryVisuals.iconFor(name, type, iconKey),
        background = tone.badge,
        tint = tone.icon,
        contentDescription = stringResource(R.string.core_cd_category_icon, name),
        modifier = modifier,
        sizeDp = sizeDp,
    )
}

/** 账户圆标。 */
@Composable
fun AccountBadge(type: AccountType, modifier: Modifier = Modifier, sizeDp: Int = 36) {
    TonalIconBadge(
        icon = AccountVisuals.iconFor(type),
        background = fillColor(),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        contentDescription = stringResource(R.string.core_cd_account_icon, accountTypeLabel(type)),
        modifier = modifier,
        sizeDp = sizeDp,
    )
}
