package io.github.twc528491.betterledger.domain.sensing

import io.github.twc528491.betterledger.domain.model.TransactionType
import java.security.MessageDigest
import java.util.Locale

/**
 * 解析产出的标准化支付事件模型。
 *
 * 约定：
 * - [amount] 始终为正整数最小货币单位（两位小数基准，如 32.50 元 -> 3250L），绝不使用浮点算钱；
 * - 严禁在本模型及日志中保存或输出原始通知全文；
 * - 纯 Kotlin 数据结构，零 Android / Room 依赖。
 */
data class ParsedPaymentEvent(
    val amount: Long,
    val type: TransactionType,
    val currency: String = DEFAULT_CURRENCY,
    val channelKey: String,
    val targetChannelKey: String? = null,
    val cardLast4: String? = null,
    val rawMerchant: String? = null,
    val cleanedMerchant: String? = null,
    val patternKey: String? = null,
    val isRefund: Boolean = false,
    val occurredAt: Long,
    val notificationKey: String? = null,
    val postTime: Long,
    val dedupFingerprint: String,
    val sourceCategory: NotificationSourceCategory,
    val sourceDisplayName: String? = null,
    val bankName: String? = null,
    val categoryHint: String? = null,
    val ruleId: String = "default",
) {
    init {
        require(amount > 0L) { "ParsedPaymentEvent.amount must be positive: $amount" }
        require(currency.isNotBlank()) { "ParsedPaymentEvent.currency must not be blank" }
        require(channelKey.isNotBlank()) { "ParsedPaymentEvent.channelKey must not be blank" }
        require(dedupFingerprint.isNotBlank()) { "ParsedPaymentEvent.dedupFingerprint must not be blank" }
    }

    companion object {
        const val DEFAULT_CURRENCY = "CNY"

        const val CHANNEL_WECHAT_PAY = "wechat_pay"
        const val CHANNEL_WECHAT_LQT = "wechat_lqt"
        const val CHANNEL_ALIPAY = "alipay"
        const val CHANNEL_ALIPAY_YUEBAO = "alipay_yuebao"
        const val CHANNEL_UNIONPAY = "unionpay"
        const val CHANNEL_CREDIT_CARD = "credit_card"
        const val CHANNEL_BANK_SMS = "bank_sms"
        const val CHANNEL_BANK_APP = "bank_app"

        fun bankCardChannelKey(cardLast4: String): String = "bank_card_${cardLast4.trim()}"

        /**
         * 基于规范化语义字段生成稳定 SHA-256 指纹（不包含原始通知正文，防止泄露敏感文本）。
         */
        fun computeDedupFingerprint(
            sourceCategory: NotificationSourceCategory,
            channelKey: String,
            type: TransactionType,
            amount: Long,
            currency: String,
            patternKey: String?,
            cardLast4: String?,
            isRefund: Boolean,
        ): String {
            val payload = listOf(
                sourceCategory.name,
                channelKey.trim().lowercase(Locale.ROOT),
                type.name,
                amount.toString(),
                currency.trim().uppercase(Locale.ROOT),
                patternKey?.trim()?.lowercase(Locale.ROOT).orEmpty(),
                cardLast4?.trim().orEmpty(),
                isRefund.toString(),
            ).joinToString("|")
            val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
            return buildString(digest.size * 2) {
                for (b in digest) {
                    val v = b.toInt() and 0xFF
                    append(HEX_CHARS[v ushr 4])
                    append(HEX_CHARS[v and 0x0F])
                }
            }
        }

        private val HEX_CHARS = charArrayOf(
            '0', '1', '2', '3', '4', '5', '6', '7',
            '8', '9', 'a', 'b', 'c', 'd', 'e', 'f',
        )
    }
}

/**
 * 商户名称清洗与 `patternKey` 规范化工具。
 *
 * 去除常见平台/收单前缀（如「美团-」「财付通-」「支付宝-」）及门店/编号后缀（如「(静安寺店)」「#1234」），
 * 供解析器、匹配器与分类预测引擎共享同一套规范化口径。
 */
object MerchantNameNormalizer {

    private val PLATFORM_PREFIX_REGEX = Regex(
        """^(?:(?:【|\[|\()(?:美团外卖|美团点评|美团|饿了么|支付宝|微信支付|财付通|银联|云闪付|京东支付|京东|拼多多|抖音支付|抖音|快手|大众点评|拉卡拉|收钱吧|扫呗|富友|通联|快钱|网联|特约商户|特约)(?:】|\]|\))\s*|(?:美团外卖|美团点评|美团|饿了么|支付宝|微信支付|财付通|银联|云闪付|京东支付|京东|拼多多|抖音支付|抖音|快手|大众点评|拉卡拉|收钱吧|扫呗|富友|通联|快钱|网联|特约商户|特约)\s*[-—–·/:：]\s*)""",
        RegexOption.IGNORE_CASE,
    )

    private val TRAILING_PAREN_BRANCH_REGEX = Regex(
        """\s*\(([^()]{1,30})\)\s*$""",
    )

    private val BRANCH_INSIDE_PAREN_HINT_REGEX = Regex(
        """(?i)(?:店|分店|门店|营业部|餐厅|超市|广场|中心|大厦|地铁|站|路|街|区|市|省|支行|分公司|旗舰店|专卖店|自营店|官方店|外卖|商城|大厦|号|楼|层|store|branch|shop|mall|plaza|no\.?\s*\d+|#\d+|\d{2,})""",
    )

    private val TRAILING_SEPARATED_BRANCH_REGEX = Regex(
        """(?:\s+|[-—–·/]\s*)[^\s\-—–·/()]{1,16}(?:分店|门店|旗舰店|专卖店|营业部|直营店|加盟店|店)\s*$""",
    )

    private val TRAILING_STORE_CODE_REGEX = Regex(
        """(?i)(?:\s+|[-—–·/]\s*)(?:no\.?\s*\d{1,6}|#\s*\d{1,6}|\d{3,6}店?)\s*$""",
    )

    private val TRAILING_PUNCTUATION_REGEX = Regex("""[\s\-—–·/:：,，。；;!！]+$""")
    private val LEADING_PUNCTUATION_REGEX = Regex("""^[\s\-—–·/:：,，。；;]+""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val PATTERN_STRIP_REGEX = Regex("""[\s\-—–_·•.,/'"()（）\[\]【】]+""")

    /** 仅表示支付通道或交易动作而非实际商户的泛化词，清洗后置空以免污染商户记忆。 */
    private val GENERIC_NON_MERCHANT_KEYS: Set<String> = setOf(
        "微信支付",
        "微信转账",
        "支付宝转账",
        "微信",
        "财付通",
        "支付宝",
        "支付宝中国",
        "支付宝中国网络技术有限公司",
        "云闪付",
        "银联",
        "中国银联",
        "网联",
        "网联清算",
        "快捷支付",
        "网上支付",
        "在线支付",
        "移动支付",
        "扫码支付",
        "pos消费",
        "pos",
        "消费",
        "支出",
        "付款",
        "支付",
        "转账",
        "提现",
        "还款",
        "充值",
        "手机银行",
        "网上银行",
        "wechatpay",
        "alipay",
        "unionpay",
    )

    /**
     * 规范化原始商户文本为人类可读的干净商户名；若清洗后为空或仅为支付通道泛称则返回 null。
     */
    fun clean(raw: String?): String? {
        if (raw.isNullOrBlank()) return null

        var text = normalizeWidth(raw).trim()
        text = LEADING_PUNCTUATION_REGEX.replace(text, "")
        text = TRAILING_PUNCTUATION_REGEX.replace(text, "")
        if (text.isEmpty()) return null

        // 迭代剥离多层平台前缀（如 "财付通-美团-星巴克"）
        var changed = true
        var guard = 0
        while (changed && guard < 4) {
            guard++
            val next = PLATFORM_PREFIX_REGEX.replaceFirst(text, "").trim()
            if (next != text && next.length >= 2) {
                text = next
            } else {
                changed = false
            }
        }

        // 剥离括号内的门店/分店/编号后缀（保护主名至少保留 2 个字符）
        var parenGuard = 0
        while (parenGuard < 3) {
            parenGuard++
            val match = TRAILING_PAREN_BRANCH_REGEX.find(text) ?: break
            val inside = match.groupValues[1].trim()
            val candidate = text.substring(0, match.range.first).trim()
            if (candidate.length >= 2 && BRANCH_INSIDE_PAREN_HINT_REGEX.containsMatchIn(inside)) {
                text = candidate
            } else {
                break
            }
        }

        // 剥离以空格或横线分隔的门店后缀（如 "星巴克 静安寺店" -> "星巴克"，保留 "全家便利店"）
        TRAILING_SEPARATED_BRANCH_REGEX.find(text)?.let { match ->
            val candidate = text.substring(0, match.range.first).trim()
            if (candidate.length >= 2) {
                text = candidate
            }
        }

        // 剥离尾部门店编号（如 "Starbucks #1234"、"7-Eleven NO.082"）
        TRAILING_STORE_CODE_REGEX.find(text)?.let { match ->
            val candidate = text.substring(0, match.range.first).trim()
            if (candidate.length >= 2) {
                text = candidate
            }
        }

        text = WHITESPACE_REGEX.replace(text, " ").trim()
        text = TRAILING_PUNCTUATION_REGEX.replace(text, "")
        text = LEADING_PUNCTUATION_REGEX.replace(text, "")
        if (text.isEmpty()) return null

        val key = toPatternKeyInternal(text)
        if (key == null || key in GENERIC_NON_MERCHANT_KEYS) return null
        return text
    }

    /**
     * 生成用于 `merchant_alias.patternKey` 与去重匹配的稳定规范化键。
     */
    fun patternKey(rawOrCleaned: String?): String? {
        val cleaned = clean(rawOrCleaned) ?: return null
        return toPatternKeyInternal(cleaned)
    }

    /**
     * 对已有的规范商家名做简单键值归一化（与 MerchantRepository.nameKey 语义对齐）。
     */
    fun nameKey(name: String): String =
        WHITESPACE_REGEX.replace(normalizeWidth(name).trim(), " ").lowercase(Locale.ROOT)

    private fun toPatternKeyInternal(cleaned: String): String? {
        val stripped = PATTERN_STRIP_REGEX.replace(cleaned, "").lowercase(Locale.ROOT)
        return stripped.ifEmpty { null }
    }

    private fun normalizeWidth(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '\u3000' -> append(' ')
                '（' -> append('(')
                '）' -> append(')')
                '－' -> append('-')
                else -> append(ch)
            }
        }
    }
}
