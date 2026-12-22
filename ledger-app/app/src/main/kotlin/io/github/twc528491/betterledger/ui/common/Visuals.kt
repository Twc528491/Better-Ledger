package io.github.twc528491.betterledger.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.RequestQuote
import androidx.compose.material.icons.rounded.Savings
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
import io.github.twc528491.betterledger.ui.theme.LocalCategorySlots
import io.github.twc528491.betterledger.ui.theme.readableOn
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp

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

/** 预算进度颜色：<80% 用 [fallback]，80~100% 橙，超支红。 */
@Composable
fun budgetColor(permille: Int?, fallback: Color): Color = when {
    permille == null || permille < 800 -> fallback
    permille <= 1000 -> overspendColor()
    else -> MaterialTheme.colorScheme.error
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

    private val iconKeyByName = mapOf(
        "餐饮" to "food",
        "交通" to "transit",
        "购物" to "shopping",
        "居住" to "home",
        "娱乐" to "movie",
        "医疗" to "medical",
        "其他" to "other",
        "工资" to "salary",
        "其他收入" to "other_income",
        "日用" to "daily",
        "服饰" to "clothing",
        "通讯" to "phone",
        "教育" to "education",
        "运动" to "fitness",
        "旅行" to "travel",
        "宠物" to "pets",
        "人情" to "gift",
        "汽车" to "car",
        "数码" to "devices",
        "育儿" to "childcare",
        "办公" to "office",
        "水电" to "electric",
        "美容" to "spa",
        "保险" to "insurance",
        "维修" to "repair",
        "税费" to "tax",
        "订阅" to "subscription",
        "生鲜" to "fresh",
        "零食" to "snack",
        "咖啡" to "coffee",
        "家政" to "housekeeping",
        "快递" to "delivery",
        "捐赠" to "donation",
        "烟酒" to "tobacco",
        "奖金" to "bonus",
        "兼职" to "work",
        "经营" to "business",
        "理财" to "invest",
        "报销" to "reimburse",
        "礼金" to "present",
        "退款" to "refund",
        "租金" to "rent",
        "分红" to "dividend",
        "利息" to "interest",
        "补贴" to "subsidy",
        "奖学金" to "scholarship",
        "稿费" to "royalty",
        "佣金" to "commission",
        "二手出售" to "secondhand",
    )

    private val iconKeywords = listOf(
        listOf("订阅", "会员", "月费") to "subscription",
        listOf("生鲜", "蔬菜", "水果") to "fresh",
        listOf("零食", "甜品", "蛋糕") to "snack",
        listOf("咖啡", "奶茶", "茶饮") to "coffee",
        listOf("家政", "保洁", "钟点工") to "housekeeping",
        listOf("快递", "邮寄", "包裹") to "delivery",
        listOf("捐赠", "慈善", "公益") to "donation",
        listOf("烟酒", "香烟", "酒水") to "tobacco",
        listOf("餐", "饭", "食", "外卖", "早餐", "午餐", "晚餐") to "food",
        listOf("交通", "公交", "地铁", "打车", "出租", "加油", "停车", "出行") to "transit",
        listOf("购物", "买", "超市", "商场") to "shopping",
        listOf("租房", "住房", "家居", "居家", "水电") to "home",
        listOf("娱乐", "游戏", "电影", "音乐") to "movie",
        listOf("医", "药", "医院", "健康", "保健") to "medical",
        listOf("工资", "薪", "奖金", "报销") to "salary",
        listOf("礼", "红包", "赠", "人情") to "gift",
    )

    /** 英文预置分类名（values-en/strings_core.xml 中的 seed_cat_*，小写）→ 图标 key。 */
    private val iconKeyByEnglishName = mapOf(
        "food" to "food",
        "transport" to "transit",
        "shopping" to "shopping",
        "housing" to "home",
        "entertainment" to "movie",
        "medical" to "medical",
        "other" to "other",
        "salary" to "salary",
        "other income" to "other_income",
        "household" to "daily",
        "clothing" to "clothing",
        "phone" to "phone",
        "education" to "education",
        "fitness" to "fitness",
        "travel" to "travel",
        "pets" to "pets",
        "gifts" to "gift",
        "car" to "car",
        "electronics" to "devices",
        "childcare" to "childcare",
        "office" to "office",
        "utilities" to "electric",
        "beauty" to "spa",
        "insurance" to "insurance",
        "repairs" to "repair",
        "taxes" to "tax",
        "subscriptions" to "subscription",
        "groceries" to "fresh",
        "snacks" to "snack",
        "coffee" to "coffee",
        "housekeeping" to "housekeeping",
        "shipping" to "delivery",
        "donations" to "donation",
        "tobacco & alcohol" to "tobacco",
        "bonus" to "bonus",
        "side job" to "work",
        "business" to "business",
        "investments" to "invest",
        "reimbursement" to "reimburse",
        "gift money" to "present",
        "refunds" to "refund",
        "rental income" to "rent",
        "dividends" to "dividend",
        "interest" to "interest",
        "allowances" to "subsidy",
        "scholarships" to "scholarship",
        "royalties" to "royalty",
        "commissions" to "commission",
        "resale" to "secondhand",
    )

    /**
     * 英文关键词（小写词干）：名称中任一单词以词干开头即命中，如 "grocer" 命中 "Groceries"；
     * 三个字母以内的词干只匹配整词（或加 s 的复数）。
     * 顺序即优先级：具体的在前、宽泛的在后，与中文关键词表保持一致。
     */
    private val englishIconKeywords = listOf(
        listOf("subscription", "membership", "streaming", "netflix", "spotify") to "subscription",
        listOf("grocer", "produce", "vegetable", "fruit", "fresh") to "fresh",
        listOf("snack", "dessert", "cake", "candy", "sweets", "bakery") to "snack",
        listOf("coffee", "cafe", "latte", "tea", "boba") to "coffee",
        listOf("housekeep", "cleaning", "cleaner", "maid") to "housekeeping",
        listOf("shipping", "delivery", "postage", "parcel", "courier") to "delivery",
        listOf("donat", "charity", "charities") to "donation",
        listOf("tobacco", "cigar", "alcohol", "liquor", "wine", "beer") to "tobacco",
        listOf("food", "dining", "dine", "meal", "restaurant", "breakfast", "lunch", "dinner", "takeout", "takeaway", "eat") to "food",
        listOf("taxi", "uber", "lyft", "cab") to "taxi",
        listOf("fuel", "gas", "petrol") to "fuel",
        listOf("parking") to "parking",
        listOf("transport", "transit", "bus", "subway", "metro", "train", "commut", "fare") to "transit",
        listOf("travel", "trip", "flight", "hotel", "vacation", "holiday") to "travel",
        listOf("car", "auto", "vehicle") to "car",
        listOf("shopping", "shop", "supermarket", "mall", "store") to "shopping",
        listOf("cloth", "apparel", "fashion", "shoe") to "clothing",
        listOf("rent", "mortgage", "housing", "home", "furniture", "utilit") to "home",
        listOf("electric", "water", "power") to "electric",
        listOf("phone", "mobile", "internet", "wifi", "broadband") to "phone",
        listOf("electronic", "gadget", "computer", "laptop", "device") to "devices",
        listOf("entertainment", "game", "gaming", "movie", "cinema", "film", "music", "concert") to "movie",
        listOf("medical", "medicine", "health", "hospital", "doctor", "pharmac", "dental", "clinic") to "medical",
        listOf("educat", "tuition", "school", "course", "class", "book") to "education",
        listOf("gym", "fitness", "sport", "workout") to "fitness",
        listOf("pet", "vet") to "pets",
        listOf("child", "baby", "kid") to "childcare",
        listOf("beauty", "salon", "cosmetic", "spa", "makeup") to "spa",
        listOf("haircut", "barber", "hair") to "haircut",
        listOf("insurance") to "insurance",
        listOf("repair", "maintenance") to "repair",
        listOf("tax", "taxes", "fee") to "tax",
        listOf("office", "stationery") to "office",
        listOf("refund", "cashback") to "refund",
        listOf("dividend", "invest", "stock", "fund", "crypto") to "invest",
        listOf("interest") to "interest",
        listOf("salary", "wage", "payroll", "paycheck", "income", "bonus", "reimburse") to "salary",
        listOf("gift", "present", "red packet") to "gift",
    )

    private val wordSeparator = Regex("[^\\p{L}\\p{N}&]+")

    private fun englishIconKey(name: String): String? {
        val lower = name.lowercase(java.util.Locale.ROOT)
        iconKeyByEnglishName[lower]?.let { return it }
        val words = lower.split(wordSeparator).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        return englishIconKeywords.firstOrNull { (stems, _) ->
            stems.any { stem ->
                when {
                    ' ' in stem -> lower.contains(stem)
                    // 短词干只做整词（含复数）匹配，避免 "car" 命中 "card"
                    stem.length <= 3 -> words.any { it == stem || it == stem + "s" }
                    else -> words.any { it.startsWith(stem) }
                }
            }
        }?.second
    }

    /** 稳定、纯字符串映射，供图标显示和映射测试共用；中文与英文名称（不区分大小写）均可匹配。 */
    fun iconKeyFor(name: String, type: CategoryType): String {
        val normalized = name.trim()
        iconKeyByName[normalized]?.let { return it }
        iconKeywords.firstOrNull { (keywords, _) ->
            keywords.any { normalized.contains(it) }
        }?.second?.let { return it }
        englishIconKey(normalized)?.let { return it }
        return if (type == CategoryType.INCOME) "other_income" else "other"
    }

    /** 用户在图标库中选择的 [iconKey] 优先；否则按名称 / 关键词映射。 */
    fun iconFor(name: String, type: CategoryType, iconKey: String? = null): ImageVector =
        (CategoryIconLibrary.find(iconKey) ?: CategoryIconLibrary.find(iconKeyFor(name, type)))?.icon
            ?: Icons.Rounded.Inventory2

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

/**
 * 分类的十二种颜色，由 [CategoryColorSlots] 分配。前五种来自设计稿，其余七种由搜索得出：在正常视觉与
 * 红、绿色盲模拟下，与其他颜色的差别都尽量大。圆标、圆环和走势线都由同一个颜色得出。
 */
internal val CategoryPalette = listOf(
    Color(0xFFF47230), Color(0xFFD6457F), Color(0xFF3B8FE8), Color(0xFF00A88C), Color(0xFF8A5CE0),
    Color(0xFFEB96D7), Color(0xFF8E2698), Color(0xFFEAA950), Color(0xFF98374A), Color(0xFF0A5E14),
    Color(0xFF2251C6), Color(0xFF667900),
)

/** 图表里并在一起的“其他”专用，不分配给任何分类。 */
internal val OtherCategoryColor = Color(0xFF8E939C)

/** 圆标的底色与图标色。通知图标没有 Compose 主题可用，因此深浅色由调用方给出。 */
internal fun badgeTones(color: Color, dark: Boolean): Pair<Color, Color> =
    if (dark) {
        color.copy(alpha = 0.30f).compositeOver(Color(0xFF0E0F11)) to lerp(color, Color.White, 0.55f)
    } else {
        color.copy(alpha = 0.16f).compositeOver(Color.White) to lerp(Color.Black, color, 0.68f)
    }

internal fun categoryTones(visualKey: String, dark: Boolean, slots: Map<String, Int> = emptyMap()): Pair<Color, Color> =
    badgeTones(categoryBaseColor(visualKey, slots), dark)

private fun categoryBaseColor(visualKey: String, slots: Map<String, Int>): Color =
    CategoryPalette[slots[visualKey] ?: CategoryColorSlots.preferred(visualKey)]

/** 分类颜色：圆环、走势线直接使用；深色背景上过暗的几种提亮到看得清。 */
@Composable
@ReadOnlyComposable
fun categoryColor(visualKey: String): Color =
    categoryBaseColor(visualKey, LocalCategorySlots.current)
        .let { if (LocalLedgerDarkTheme.current) it.readableOn(MaterialTheme.colorScheme.background, 3.5f) else it }

/** 分类圆标图标色。 */
@Composable
fun categoryIconColor(visualKey: String): Color =
    badgeTones(categoryColor(visualKey), LocalLedgerDarkTheme.current).second

/** 账户类型图标：Material Rounded，统一用中性色。 */
object AccountVisuals {
    fun iconFor(type: AccountType): ImageVector = when (type) {
        AccountType.CASH -> Icons.Rounded.Payments
        AccountType.BANK -> Icons.Rounded.AccountBalance
        AccountType.ALIPAY -> Icons.Rounded.AccountBalanceWallet
        AccountType.WECHAT -> Icons.AutoMirrored.Rounded.Chat
        AccountType.CREDIT_CARD -> Icons.Rounded.CreditCard
        AccountType.SAVINGS -> Icons.Rounded.Savings
        AccountType.INVESTMENT -> Icons.AutoMirrored.Rounded.ShowChart
        AccountType.LOAN -> Icons.Rounded.RequestQuote
        AccountType.OTHER -> Icons.Rounded.MoreHoriz
    }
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
            modifier = Modifier.size((sizeDp * 0.53f).coerceAtLeast(16f).dp),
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
    val (background, tint) = badgeTones(categoryColor(visualKey), LocalLedgerDarkTheme.current)
    TonalIconBadge(
        icon = CategoryVisuals.iconFor(name, type, iconKey),
        background = background,
        tint = tint,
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
