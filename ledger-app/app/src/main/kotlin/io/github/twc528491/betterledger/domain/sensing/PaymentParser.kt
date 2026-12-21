package io.github.twc528491.betterledger.domain.sensing

import io.github.twc528491.betterledger.domain.calc.TransactionRules
import io.github.twc528491.betterledger.domain.model.TransactionType
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * 支付通知忽略原因（不含任何原始通知正文，可安全用于诊断与单测断言）。
 */
enum class ParseIgnoreReason {
    PREFILTER_REJECTED,
    FAILED_TRANSACTION_NOTICE,
    NO_MATCHING_RULE,
    INVALID_AMOUNT,
}

/**
 * 支付解析统一返回结果。
 */
sealed interface PaymentParseResult {
    data class Parsed(val event: ParsedPaymentEvent) : PaymentParseResult
    data class Ignored(
        val reason: ParseIgnoreReason,
        val prefilterReason: PrefilterRejectionReason? = null,
    ) : PaymentParseResult
}

/**
 * 可插拔支付通知解析规则接口。
 * 后续拿到真机导出样本后，可直接新增规则并按 [priority]（数值越小优先级越高）接入 [PaymentParser]。
 */
interface PaymentParseRule {
    val id: String
    val supportedCategories: Set<NotificationSourceCategory>
    val priority: Int get() = 100

    fun parse(signal: RawPaymentSignal, category: NotificationSourceCategory): ParsedPaymentEvent?
}

/**
 * 纯 Kotlin 可插拔支付通知解析引擎。
 *
 * 隐私与资金安全红线：
 * - 全模块零 Log 输出，严禁记录或持久化原始通知文本；
 * - 入口先复用 [SamplePrefilter] 排除非白名单、验证码、伪装微信支付聊天与非动账通知；
 * - 金额全程使用 [BigDecimal] 精确转换至最小货币单位 [Long]，严禁使用 `Double` 浮点算钱。
 */
class PaymentParser(
    rules: List<PaymentParseRule> = defaultRules(),
) {
    private val sortedRules: List<PaymentParseRule> = rules.sortedBy { it.priority }

    /**
     * 先按标题与正文解析。正文内容不足、或解析出付款但没有商户名时，再并入通知的其余文字试一次：
     * 补充结果只有在金额、方向、币种与渠道都和正文一致时才采用，不会改变已经识别出的付款。
     */
    fun parse(signal: RawPaymentSignal): PaymentParseResult {
        val main = parseBody(signal.copy(extraLines = emptyList()))
        if (signal.extraLines.isEmpty()) return main
        val needsMore = when (main) {
            is PaymentParseResult.Parsed -> main.event.rawMerchant == null
            is PaymentParseResult.Ignored -> SignalSupplement.canRescue(main.prefilterReason)
        }
        if (!needsMore) return main
        val retry = SignalSupplement.merge(signal)?.let(::parseBody) as? PaymentParseResult.Parsed ?: return main
        return when (main) {
            is PaymentParseResult.Ignored -> retry
            is PaymentParseResult.Parsed -> if (retry.event.isSamePayment(main.event)) retry else main
        }
    }

    private fun ParsedPaymentEvent.isSamePayment(other: ParsedPaymentEvent): Boolean =
        amount == other.amount && currency == other.currency && type == other.type &&
            isRefund == other.isRefund && channelKey == other.channelKey

    private fun parseBody(signal: RawPaymentSignal): PaymentParseResult {
        val prefilter = SamplePrefilter.evaluate(signal)
        if (!prefilter.accepted || prefilter.category == null) {
            return PaymentParseResult.Ignored(
                reason = ParseIgnoreReason.PREFILTER_REJECTED,
                prefilterReason = prefilter.rejectionReason,
            )
        }

        val fullText = signal.fullText()
        if (PaymentTextExtractor.isFailedTransactionNotice(fullText)) {
            return PaymentParseResult.Ignored(reason = ParseIgnoreReason.FAILED_TRANSACTION_NOTICE)
        }

        val category = prefilter.category
        var sawAmountError = false
        for (rule in sortedRules) {
            if (category !in rule.supportedCategories) continue
            val candidate = rule.parse(signal, category) ?: continue
            if (candidate.amount <= 0L || candidate.amount > TransactionRules.MAX_AMOUNT) {
                sawAmountError = true
                continue
            }
            return PaymentParseResult.Parsed(candidate)
        }

        return PaymentParseResult.Ignored(
            reason = if (sawAmountError) ParseIgnoreReason.INVALID_AMOUNT else ParseIgnoreReason.NO_MATCHING_RULE,
        )
    }

    fun parseOrNull(signal: RawPaymentSignal): ParsedPaymentEvent? =
        (parse(signal) as? PaymentParseResult.Parsed)?.event

    companion object {
        fun defaultRules(): List<PaymentParseRule> = listOf(
            WeChatPaymentRule(),
            AlipayPaymentRule(),
            UnionPayPaymentRule(),
            BankAndSmsPaymentRule(),
        )

        val Default: PaymentParser = PaymentParser()
    }
}

/**
 * 金额解析产出（严格最小货币单位 Long + ISO 币种代码）。
 */
internal data class ExtractedMoney(
    val amountMinor: Long,
    val currency: String,
)

internal data class ExtractedClassification(
    val type: TransactionType,
    val isRefund: Boolean,
)

internal data class BankMeta(
    val displayName: String,
    val code: String,
)

/**
 * 支付通知通用文本抽取器（金额、币种、交易方向/转账/退款、卡尾号、银行名与商户名）。
 * 纯正则与整数/BigDecimal 运算，无任何 Android 依赖与日志输出。
 */
internal object PaymentTextExtractor {

    private const val NUMBER_PATTERN = """(?:0|[1-9]\d{0,8}(?:,\d{3})*)(?:\.\d{1,2})?"""
    private const val CURRENCY_PREFIX_PATTERN =
        """(?:HK\$|US\$|NT\$|RMB|CNY|USD|HKD|EUR|JPY|GBP|TWD|人民币|港币|港元|美元|美金|欧元|日元|日圆|英镑|新台币|¥|￥|\$|€|£)"""
    private const val MINUS_SIGN = """[-－−]"""
    private const val CURRENCY_SUFFIX_PATTERN =
        """(?:元|RMB|CNY|USD|HKD|EUR|JPY|GBP|TWD|美元|美金|港元|港币|欧元|日元|日圆|英镑|新台币)"""

    private val EXTRA_FAILED_NOTICE_KEYWORDS: List<String> = listOf(
        "退款失败",
        "提现失败",
        "还款失败",
        "充值失败",
        "入账失败",
        "payment failed",
        "transaction failed",
        "declined",
    )

    private val BALANCE_CLAUSE_REGEX = Regex(
        """(?i)(?:当前|可用|账户|账面|活期|卡内|剩余|交易后)?(?:余额|可用额度|剩余额度|信用额度)\s*[:：为]?\s*(?:$CURRENCY_PREFIX_PATTERN)?\s*$NUMBER_PATTERN\s*(?:$CURRENCY_SUFFIX_PATTERN)?""",
    )

    private val DISCOUNT_PAREN_REGEX = Regex(
        """[（(][^）)]*(?:立减|优惠|满减|抵扣|红包|折扣|原价|手续费|积分)[^）)]*[）)]""",
    )

    private val LABELED_AMOUNT_REGEX = Regex(
        """(?i)(?:实付金额|实付|实际支付|付款金额|支付金额|收款金额|消费金额|交易金额|扣款金额|退款金额|提现金额|转账金额|还款金额|入账金额|到账金额|金额)\s*[:：]?\s*($CURRENCY_PREFIX_PATTERN)?\s*($NUMBER_PATTERN)\s*($CURRENCY_SUFFIX_PATTERN)?(?![\d.])""",
    )

    private val ACTION_AMOUNT_REGEX = Regex(
        """(?i)(?:已支付|付款|支付|消费|支出|扣款|扣费|刷卡|收款|收入|入账|到账|退款|退回|提现|转账|转入|转出|还款|充值|交易|paid|payment\s+(?:of|successful)|charged|spent|refunded|received|withdrew|transferred)\s*(?:成功|至[^0-9¥￥$€£，,。\n]{1,12})?\s*(?:\([^)]{1,20}\)|（[^）]{1,20}）)?\s*($CURRENCY_PREFIX_PATTERN)?\s*(?:$MINUS_SIGN)?\s*($NUMBER_PATTERN)\s*($CURRENCY_SUFFIX_PATTERN)?(?![\d.])""",
    )

    private val PREFIX_AMOUNT_REGEX = Regex(
        """(?i)($CURRENCY_PREFIX_PATTERN)\s*(?:$MINUS_SIGN)?\s*($NUMBER_PATTERN)\s*($CURRENCY_SUFFIX_PATTERN)?(?![\d.])""",
    )

    /**
     * 币种符号后紧跟负号的金额（农行短信「完成支付宝交易人民币-19.80」）：表示资金流出。
     */
    private val NEGATIVE_AMOUNT_REGEX = Regex(
        """(?i)(?:$CURRENCY_PREFIX_PATTERN)\s*$MINUS_SIGN\s*$NUMBER_PATTERN(?![\d.])""",
    )

    private val SUFFIX_AMOUNT_REGEX = Regex(
        """(?i)(?<![\d.])($NUMBER_PATTERN)\s*($CURRENCY_SUFFIX_PATTERN)(?![A-Za-z0-9旦宵素气宝老])""",
    )

    private val CANONICAL_DECIMAL_REGEX = Regex(
        """(?<![\d.,:/-])((?:0|[1-9]\d{0,8}(?:,\d{3})*)\.\d{2})(?![\d.,:/-])""",
    )

    private val REFUND_REGEX = Regex(
        """(?i)(?:退款|退货|原路退回|退回至|已退回|退费|\brefund(?:ed)?\b|\bchargeback\b)""",
    )

    private val NON_TRANSFER_TOPUP_REGEX = Regex(
        """(?:话费|流量|油卡|加油卡|会员|游戏|电费|水费|燃气|宽带|校园卡|公交卡|交通卡|点卡|视频|音乐|影视|Q币|q币|钻石|房卡)充值""",
    )

    private val WITHDRAWAL_REGEX = Regex(
        """(?i)(?:零钱提现|余额提现|提现到|提现至|提现到账|提现成功|提现申请|已提现|\bwithdraw(?:al|n)?\b|\bwithdrew\b)""",
    )

    private val WALLET_TOPUP_REGEX = Regex(
        """(?:零钱充值|充值零钱|充值到零钱|充值至零钱|银行卡充值|余额充值|充值到余额|充值至余额|充入零钱)""",
    )

    private val CREDIT_CARD_REPAY_REGEX = Regex(
        """(?:信用卡[^，,。；;\n]{0,16}(?:已收到还款|收到还款|自动还款|账单还款|还款)|还信用卡|账单还款|归还信用卡|还清信用卡|偿还信用卡|自动还款成功)""",
    )

    private val WEALTH_TRANSFER_REGEX = Regex(
        """(?:(?:零钱通|余额宝|余利宝|朝朝宝|活期宝|理财通)(?:自动)?(?:转入|转出|快速转出|普通转出|申购|赎回)|(?:转入|转出|存入|取出)(?:到|至)?(?:零钱通|余额宝|余利宝|朝朝宝|活期宝|理财通))""",
    )

    private val SELF_OR_CARD_TRANSFER_REGEX = Regex(
        """(?:本人账户转账|同名转账|卡内互转|自转|储蓄卡向尾号\d{4}|借记卡向尾号\d{4}|向尾号\d{4}(?:银行卡|储蓄卡|借记卡|信用卡)(?:转账|还款)|转账(?:到|至)(?:尾号\d{4}|银行卡|储蓄卡|本人))""",
    )

    private val COUNTERPARTY_LABEL_STRIP_REGEX = Regex(
        """(?:收款方|收款商户|收款人|收款单位|收款账号|收款账户)""",
    )

    private val BRAND_STRIP_REGEX = Regex(
        """(?i)(?:支付宝|微信支付|微信收款助手|云闪付|alipay|wechat\s*pay)""",
    )

    private val INCOME_KEYWORD_REGEX = Regex(
        """(?i)(?:收款|收到|收入|入账|到账|存入|转存|贷记|代发工资|工资|薪资|奖金|报销|结息|分红|红包到账|\breceived\b|\bcredited\b|\bdeposit(?:ed)?\b|\bsalary\b)""",
    )

    private val EXPENSE_KEYWORD_REGEX = Regex(
        """(?i)(?:已支付|付款|支付|消费|支出|扣款|扣费|刷卡|扫码付|代扣|买单|实付|支取|借记|缴费|结账|\bpaid\b|\bpayment\b|\bcharged\b|\bpurchase\b|\bspent\b|\bdebited\b)""",
    )

    private val CARD_LAST4_PATTERNS: List<Regex> = listOf(
        Regex("""尾号(?:为|是)?\s*[:：]?\s*(\d{4})(?!\d)"""),
        Regex("""\*{2,}(\d{4})(?!\d)"""),
        Regex("""(?:卡号|储蓄卡|借记卡|信用卡|银行卡|一卡通|账户|账号)\s*[（(]?(\d{4})[）)]?(?!\d)"""),
        Regex("""(?:招商银行|工商银行|建设银行|中国银行|农业银行|交通银行|邮储银行|中信银行|光大银行|兴业银行|平安银行|浦发银行|民生银行|广发银行|华夏银行|上海银行|北京银行|宁波银行|江苏银行|招行|工行|建行|中行|农行|交行)[（(](\d{4})[）)]"""),
    )

    private val LABELED_MERCHANT_REGEX = Regex(
        // 裸「商户 / 商家」只在前面不是汉字或字母数字时当作标签，避免把「美团平台商户有一笔…」「某商户B】…」中的名称尾巴当标签。
        """(?:收款方|收款商户|交易商户|消费商户|特约商户|商户名称|(?<![\u4e00-\u9fa5A-Za-z0-9])(?:商户|商家)|对方商户|交易对方|商品说明|付款给)\s*[:：]?\s*([^\n，,。；;]+)""",
    )

    /** 「您在财付通-美团平台商户有一笔42.10人民币的消费」「你在某某公司有一笔2.98元的免密支付」。 */
    private val INLINE_HAVE_ONE_MERCHANT_REGEX = Regex(
        """(?:在|于)\s*([^\n，,。；;¥￥$€£\d【】]{2,40}?)\s*有一笔""",
    )

    /** 「在【支付宝-支付宝-消费-某商户B】发生快捷支付扣款」：方括号内以 - 分段，剔除支付通道泛称后剩余部分才是商户。 */
    private val BRACKET_MERCHANT_REGEX = Regex("""(?:在|于)\s*【([^】]{2,60})】""")
    private val BRACKET_SEGMENT_SPLIT_REGEX = Regex("""[-—–]""")

    private val INLINE_TO_MERCHANT_REGEX = Regex(
        """(?:您已向|您向|向)\s*([^\n，,。；;¥￥$€£元\d]{2,32}?)\s*(?:成功)?(?:扫码付款|快捷支付|付款|支付|消费)""",
    )

    private val INLINE_AT_MERCHANT_REGEX = Regex(
        """(?:在|于)\s*([^\n，,。；;¥￥$€£元\d]{2,32}?)\s*(?:成功)?(?:刷卡消费|刷卡|消费|付款|支付|下单|购买)""",
    )

    private val PAREN_MERCHANT_AFTER_ACTION_REGEX = Regex(
        """(?:消费|支出|扣款|付款)\s*[（(]([^()（）]{2,28})[）)]""",
    )

    private val ENGLISH_MERCHANT_REGEX = Regex(
        """(?i)\b(?:at|to|from)\s+([A-Za-z0-9][A-Za-z0-9\s&'._-]{1,32}?)(?=\s*(?:for\b|on\b|with\b|[.,;\n]|$))""",
    )

    private val MERCHANT_TAIL_CUT_REGEX = Regex(
        """(?i)(?:可用余额|当前余额|余额|付款金额|支付金额|消费金额|交易金额|金额|订单号|流水号|支付成功|付款成功|消费成功|交易成功|已支付|人民币|RMB|CNY|USD|HKD|EUR|JPY|¥|￥|\$|€|£).*$""",
    )

    private val ENGLISH_MERCHANT_STOPWORDS: Set<String> = setOf(
        "your", "my", "the", "a", "an", "card", "account", "bank", "wallet", "balance", "wechat", "alipay",
    )

    private val SMS_BRACKET_BANK_REGEX = Regex("""【([^】]{2,14})】""")

    private val BANK_SHORTCODE_MAP: Map<String, BankMeta> = mapOf(
        "95555" to BankMeta("招商银行", "cmb"),
        "95588" to BankMeta("工商银行", "icbc"),
        "95533" to BankMeta("建设银行", "ccb"),
        "95566" to BankMeta("中国银行", "boc"),
        "95599" to BankMeta("农业银行", "abc"),
        "95559" to BankMeta("交通银行", "comm"),
        "95580" to BankMeta("邮储银行", "psbc"),
        "95558" to BankMeta("中信银行", "citic"),
        "95595" to BankMeta("光大银行", "ceb"),
        "95561" to BankMeta("兴业银行", "cib"),
        "95511" to BankMeta("平安银行", "pingan"),
        "95528" to BankMeta("浦发银行", "spdb"),
        "95568" to BankMeta("民生银行", "cmbc"),
        "95508" to BankMeta("广发银行", "cgb"),
        "95577" to BankMeta("华夏银行", "hxb"),
        "95594" to BankMeta("上海银行", "bosc"),
        "95526" to BankMeta("北京银行", "bob"),
        "95574" to BankMeta("宁波银行", "nbbank"),
        "95319" to BankMeta("江苏银行", "jsbc"),
    )

    private val BANK_NAME_KEYWORDS: List<Pair<String, BankMeta>> = listOf(
        "招商银行" to BankMeta("招商银行", "cmb"),
        "掌上生活" to BankMeta("招商银行", "cmb"),
        "招行" to BankMeta("招商银行", "cmb"),
        "工商银行" to BankMeta("工商银行", "icbc"),
        "工行" to BankMeta("工商银行", "icbc"),
        "建设银行" to BankMeta("建设银行", "ccb"),
        "建行" to BankMeta("建设银行", "ccb"),
        "中国银行" to BankMeta("中国银行", "boc"),
        "中行" to BankMeta("中国银行", "boc"),
        "农业银行" to BankMeta("农业银行", "abc"),
        "农行" to BankMeta("农业银行", "abc"),
        "交通银行" to BankMeta("交通银行", "comm"),
        "交行" to BankMeta("交通银行", "comm"),
        "邮储银行" to BankMeta("邮储银行", "psbc"),
        "邮政储蓄" to BankMeta("邮储银行", "psbc"),
        "中信银行" to BankMeta("中信银行", "citic"),
        "光大银行" to BankMeta("光大银行", "ceb"),
        "兴业银行" to BankMeta("兴业银行", "cib"),
        "平安银行" to BankMeta("平安银行", "pingan"),
        "平安口袋" to BankMeta("平安银行", "pingan"),
        "浦发银行" to BankMeta("浦发银行", "spdb"),
        "民生银行" to BankMeta("民生银行", "cmbc"),
        "广发银行" to BankMeta("广发银行", "cgb"),
        "发现精彩" to BankMeta("广发银行", "cgb"),
        "华夏银行" to BankMeta("华夏银行", "hxb"),
        "上海银行" to BankMeta("上海银行", "bosc"),
        "北京银行" to BankMeta("北京银行", "bob"),
        "宁波银行" to BankMeta("宁波银行", "nbbank"),
        "江苏银行" to BankMeta("江苏银行", "jsbc"),
        "微众银行" to BankMeta("微众银行", "webank"),
        "网商银行" to BankMeta("网商银行", "mybank"),
    )

    fun isFailedTransactionNotice(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        return EXTRA_FAILED_NOTICE_KEYWORDS.any { lower.contains(it) }
    }

    /**
     * 从通知文本中提取主交易金额与币种（先剔除余额、可用额度与立减优惠括号，严格使用 BigDecimal -> Long）。
     */
    fun extractMoney(text: String): ExtractedMoney? {
        val cleaned = stripNonTransactionAmounts(text)

        LABELED_AMOUNT_REGEX.find(cleaned)?.let { match ->
            buildMoney(
                prefix = match.groupValues[1],
                number = match.groupValues[2],
                suffix = match.groupValues[3],
                contextText = cleaned,
            )?.let { return it }
        }

        ACTION_AMOUNT_REGEX.find(cleaned)?.let { match ->
            val prefix = match.groupValues[1]
            val number = match.groupValues[2]
            val suffix = match.groupValues[3]
            // 避免把无币种的日期/单数字（如「付款1次」）误当金额：无币种前后缀时要求是标准两位小数
            if (prefix.isNotEmpty() || suffix.isNotEmpty() || number.matches(Regex(""".+\.\d{2}"""))) {
                buildMoney(prefix, number, suffix, cleaned)?.let { return it }
            }
        }

        PREFIX_AMOUNT_REGEX.find(cleaned)?.let { match ->
            buildMoney(
                prefix = match.groupValues[1],
                number = match.groupValues[2],
                suffix = match.groupValues[3],
                contextText = cleaned,
            )?.let { return it }
        }

        SUFFIX_AMOUNT_REGEX.find(cleaned)?.let { match ->
            buildMoney(
                prefix = "",
                number = match.groupValues[1],
                suffix = match.groupValues[2],
                contextText = cleaned,
            )?.let { return it }
        }

        CANONICAL_DECIMAL_REGEX.find(cleaned)?.let { match ->
            buildMoney(
                prefix = "",
                number = match.groupValues[1],
                suffix = "",
                contextText = cleaned,
            )?.let { return it }
        }

        return null
    }

    /** 文本中出现的全部金额（先剔除余额、额度与优惠），用于判断两段文字说的是不是同一笔付款。 */
    fun allAmounts(text: String): Set<Long> {
        val cleaned = stripNonTransactionAmounts(text)
        val numbers = PREFIX_AMOUNT_REGEX.findAll(cleaned).map { it.groupValues[2] } +
            SUFFIX_AMOUNT_REGEX.findAll(cleaned).map { it.groupValues[1] } +
            CANONICAL_DECIMAL_REGEX.findAll(cleaned).map { it.groupValues[1] }
        return numbers.mapNotNull(::parseMinorExact).toSet()
    }

    /**
     * 精确解析十进制金额字符串为最小货币单位 Long（两位小数），禁止 Double 浮点运算。
     */
    fun parseMinorExact(rawNumber: String): Long? {
        val normalized = rawNumber.trim().replace(",", "")
        if (!normalized.matches(Regex("""(?:0|[1-9]\d{0,8})(?:\.\d{1,2})?"""))) return null
        return try {
            val minor = BigDecimal(normalized)
                .setScale(2, RoundingMode.HALF_UP)
                .movePointRight(2)
                .longValueExact()
            minor.takeIf { it > 0L && it <= TransactionRules.MAX_AMOUNT }
        } catch (_: ArithmeticException) {
            null
        } catch (_: NumberFormatException) {
            null
        }
    }

    fun classifyTransaction(
        signal: RawPaymentSignal,
        category: NotificationSourceCategory,
    ): ExtractedClassification {
        val fullText = signal.fullText()

        // 1. 退款优先识别：标记 isRefund = true，方向为 INCOME（对应内置「退款/Refunds」收入分类，避免误当支出）
        if (REFUND_REGEX.containsMatchIn(fullText)) {
            return ExtractedClassification(type = TransactionType.INCOME, isRefund = true)
        }

        // 2. 转账场景识别（提现 / 零钱充值 / 信用卡还款 / 零钱通与余额宝转入转出 / 卡间互转）
        if (isTransferNotice(fullText)) {
            return ExtractedClassification(type = TransactionType.TRANSFER, isRefund = false)
        }

        // 3a. 币种后带负号（「人民币-19.80」）是银行短信常见的资金流出写法
        if (NEGATIVE_AMOUNT_REGEX.containsMatchIn(fullText)) {
            return ExtractedClassification(type = TransactionType.EXPENSE, isRefund = false)
        }

        // 3b. 微信收款助手 / 收款商业版专属收入信号
        val titleTrimmed = signal.title?.trim().orEmpty()
        if (category == NotificationSourceCategory.WECHAT &&
            (titleTrimmed == "微信收款助手" || titleTrimmed == "微信收款商业版")
        ) {
            return ExtractedClassification(type = TransactionType.INCOME, isRefund = false)
        }

        // 4. 常规收支方向判定（剔除「收款方/收款商户」与应用品牌名干扰）
        val cleanedForDirection = BRAND_STRIP_REGEX.replace(
            COUNTERPARTY_LABEL_STRIP_REGEX.replace(fullText, " "),
            " ",
        )
        val hasIncome = INCOME_KEYWORD_REGEX.containsMatchIn(cleanedForDirection)
        val hasExpense = EXPENSE_KEYWORD_REGEX.containsMatchIn(cleanedForDirection)

        val type = when {
            hasIncome && !hasExpense -> TransactionType.INCOME
            hasExpense && !hasIncome -> TransactionType.EXPENSE
            hasIncome && hasExpense -> {
                // 同时出现时（如「付款成功，已到账」vs「收款到账，交易金额」），按显式词优先级判断
                if (Regex("""(?:付款|消费|支出|扣款|扣费|刷卡|实付|代扣)""").containsMatchIn(cleanedForDirection)) {
                    TransactionType.EXPENSE
                } else {
                    TransactionType.INCOME
                }
            }
            else -> TransactionType.EXPENSE
        }
        return ExtractedClassification(type = type, isRefund = false)
    }

    fun isTransferNotice(text: String): Boolean {
        if (WITHDRAWAL_REGEX.containsMatchIn(text)) return true
        if (CREDIT_CARD_REPAY_REGEX.containsMatchIn(text)) return true
        if (WEALTH_TRANSFER_REGEX.containsMatchIn(text)) return true
        if (SELF_OR_CARD_TRANSFER_REGEX.containsMatchIn(text)) return true
        if (WALLET_TOPUP_REGEX.containsMatchIn(text) && !NON_TRANSFER_TOPUP_REGEX.containsMatchIn(text)) {
            return true
        }
        return false
    }

    /**
     * 提取文本中按出现顺序排列的所有银行卡尾号（4 位数字，去重保序）。
     */
    fun extractCardLast4List(text: String): List<String> {
        val found = mutableListOf<Pair<Int, String>>()
        for (regex in CARD_LAST4_PATTERNS) {
            regex.findAll(text).forEach { match ->
                val digits = match.groupValues[1]
                if (digits.length == 4) {
                    found += match.range.first to digits
                }
            }
        }
        return found
            .sortedBy { it.first }
            .map { it.second }
            .distinct()
    }

    fun detectBankMeta(signal: RawPaymentSignal): BankMeta? {
        // 先检查白名单银行 App
        NotificationWhitelist.findEntry(signal.packageName)?.takeIf {
            it.category == NotificationSourceCategory.BANK
        }?.let { entry ->
            BANK_NAME_KEYWORDS.firstOrNull { entry.displayName.contains(it.first) }?.let { return it.second }
            return BankMeta(entry.displayName, "bank_app")
        }

        val fullText = signal.fullText()
        // 短信客服短号匹配（如 95555 -> 招商银行）
        val titleDigits = signal.title?.filter { it.isDigit() }.orEmpty()
        BANK_SHORTCODE_MAP[titleDigits]?.let { return it }

        // 短信签名【XX银行】
        SMS_BRACKET_BANK_REGEX.findAll(fullText).forEach { match ->
            val tag = match.groupValues[1].trim()
            BANK_NAME_KEYWORDS.firstOrNull { tag.contains(it.first) }?.let { return it.second }
            if (tag.contains("银行")) {
                return BankMeta(tag, "bank")
            }
        }

        // 正文银行名兜底
        BANK_NAME_KEYWORDS.firstOrNull { fullText.contains(it.first) }?.let { return it.second }
        return null
    }

    /**
     * 提取原始商户文本，并同步给出清洗后的商户名与 `patternKey`。
     * 对于纯支付渠道泛称（如银行短信里的 `支出(微信支付)`），返回 null 以便跨源合并补全真实商户名。
     */
    fun extractMerchant(
        text: String,
        type: TransactionType,
    ): Triple<String?, String?, String?> {
        if (type == TransactionType.TRANSFER) {
            return Triple(null, null, null)
        }

        // 方括号包裹的交易描述是权威来源：只剩支付通道泛称时直接视为无商户，不再回退到其他宽松规则。
        BRACKET_MERCHANT_REGEX.find(text)?.let { match ->
            val merchantPart = match.groupValues[1]
                .split(BRACKET_SEGMENT_SPLIT_REGEX)
                .map { it.trim() }
                .filter { it.isNotEmpty() && MerchantNameNormalizer.clean(it) != null }
                .joinToString("-")
            if (merchantPart.isEmpty()) return Triple(null, null, null)
            val cleaned = MerchantNameNormalizer.clean(merchantPart) ?: return Triple(null, null, null)
            val key = MerchantNameNormalizer.patternKey(cleaned) ?: return Triple(null, null, null)
            return Triple(merchantPart, cleaned, key)
        }

        val candidates = buildList {
            LABELED_MERCHANT_REGEX.find(text)?.let { add(it.groupValues[1]) }
            INLINE_TO_MERCHANT_REGEX.find(text)?.let { add(it.groupValues[1]) }
            INLINE_AT_MERCHANT_REGEX.find(text)?.let { add(it.groupValues[1]) }
            INLINE_HAVE_ONE_MERCHANT_REGEX.find(text)?.let { add(it.groupValues[1]) }
            PAREN_MERCHANT_AFTER_ACTION_REGEX.find(text)?.let { add(it.groupValues[1]) }
            ENGLISH_MERCHANT_REGEX.find(text)?.let { match ->
                val raw = match.groupValues[1].trim()
                val firstWord = raw.substringBefore(' ').lowercase(Locale.ROOT)
                if (firstWord !in ENGLISH_MERCHANT_STOPWORDS) {
                    add(raw)
                }
            }
        }

        for (candidate in candidates) {
            if (candidate.contains('【') || candidate.contains('】')) continue
            var trimmedRaw = MERCHANT_TAIL_CUT_REGEX.replace(candidate, "").trim()
                .trimEnd('，', ',', '。', '；', ';', '：', ':')
                .trim()
            if ((trimmedRaw.endsWith(')') || trimmedRaw.endsWith('）')) &&
                !trimmedRaw.contains('(') && !trimmedRaw.contains('（')
            ) {
                trimmedRaw = trimmedRaw.trimEnd(')', '）').trim()
            }
            if ((trimmedRaw.startsWith('(') || trimmedRaw.startsWith('（')) &&
                !trimmedRaw.contains(')') && !trimmedRaw.contains('）')
            ) {
                trimmedRaw = trimmedRaw.trimStart('(', '（').trim()
            }
            if (trimmedRaw.length < 2) continue
            val cleaned = MerchantNameNormalizer.clean(trimmedRaw) ?: continue
            val key = MerchantNameNormalizer.patternKey(cleaned) ?: continue
            return Triple(trimmedRaw, cleaned, key)
        }
        return Triple(null, null, null)
    }

    private fun stripNonTransactionAmounts(text: String): String {
        var result = BALANCE_CLAUSE_REGEX.replace(text, " ")
        result = DISCOUNT_PAREN_REGEX.replace(result, " ")
        return result
    }

    private fun buildMoney(
        prefix: String,
        number: String,
        suffix: String,
        contextText: String,
    ): ExtractedMoney? {
        val minor = parseMinorExact(number) ?: return null
        val currency = resolveCurrency(prefix, suffix, contextText)
        return ExtractedMoney(amountMinor = minor, currency = currency)
    }

    private fun resolveCurrency(
        prefix: String,
        suffix: String,
        contextText: String,
    ): String {
        parseCurrencyToken(prefix)?.let { return it }
        parseCurrencyToken(suffix)?.let { return it }

        // 若紧邻金额处只有裸数字，回退检查正文是否显式指定了外币代码
        val upper = contextText.uppercase(Locale.ROOT)
        return when {
            Regex("""\bHKD\b|HK\$|港币|港元""").containsMatchIn(upper) -> "HKD"
            Regex("""\bUSD\b|US\$|美元|美金""").containsMatchIn(upper) -> "USD"
            Regex("""\bEUR\b|€|欧元""").containsMatchIn(upper) -> "EUR"
            Regex("""\bJPY\b|日元|日圆""").containsMatchIn(upper) -> "JPY"
            Regex("""\bGBP\b|£|英镑""").containsMatchIn(upper) -> "GBP"
            Regex("""\bTWD\b|NT\$|新台币""").containsMatchIn(upper) -> "TWD"
            else -> ParsedPaymentEvent.DEFAULT_CURRENCY
        }
    }

    private fun parseCurrencyToken(token: String): String? {
        val normalized = token.trim().uppercase(Locale.ROOT)
        if (normalized.isEmpty()) return null
        return when (normalized) {
            "HK$", "HKD", "港币", "港元" -> "HKD"
            "US$", "USD", "$", "美元", "美金" -> "USD"
            "EUR", "€", "欧元" -> "EUR"
            "JPY", "日元", "日圆" -> "JPY"
            "GBP", "£", "英镑" -> "GBP"
            "NT$", "TWD", "新台币" -> "TWD"
            "¥", "￥", "RMB", "CNY", "人民币", "元" -> "CNY"
            else -> null
        }
    }

    fun isWithdrawal(text: String): Boolean = WITHDRAWAL_REGEX.containsMatchIn(text)
    fun isWalletTopUp(text: String): Boolean =
        WALLET_TOPUP_REGEX.containsMatchIn(text) && !NON_TRANSFER_TOPUP_REGEX.containsMatchIn(text)
    fun isCreditCardRepayment(text: String): Boolean = CREDIT_CARD_REPAY_REGEX.containsMatchIn(text)

    /**
     * 提取脱敏安全的标准分类提示词（仅限预定义枚举值，绝不包含原始通知文本），
     * 用于无商户名的动账短信（如「工资入账」「结息」「报销入账」等）辅助一级分类预测。
     */
    fun extractCategoryHint(text: String, type: TransactionType, isRefund: Boolean): String? {
        if (type == TransactionType.TRANSFER) return null
        if (isRefund) return "refund"
        val lower = text.lowercase(Locale.ROOT)
        return when (type) {
            TransactionType.INCOME -> when {
                Regex("""代发工资|工资|薪资|发薪|月薪|\bsalary\b|\bpayroll\b""").containsMatchIn(lower) -> "salary"
                Regex("""奖金|年终奖|绩效|\bbonus\b""").containsMatchIn(lower) -> "bonus"
                Regex("""报销|\breimburs""").containsMatchIn(lower) -> "reimbursement"
                Regex("""分红|股息|\bdividend\b""").containsMatchIn(lower) -> "dividend"
                Regex("""结息|利息|\binterest\b""").containsMatchIn(lower) -> "interest"
                else -> null
            }
            TransactionType.EXPENSE -> when {
                Regex("""话费充值|流量充值|宽带缴费|通讯费""").containsMatchIn(lower) -> "telecom"
                Regex("""电费|水费|燃气费|煤气费|物业费""").containsMatchIn(lower) -> "utilities"
                else -> null
            }
            TransactionType.TRANSFER -> null
        }
    }
}

/**
 * 微信支付 / 微信收款助手 / 微信服务通知 解析规则。
 */
class WeChatPaymentRule : PaymentParseRule {
    override val id: String = "wechat_default"
    override val supportedCategories: Set<NotificationSourceCategory> = setOf(NotificationSourceCategory.WECHAT)
    override val priority: Int = 100

    override fun parse(
        signal: RawPaymentSignal,
        category: NotificationSourceCategory,
    ): ParsedPaymentEvent? {
        val body = signal.combinedBody().ifBlank { signal.fullText() }
        val fullText = signal.fullText()
        val money = PaymentTextExtractor.extractMoney(body) ?: PaymentTextExtractor.extractMoney(fullText) ?: return null
        val classification = PaymentTextExtractor.classifyTransaction(signal, category)
        val cards = PaymentTextExtractor.extractCardLast4List(fullText)
        val cardLast4 = cards.firstOrNull()

        val (channelKey, targetChannelKey) = resolveChannels(fullText, classification.type, cardLast4)
        val (rawMerchant, cleanedMerchant, patternKey) = PaymentTextExtractor.extractMerchant(body, classification.type)

        val fingerprint = ParsedPaymentEvent.computeDedupFingerprint(
            sourceCategory = category,
            channelKey = channelKey,
            type = classification.type,
            amount = money.amountMinor,
            currency = money.currency,
            patternKey = patternKey,
            cardLast4 = cardLast4,
            isRefund = classification.isRefund,
        )

        return ParsedPaymentEvent(
            amount = money.amountMinor,
            type = classification.type,
            currency = money.currency,
            channelKey = channelKey,
            targetChannelKey = targetChannelKey,
            cardLast4 = cardLast4,
            rawMerchant = rawMerchant,
            cleanedMerchant = cleanedMerchant,
            patternKey = patternKey,
            isRefund = classification.isRefund,
            occurredAt = signal.postTime,
            notificationKey = signal.notificationKey,
            postTime = signal.postTime,
            dedupFingerprint = fingerprint,
            sourceCategory = category,
            sourceDisplayName = "微信支付",
            categoryHint = PaymentTextExtractor.extractCategoryHint(fullText, classification.type, classification.isRefund),
            ruleId = id,
        )
    }

    private fun resolveChannels(
        fullText: String,
        type: TransactionType,
        cardLast4: String?,
    ): Pair<String, String?> {
        if (type != TransactionType.TRANSFER) {
            return ParsedPaymentEvent.CHANNEL_WECHAT_PAY to null
        }
        return when {
            fullText.contains("零钱通") && (fullText.contains("转入") || fullText.contains("存入")) ->
                ParsedPaymentEvent.CHANNEL_WECHAT_PAY to ParsedPaymentEvent.CHANNEL_WECHAT_LQT

            fullText.contains("零钱通") && (fullText.contains("转出") || fullText.contains("取出")) ->
                ParsedPaymentEvent.CHANNEL_WECHAT_LQT to
                    (cardLast4?.let { ParsedPaymentEvent.bankCardChannelKey(it) } ?: ParsedPaymentEvent.CHANNEL_WECHAT_PAY)

            PaymentTextExtractor.isWithdrawal(fullText) ->
                ParsedPaymentEvent.CHANNEL_WECHAT_PAY to cardLast4?.let { ParsedPaymentEvent.bankCardChannelKey(it) }

            PaymentTextExtractor.isWalletTopUp(fullText) ->
                if (cardLast4 != null) {
                    ParsedPaymentEvent.bankCardChannelKey(cardLast4) to ParsedPaymentEvent.CHANNEL_WECHAT_PAY
                } else {
                    ParsedPaymentEvent.CHANNEL_WECHAT_PAY to null
                }

            PaymentTextExtractor.isCreditCardRepayment(fullText) ->
                ParsedPaymentEvent.CHANNEL_WECHAT_PAY to
                    (cardLast4?.let { ParsedPaymentEvent.bankCardChannelKey(it) } ?: ParsedPaymentEvent.CHANNEL_CREDIT_CARD)

            else ->
                ParsedPaymentEvent.CHANNEL_WECHAT_PAY to cardLast4?.let { ParsedPaymentEvent.bankCardChannelKey(it) }
        }
    }
}

/**
 * 支付宝动账、余额宝转入转出、提现与退款解析规则。
 */
class AlipayPaymentRule : PaymentParseRule {
    override val id: String = "alipay_default"
    override val supportedCategories: Set<NotificationSourceCategory> = setOf(NotificationSourceCategory.ALIPAY)
    override val priority: Int = 100

    override fun parse(
        signal: RawPaymentSignal,
        category: NotificationSourceCategory,
    ): ParsedPaymentEvent? {
        val fullText = signal.fullText()
        val money = PaymentTextExtractor.extractMoney(fullText) ?: return null
        val classification = PaymentTextExtractor.classifyTransaction(signal, category)
        val cards = PaymentTextExtractor.extractCardLast4List(fullText)
        val cardLast4 = cards.firstOrNull()

        val (channelKey, targetChannelKey) = resolveChannels(fullText, classification.type, cardLast4)
        val (rawMerchant, cleanedMerchant, patternKey) = PaymentTextExtractor.extractMerchant(fullText, classification.type)

        val fingerprint = ParsedPaymentEvent.computeDedupFingerprint(
            sourceCategory = category,
            channelKey = channelKey,
            type = classification.type,
            amount = money.amountMinor,
            currency = money.currency,
            patternKey = patternKey,
            cardLast4 = cardLast4,
            isRefund = classification.isRefund,
        )

        return ParsedPaymentEvent(
            amount = money.amountMinor,
            type = classification.type,
            currency = money.currency,
            channelKey = channelKey,
            targetChannelKey = targetChannelKey,
            cardLast4 = cardLast4,
            rawMerchant = rawMerchant,
            cleanedMerchant = cleanedMerchant,
            patternKey = patternKey,
            isRefund = classification.isRefund,
            occurredAt = signal.postTime,
            notificationKey = signal.notificationKey,
            postTime = signal.postTime,
            dedupFingerprint = fingerprint,
            sourceCategory = category,
            sourceDisplayName = "支付宝",
            categoryHint = PaymentTextExtractor.extractCategoryHint(fullText, classification.type, classification.isRefund),
            ruleId = id,
        )
    }

    private fun resolveChannels(
        fullText: String,
        type: TransactionType,
        cardLast4: String?,
    ): Pair<String, String?> {
        if (type != TransactionType.TRANSFER) {
            return ParsedPaymentEvent.CHANNEL_ALIPAY to null
        }
        return when {
            (fullText.contains("余额宝") || fullText.contains("余利宝")) &&
                (fullText.contains("转入") || fullText.contains("存入")) ->
                ParsedPaymentEvent.CHANNEL_ALIPAY to ParsedPaymentEvent.CHANNEL_ALIPAY_YUEBAO

            (fullText.contains("余额宝") || fullText.contains("余利宝")) &&
                (fullText.contains("转出") || fullText.contains("取出")) ->
                ParsedPaymentEvent.CHANNEL_ALIPAY_YUEBAO to
                    (cardLast4?.let { ParsedPaymentEvent.bankCardChannelKey(it) } ?: ParsedPaymentEvent.CHANNEL_ALIPAY)

            PaymentTextExtractor.isWithdrawal(fullText) ->
                ParsedPaymentEvent.CHANNEL_ALIPAY to cardLast4?.let { ParsedPaymentEvent.bankCardChannelKey(it) }

            PaymentTextExtractor.isWalletTopUp(fullText) ->
                if (cardLast4 != null) {
                    ParsedPaymentEvent.bankCardChannelKey(cardLast4) to ParsedPaymentEvent.CHANNEL_ALIPAY
                } else {
                    ParsedPaymentEvent.CHANNEL_ALIPAY to null
                }

            PaymentTextExtractor.isCreditCardRepayment(fullText) ->
                ParsedPaymentEvent.CHANNEL_ALIPAY to
                    (cardLast4?.let { ParsedPaymentEvent.bankCardChannelKey(it) } ?: ParsedPaymentEvent.CHANNEL_CREDIT_CARD)

            else ->
                ParsedPaymentEvent.CHANNEL_ALIPAY to cardLast4?.let { ParsedPaymentEvent.bankCardChannelKey(it) }
        }
    }
}

/**
 * 云闪付动账通知解析规则。
 */
class UnionPayPaymentRule : PaymentParseRule {
    override val id: String = "unionpay_default"
    override val supportedCategories: Set<NotificationSourceCategory> = setOf(NotificationSourceCategory.UNIONPAY)
    override val priority: Int = 100

    override fun parse(
        signal: RawPaymentSignal,
        category: NotificationSourceCategory,
    ): ParsedPaymentEvent? {
        val fullText = signal.fullText()
        val money = PaymentTextExtractor.extractMoney(fullText) ?: return null
        val classification = PaymentTextExtractor.classifyTransaction(signal, category)
        val cards = PaymentTextExtractor.extractCardLast4List(fullText)
        val cardLast4 = cards.firstOrNull()
        val bankMeta = PaymentTextExtractor.detectBankMeta(signal)

        val (channelKey, targetChannelKey) = if (classification.type == TransactionType.TRANSFER) {
            when {
                cards.size >= 2 ->
                    ParsedPaymentEvent.bankCardChannelKey(cards[0]) to ParsedPaymentEvent.bankCardChannelKey(cards[1])
                PaymentTextExtractor.isCreditCardRepayment(fullText) ->
                    ParsedPaymentEvent.CHANNEL_UNIONPAY to
                        (cardLast4?.let { ParsedPaymentEvent.bankCardChannelKey(it) } ?: ParsedPaymentEvent.CHANNEL_CREDIT_CARD)
                else ->
                    ParsedPaymentEvent.CHANNEL_UNIONPAY to cardLast4?.let { ParsedPaymentEvent.bankCardChannelKey(it) }
            }
        } else {
            ParsedPaymentEvent.CHANNEL_UNIONPAY to null
        }

        val (rawMerchant, cleanedMerchant, patternKey) = PaymentTextExtractor.extractMerchant(fullText, classification.type)
        val fingerprint = ParsedPaymentEvent.computeDedupFingerprint(
            sourceCategory = category,
            channelKey = channelKey,
            type = classification.type,
            amount = money.amountMinor,
            currency = money.currency,
            patternKey = patternKey,
            cardLast4 = cardLast4,
            isRefund = classification.isRefund,
        )

        return ParsedPaymentEvent(
            amount = money.amountMinor,
            type = classification.type,
            currency = money.currency,
            channelKey = channelKey,
            targetChannelKey = targetChannelKey,
            cardLast4 = cardLast4,
            rawMerchant = rawMerchant,
            cleanedMerchant = cleanedMerchant,
            patternKey = patternKey,
            isRefund = classification.isRefund,
            occurredAt = signal.postTime,
            notificationKey = signal.notificationKey,
            postTime = signal.postTime,
            dedupFingerprint = fingerprint,
            sourceCategory = category,
            sourceDisplayName = "云闪付",
            bankName = bankMeta?.displayName,
            categoryHint = PaymentTextExtractor.extractCategoryHint(fullText, classification.type, classification.isRefund),
            ruleId = id,
        )
    }
}

/**
 * 主流银行 App 通知与银行动账短信解析规则。
 */
class BankAndSmsPaymentRule : PaymentParseRule {
    override val id: String = "bank_sms_default"
    override val supportedCategories: Set<NotificationSourceCategory> = setOf(
        NotificationSourceCategory.BANK,
        NotificationSourceCategory.SMS,
    )
    override val priority: Int = 100

    override fun parse(
        signal: RawPaymentSignal,
        category: NotificationSourceCategory,
    ): ParsedPaymentEvent? {
        val fullText = signal.fullText()
        val money = PaymentTextExtractor.extractMoney(fullText) ?: return null
        val classification = PaymentTextExtractor.classifyTransaction(signal, category)
        val cards = PaymentTextExtractor.extractCardLast4List(fullText)
        val cardLast4 = cards.firstOrNull()
        val bankMeta = PaymentTextExtractor.detectBankMeta(signal)

        val fallbackBankChannel = when {
            bankMeta != null -> "bank_${bankMeta.code}"
            category == NotificationSourceCategory.SMS -> ParsedPaymentEvent.CHANNEL_BANK_SMS
            else -> ParsedPaymentEvent.CHANNEL_BANK_APP
        }

        val (channelKey, targetChannelKey) = resolveChannels(
            fullText = fullText,
            type = classification.type,
            cards = cards,
            fallbackBankChannel = fallbackBankChannel,
        )

        val (rawMerchant, cleanedMerchant, patternKey) = PaymentTextExtractor.extractMerchant(fullText, classification.type)
        val fingerprint = ParsedPaymentEvent.computeDedupFingerprint(
            sourceCategory = category,
            channelKey = channelKey,
            type = classification.type,
            amount = money.amountMinor,
            currency = money.currency,
            patternKey = patternKey,
            cardLast4 = cardLast4,
            isRefund = classification.isRefund,
        )

        val sourceDisplayName = bankMeta?.displayName
            ?: if (category == NotificationSourceCategory.SMS) "银行短信" else "银行通知"

        return ParsedPaymentEvent(
            amount = money.amountMinor,
            type = classification.type,
            currency = money.currency,
            channelKey = channelKey,
            targetChannelKey = targetChannelKey,
            cardLast4 = cardLast4,
            rawMerchant = rawMerchant,
            cleanedMerchant = cleanedMerchant,
            patternKey = patternKey,
            isRefund = classification.isRefund,
            occurredAt = signal.postTime,
            notificationKey = signal.notificationKey,
            postTime = signal.postTime,
            dedupFingerprint = fingerprint,
            sourceCategory = category,
            sourceDisplayName = sourceDisplayName,
            bankName = bankMeta?.displayName,
            categoryHint = PaymentTextExtractor.extractCategoryHint(fullText, classification.type, classification.isRefund),
            ruleId = id,
        )
    }

    private fun resolveChannels(
        fullText: String,
        type: TransactionType,
        cards: List<String>,
        fallbackBankChannel: String,
    ): Pair<String, String?> {
        if (type != TransactionType.TRANSFER) {
            val channel = cards.firstOrNull()?.let { ParsedPaymentEvent.bankCardChannelKey(it) } ?: fallbackBankChannel
            return channel to null
        }

        if (cards.size >= 2) {
            return ParsedPaymentEvent.bankCardChannelKey(cards[0]) to ParsedPaymentEvent.bankCardChannelKey(cards[1])
        }

        val onlyCard = cards.firstOrNull()
        val isCreditCardReceivingRepayment =
            Regex("""信用卡[^，,。；;\n]{0,16}(?:已收到还款|收到还款|还款到账|自动还款到账)""").containsMatchIn(fullText)

        return when {
            isCreditCardReceivingRepayment && onlyCard != null ->
                fallbackBankChannel to ParsedPaymentEvent.bankCardChannelKey(onlyCard)

            PaymentTextExtractor.isCreditCardRepayment(fullText) && onlyCard != null ->
                ParsedPaymentEvent.bankCardChannelKey(onlyCard) to ParsedPaymentEvent.CHANNEL_CREDIT_CARD

            onlyCard != null ->
                ParsedPaymentEvent.bankCardChannelKey(onlyCard) to null

            else ->
                fallbackBankChannel to null
        }
    }
}
