package io.github.twc528491.betterledger.domain.sensing

/**
 * 预过滤拒绝原因（不包含任何原始通知内容，可安全用于测试断言与调试界面反馈）。
 */
enum class PrefilterRejectionReason {
    NOT_WHITELISTED,
    EMPTY_CONTENT,
    WECHAT_NON_PAYMENT_SOURCE,
    WECHAT_CHAT_PATTERN,
    VERIFICATION_CODE,
    NON_TRANSACTION_NOTICE,
    MISSING_AMOUNT,
    MISSING_TRANSACTION_KEYWORD,
}

/**
 * 预过滤判定结果。
 */
data class PrefilterDecision(
    val accepted: Boolean,
    val category: NotificationSourceCategory?,
    val rejectionReason: PrefilterRejectionReason? = null,
)

/**
 * 通知动账三重预过滤器：在样本落盘或进入解析管线前，严格拦截聊天消息、伪装来源消息、
 * 验证码短信与营销/非动账通知。纯 Kotlin 实现，无 Android 依赖。
 */
object SamplePrefilter {

    private val WECHAT_PAYMENT_TITLES: Set<String> = setOf(
        "微信支付",
        "微信收款助手",
        "微信服务通知",
        "服务通知",
        "微信支付商家助手",
        "微信收款商业版",
        "wechat pay",
    )

    private val WECHAT_OFFICIAL_LINE_PREFIXES: Set<String> = setOf(
        "微信支付",
        "微信支付凭证",
        "微信支付通知",
        "微信收款助手",
        "微信收款商业版",
        "微信服务通知",
        "服务通知",
        "wechat pay",
        "付款金额",
        "支付金额",
        "收款金额",
        "交易金额",
        "消费金额",
        "退款金额",
        "提现金额",
        "转账金额",
        "金额",
        "付款成功",
        "支付成功",
        "收款成功",
        "扣款成功",
        "退款通知",
        "提现通知",
        "收款方",
        "商户",
        "备注",
    )

    private val VERIFICATION_CODE_KEYWORDS_CN: List<String> = listOf(
        "验证码",
        "校验码",
        "动态码",
        "动态密码",
        "安全码",
        "确认码",
        "随机码",
        "短信码",
        "口令码",
        "一次性密码",
    )

    private val VERIFICATION_CODE_REGEX_EN = Regex(
        """(?i)\b(?:otp|verification\s*code|verify\s*code|security\s*code|passcode|one[- ]time\s*password|auth\s*code|login\s*code|pin\s*code|2fa)\b""",
    )

    private val WECHAT_CHAT_NOISE_MARKERS: List<String> = listOf(
        "[语音]",
        "[图片]",
        "[视频]",
        "[动画表情]",
        "[表情]",
        "[文件]",
        "[位置]",
        "[名片]",
        "[聊天记录]",
        "[小程序]",
        "撤回了一条消息",
        "拍了拍",
        "发起了语音通话",
        "发起了视频通话",
        "请求添加你为朋友",
        "邀请你加入群聊",
        "@所有人",
    )

    /**
     * 明确的非动账通知：无论正文里是否出现金额都一律拒绝（登录与账户安全、物流、账单报告与还款提醒、
     * 额度调整，以及扣款失败 / 余额不足等未成交的动账失败通知）。
     */
    private val NON_TRANSACTION_NOTICE_KEYWORDS: List<String> = listOf(
        "登录提醒",
        "异地登录",
        "新设备登录",
        "密码修改",
        "密码重置",
        "取件码",
        "快递已到达",
        "包裹已签收",
        "月账单已生成",
        "年度账单",
        "消费报告",
        "账单提醒",
        "还款提醒",
        "待还提醒",
        "即将到期",
        "到期提醒",
        "额度调整",
        "借款额度",
        "扣款失败",
        "支付失败",
        "付款失败",
        "交易失败",
        "转账失败",
        "余额不足",
    )

    /**
     * 营销 / 领取类用语：支付宝等的真实动账通知常带「点击领取 N 个积分」之类的尾巴，因此这些词
     * 只有在通知里 **没有明确的动账结构**（见 [hasExplicitTransactionStructure]）时才判定为非动账通知。
     */
    private val MARKETING_NOTICE_KEYWORDS: List<String> = listOf(
        "免费领",
        "立即领取",
        "点击领取",
        "立即抢购",
        "限时特惠",
        "优惠券即将过期",
        "待领取",
        "抽奖",
        "中奖",
        "邀请好友",
    )

    private const val AMOUNT_NUMBER = """(?:0|[1-9]\d{0,8}(?:,\d{3})*)(?:\.\d{1,2})?"""
    private const val AMOUNT_WITH_UNIT =
        """(?:(?:¥|￥|\$|RMB|CNY|人民币)\s*$AMOUNT_NUMBER|$AMOUNT_NUMBER\s*(?:元|RMB|CNY|人民币)|\d{1,9}\.\d{2})"""
    private const val TRANSACTION_ACTION_WORDS = """(?:支出|收入|入账|到账|扣款|付款|支付|消费|退款|转账|交易)"""

    /**
     * 「你有一笔 52.00 元的支出」「有一笔 2.98 元的免密/自动扣款支付」「有一笔 42.10 人民币的消费已成功」：
     * 金额与动账动词在同一分句内紧邻出现，是交易已发生的明确陈述。
     */
    private val HAS_ONE_TRANSACTION_REGEX = Regex(
        """有一笔\s*$AMOUNT_WITH_UNIT[^，,。；;\n]{0,12}?$TRANSACTION_ACTION_WORDS""",
    )

    /**
     * 「已支付¥22.00」「付款成功￥3.00」「成功收款1.00元」：完成态用语后紧跟金额（中间不允许夹杂其他词，
     * 避免把「支付成功后领取 10 元红包」之类的营销文案当作动账）。
     */
    private val COMPLETED_TRANSACTION_REGEX = Regex(
        """(?:已支付|已扣费|已扣款|已收款|已到账|已入账|已退款|付款成功|支付成功|收款成功|消费成功|扣款成功|成功收款)\s*[:：]?\s*$AMOUNT_WITH_UNIT""",
    )

    private val WECHAT_GENERIC_TITLES: Set<String> = setOf("微信", "wechat")

    private val WECHAT_OFFICIAL_SENDER_PREFIX_REGEX = Regex(
        """^(?:[\[［]\d+条(?:消息)?[\]］]\s*)?(?:微信支付|微信收款助手|微信收款商业版)\s*[:：]""",
    )

    /**
     * 群消息前缀检测：`[2条]张三: ...` 或 `张三: ...`（发送者不是官方支付标题或系统字段名）。
     */
    private val WECHAT_UNREAD_SENDER_REGEX = Regex("""^\[\d+条]\s*([^:：\n]{1,16})[:：]""")
    private val WECHAT_PLAIN_SENDER_REGEX = Regex("""^([^:：\n]{1,12})[:：]\s*(.+)$""")

    /**
     * 微信前缀剥离：防止正文以「微信支付：...」开头时把品牌名本身误判为动账关键词。
     */
    private val LEADING_SOURCE_BRAND_REGEX = Regex(
        """(?i)^(?:\[\d+条]\s*)?(?:\[?(?:微信支付凭证|微信支付通知|微信支付|微信收款助手|微信服务通知|服务通知|wechat\s*pay)]?\s*[:：]?\s*)""",
    )

    /**
     * 通用应用名剥离：防止「支付宝」中的「支付」被误判为动账关键词。
     */
    private val APP_BRAND_NAME_REGEX = Regex("""(?i)支付宝|微信支付|微信收款助手|云闪付|alipay|wechat\s*pay""")

    /**
     * 金额特征：
     * 1. 带币种符号/代码前缀（¥ / ￥ / $ / HK$ / US$ / RMB / CNY / USD / 人民币等）+ 数字；
     * 2. 数字 + 货币单位后缀（元 / RMB / CNY / USD / 美元等）；
     * 3. 规范两位小数金额（如 28.50、1,234.00、0.01，排除前导零日期如 05.20、版本号、日期串）。
     */
    private val CURRENCY_PREFIX_AMOUNT_REGEX = Regex(
        """(?i)(?:¥|￥|\$|HK\$|US\$|NT\$|RMB|CNY|USD|EUR|GBP|JPY|HKD|人民币|港币|美元)\s*(?:0|[1-9]\d{0,8}(?:,\d{3})*)(?:\.\d{1,2})?(?!\d)""",
    )
    private val CURRENCY_SUFFIX_AMOUNT_REGEX = Regex(
        """(?i)(?<![\d.])(?:0|[1-9]\d{0,8}(?:,\d{3})*)(?:\.\d{1,2})?\s*(?:元|RMB|CNY|USD|EUR|GBP|JPY|HKD|港元|美元|日元|欧元|英镑)(?![A-Za-z0-9旦宵素气宝老])""",
    )
    private val CANONICAL_DECIMAL_AMOUNT_REGEX = Regex(
        """(?<![\d.,:/-])(?:0|[1-9]\d{0,8}(?:,\d{3})*)\.\d{2}(?![\d.,:/-])""",
    )

    private val TRANSACTION_KEYWORDS_CN: List<String> = listOf(
        "付款",
        "支付",
        "收款",
        "扣款",
        "扣费",
        "消费",
        "支出",
        "收入",
        "入账",
        "到账",
        "退款",
        "退回",
        "退货",
        "提现",
        "转账",
        "转出",
        "转入",
        "汇款",
        "还款",
        "缴费",
        "充值",
        "代扣",
        "买单",
        "交易",
        "实付",
        "刷卡",
        "扫码付",
        "结账",
        "扣划",
        "支取",
        "存入",
        "借记",
        "贷记",
    )

    private val TRANSACTION_KEYWORDS_EN_REGEX = Regex(
        """(?i)\b(?:paid|payment|charged|purchase|spent|refund|refunded|received|transfer|transferred|withdrawal|withdrew|deposit|deposited|debited|credited|transaction)\b""",
    )

    /** 先看标题与正文；仅当它们内容不足时才看其余字段（见 [SignalSupplement]）。 */
    fun evaluate(signal: RawPaymentSignal): PrefilterDecision {
        val decision = evaluateBody(signal)
        if (decision.accepted || !SignalSupplement.canRescue(decision.rejectionReason)) return decision
        val supplemented = SignalSupplement.merge(signal) ?: return decision
        return evaluateBody(supplemented).takeIf { it.accepted } ?: decision
    }

    private fun evaluateBody(signal: RawPaymentSignal): PrefilterDecision {
        val category = NotificationWhitelist.classify(signal.packageName)
            ?: return PrefilterDecision(
                accepted = false,
                category = null,
                rejectionReason = PrefilterRejectionReason.NOT_WHITELISTED,
            )

        val fullText = signal.fullText()
        if (fullText.isBlank()) {
            return PrefilterDecision(
                accepted = false,
                category = category,
                rejectionReason = PrefilterRejectionReason.EMPTY_CONTENT,
            )
        }

        // 所有渠道均优先排除验证码与明确非动账通知
        if (containsVerificationCode(fullText)) {
            return PrefilterDecision(
                accepted = false,
                category = category,
                rejectionReason = PrefilterRejectionReason.VERIFICATION_CODE,
            )
        }
        if (containsNonTransactionNotice(fullText)) {
            return PrefilterDecision(
                accepted = false,
                category = category,
                rejectionReason = PrefilterRejectionReason.NON_TRANSACTION_NOTICE,
            )
        }

        return when (category) {
            NotificationSourceCategory.WECHAT -> evaluateWeChat(signal, category)
            NotificationSourceCategory.ALIPAY,
            NotificationSourceCategory.UNIONPAY,
            NotificationSourceCategory.BANK,
            NotificationSourceCategory.SMS,
            -> evaluateGeneralPaymentOrSms(signal, category)
        }
    }

    private fun evaluateWeChat(
        signal: RawPaymentSignal,
        category: NotificationSourceCategory,
    ): PrefilterDecision {
        val title = signal.title?.trim().orEmpty()
        val subText = signal.subText?.trim().orEmpty()
        val body = signal.combinedBody()

        if (body.isBlank()) {
            return PrefilterDecision(false, category, PrefilterRejectionReason.EMPTY_CONTENT)
        }

        // 条件 1：支付相关来源（严格匹配官方支付通知标题，拒绝「微信支付(5)」「微信支付群」等）；
        // 消息合并 / 折叠时系统会把标题显示成「微信」，此时要求正文以官方发送者「微信支付:」开头。
        if (!isWeChatPaymentSource(title, subText) && !isWeChatGenericTitleWithOfficialSender(title, body)) {
            return PrefilterDecision(false, category, PrefilterRejectionReason.WECHAT_NON_PAYMENT_SOURCE)
        }

        // 排除明显聊天形态（语音/图片/撤回/群聊发送者前缀等）
        if (isWeChatChatPattern(body)) {
            return PrefilterDecision(false, category, PrefilterRejectionReason.WECHAT_CHAT_PATTERN)
        }

        // 剥离正文开头的来源标签后校验金额特征与动账关键词，避免伪装「微信支付」标题或前缀绕过
        val bodyWithoutPrefix = LEADING_SOURCE_BRAND_REGEX.replaceFirst(body, "").trim()
        val keywordSearchText = APP_BRAND_NAME_REGEX.replace(bodyWithoutPrefix, " ")

        // 条件 2：金额特征
        if (!hasAmountFeature(bodyWithoutPrefix)) {
            return PrefilterDecision(false, category, PrefilterRejectionReason.MISSING_AMOUNT)
        }

        // 条件 3：动账关键词
        if (!hasTransactionKeyword(keywordSearchText)) {
            return PrefilterDecision(false, category, PrefilterRejectionReason.MISSING_TRANSACTION_KEYWORD)
        }

        return PrefilterDecision(accepted = true, category = category)
    }

    private fun evaluateGeneralPaymentOrSms(
        signal: RawPaymentSignal,
        category: NotificationSourceCategory,
    ): PrefilterDecision {
        val fullText = signal.fullText()
        if (!hasAmountFeature(fullText)) {
            return PrefilterDecision(false, category, PrefilterRejectionReason.MISSING_AMOUNT)
        }

        val keywordSearchText = APP_BRAND_NAME_REGEX.replace(fullText, " ")
        if (!hasTransactionKeyword(keywordSearchText)) {
            return PrefilterDecision(false, category, PrefilterRejectionReason.MISSING_TRANSACTION_KEYWORD)
        }

        return PrefilterDecision(accepted = true, category = category)
    }

    internal fun isWeChatPaymentSource(title: String, subText: String): Boolean {
        val normalizedTitle = title.trim().lowercase()
        val normalizedSubText = subText.trim().lowercase()
        return normalizedTitle in WECHAT_PAYMENT_TITLES || normalizedSubText in WECHAT_PAYMENT_TITLES
    }

    /**
     * 标题为泛称「微信」（折叠 / 合并通知）时，只有正文首行以官方发送者（微信支付 / 微信收款助手 / 微信收款商业版）
     * 加冒号开头才视为支付通知；仍会继续经过聊天形态与金额 / 动账关键词校验。
     * 残余风险：昵称恰好叫「微信」的联系人若发送同样格式的文字，会进入待确认收件箱，但永远不会被自动记账。
     */
    internal fun isWeChatGenericTitleWithOfficialSender(title: String, body: String): Boolean {
        if (title.trim().lowercase() !in WECHAT_GENERIC_TITLES) return false
        val firstLine = body.lineSequence().firstOrNull()?.trim().orEmpty()
        return WECHAT_OFFICIAL_SENDER_PREFIX_REGEX.containsMatchIn(firstLine)
    }

    internal fun isWeChatChatPattern(body: String): Boolean {
        if (WECHAT_CHAT_NOISE_MARKERS.any { body.contains(it) }) {
            return true
        }
        val firstLine = body.lineSequence().firstOrNull()?.trim().orEmpty()
        WECHAT_UNREAD_SENDER_REGEX.find(firstLine)?.let { match ->
            val sender = match.groupValues[1].trim().lowercase()
            if (sender !in WECHAT_OFFICIAL_LINE_PREFIXES) {
                return true
            }
        }
        WECHAT_PLAIN_SENDER_REGEX.find(firstLine)?.let { match ->
            val sender = match.groupValues[1].trim()
            val normalizedSender = sender.lowercase()
            // 仅当冒号前不像官方字段且不含数字/币种时判定为群成员发言前缀（如 "张三: 付款¥20.00"）
            if (normalizedSender !in WECHAT_OFFICIAL_LINE_PREFIXES &&
                !sender.any { it.isDigit() } &&
                !hasTransactionKeyword(APP_BRAND_NAME_REGEX.replace(sender, " "))
            ) {
                return true
            }
        }
        return false
    }

    internal fun containsVerificationCode(text: String): Boolean =
        VERIFICATION_CODE_KEYWORDS_CN.any { text.contains(it) } ||
            VERIFICATION_CODE_REGEX_EN.containsMatchIn(text)

    internal fun containsNonTransactionNotice(text: String): Boolean =
        NON_TRANSACTION_NOTICE_KEYWORDS.any { text.contains(it) } ||
            (MARKETING_NOTICE_KEYWORDS.any { text.contains(it) } && !hasExplicitTransactionStructure(text))

    /**
     * 是否含有明确的动账陈述（金额紧邻动账动词或完成态用语）。纯营销文案（「点击领取 10 元红包」）不满足。
     */
    internal fun hasExplicitTransactionStructure(text: String): Boolean =
        HAS_ONE_TRANSACTION_REGEX.containsMatchIn(text) || COMPLETED_TRANSACTION_REGEX.containsMatchIn(text)

    internal fun hasAmountFeature(text: String): Boolean =
        CURRENCY_PREFIX_AMOUNT_REGEX.containsMatchIn(text) ||
            CURRENCY_SUFFIX_AMOUNT_REGEX.containsMatchIn(text) ||
            CANONICAL_DECIMAL_AMOUNT_REGEX.containsMatchIn(text)

    internal fun hasTransactionKeyword(text: String): Boolean =
        TRANSACTION_KEYWORDS_CN.any { text.contains(it) } ||
            TRANSACTION_KEYWORDS_EN_REGEX.containsMatchIn(text)
}

/**
 * 样本默认脱敏器：
 * - 掩码手机号、人名/昵称常见字段、长订单号/流水号、邮箱与身份证号；
 * - 银行卡号仅保留后 4 位（`****1234`），已有「尾号1234」保持不变；
 * - 保留金额、币种、时间与商户名称关键形态，供阶段 3 编写解析规则。
 *
 * 所有规则具备幂等性，重复执行不会破坏已脱敏占位符。
 */
object SampleSanitizer {

    const val MASK_PHONE = "[PHONE]"
    const val MASK_NAME = "[NAME]"
    const val MASK_ORDER_ID = "[ORDER_ID]"
    const val MASK_EMAIL = "[EMAIL]"
    const val MASK_ID_NUMBER = "[ID_NUMBER]"

    private val LABELED_PERSON_NAME_REGEX = Regex(
        """(付款人|收款人|对方户名|对方姓名|对方昵称|转入户名|转出户名|持卡人|户名|姓名|昵称|联系人|对方账号名)(\s*[:：]\s*)([^\s,，。；;()（）\[\]【】]{1,24})""",
    )

    private val FRIEND_NAME_REGEX = Regex(
        """(好友)(\s*)([\u4e00-\u9fa5A-Za-z0-9_·]{1,12}?)(?=\s*(?:向|给|转|发|付|收|的|，|,|。|$))""",
    )

    private val GREETING_NAME_REGEX = Regex(
        """(尊敬的\s*)([\u4e00-\u9fa5A-Za-z·]{1,10}?)(先生|女士|同学)(?![\u4e00-\u9fa5A-Za-z])|(尊敬的\s*)([\u4e00-\u9fa5·]{2,4})(?=[，,。\s!！])""",
    )

    private val GENERIC_GREETING_SUFFIXES: List<String> = listOf(
        "客户",
        "用户",
        "贵宾",
        "持卡人",
        "会员",
        "卡友",
        "先生",
        "女士",
    )

    private val LABELED_ORDER_ID_REGEX = Regex(
        """(?i)(订单号|订单编号|交易单号|交易号|商户单号|流水号|凭证号|参考号|业务编号|单号|order\s*(?:id|no\.?|number)|trade\s*(?:id|no\.?))(\s*[:：#]?\s*)([A-Za-z0-9_-]{8,40})""",
    )

    private val LABELED_BANK_CARD_REGEX = Regex(
        """(卡号|银行卡|储蓄卡|借记卡|信用卡|账户|账号|一卡通|尾号为?)(\s*[:：]?\s*)(\d(?:[\s-]?\d){11,18})(?!\d)""",
    )

    /** 16–19 位常见银行卡 BIN（62/60/4/5/3 开头，支持空格或连字符分段，含 4-4-4-4-3 排布），保留后 4 位。 */
    private val UNLABELED_BANK_CARD_REGEX = Regex(
        """(?<!\d)(?:62|60|4\d|5\d|3\d)(?:[\s-]?\d){14,17}(?!\d)""",
    )

    /** 中国大陆手机号（含可选 +86 / 空格 / 连字符）。 */
    private val CN_PHONE_REGEX = Regex(
        """(?<!\d)(?:\+?86[\s-]?)?1[3-9]\d(?:[\s-]?\d{4}){2}(?!\d)""",
    )

    private val EMAIL_REGEX = Regex(
        """[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""",
    )

    private val CN_ID_CARD_REGEX = Regex(
        """(?<!\d)[1-9]\d{5}(?:19|20)\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3}[\dXx](?!\d)""",
    )

    /** 剩余未带标签的长纯数字（10 位及以上，订单号/账单号/内部 ID）。 */
    private val UNLABELED_LONG_DIGITS_REGEX = Regex(
        """(?<![\d.])\d{10,40}(?![\d.])""",
    )

    /** 剩余未带标签的长字母数字混合单号（>= 12 位且含字母与至少 6 位数字）。 */
    private val UNLABELED_ALPHANUMERIC_ORDER_REGEX = Regex(
        """(?<![A-Za-z0-9])[A-Za-z0-9]{12,40}(?![A-Za-z0-9])""",
    )

    fun sanitizeText(input: String?): String? {
        if (input == null) return null
        if (input.isBlank()) return input

        var result = input

        // 1. 带标签人名 / 昵称（保留「收款方」「收款商户」等商户字段）
        result = LABELED_PERSON_NAME_REGEX.replace(result) { match ->
            val value = match.groupValues[3]
            if (value == MASK_NAME) match.value else "${match.groupValues[1]}${match.groupValues[2]}$MASK_NAME"
        }
        result = FRIEND_NAME_REGEX.replace(result) { match ->
            val value = match.groupValues[3]
            if (value == MASK_NAME) match.value else "${match.groupValues[1]}${match.groupValues[2]}$MASK_NAME"
        }
        result = GREETING_NAME_REGEX.replace(result) { match ->
            val prefix = match.groupValues[1].ifEmpty { match.groupValues[4] }
            val name = match.groupValues[2].ifEmpty { match.groupValues[5] }
            if (name == MASK_NAME || GENERIC_GREETING_SUFFIXES.any { name.endsWith(it) }) {
                match.value
            } else {
                "$prefix$MASK_NAME"
            }
        }

        // 2. 带标签订单号 / 流水号（需在银行卡与长数字前处理，避免长订单号被保留后 4 位）
        result = LABELED_ORDER_ID_REGEX.replace(result) { match ->
            val value = match.groupValues[3]
            if (value == MASK_ORDER_ID) match.value else "${match.groupValues[1]}${match.groupValues[2]}$MASK_ORDER_ID"
        }

        // 3. 带标签银行卡号（仅保留后 4 位）
        result = LABELED_BANK_CARD_REGEX.replace(result) { match ->
            val digitsOnly = match.groupValues[3].filter { it.isDigit() }
            if (digitsOnly.length in 12..19) {
                "${match.groupValues[1]}${match.groupValues[2]}****${digitsOnly.takeLast(4)}"
            } else {
                match.value
            }
        }

        // 4. 身份证号与邮箱（身份证号在未带标签银行卡号之前处理，避免 18 位身份证被保留后 4 位）
        result = CN_ID_CARD_REGEX.replace(result, MASK_ID_NUMBER)
        result = EMAIL_REGEX.replace(result, MASK_EMAIL)

        // 5. 未带标签银行卡号（16–19 位，仅保留后 4 位）
        result = UNLABELED_BANK_CARD_REGEX.replace(result) { match ->
            val digitsOnly = match.value.filter { it.isDigit() }
            if (digitsOnly.length in 16..19) {
                "****${digitsOnly.takeLast(4)}"
            } else {
                match.value
            }
        }

        // 6. 手机号
        result = CN_PHONE_REGEX.replace(result, MASK_PHONE)

        // 7. 剩余未带标签的长订单号 / 流水号
        result = UNLABELED_LONG_DIGITS_REGEX.replace(result, MASK_ORDER_ID)
        result = UNLABELED_ALPHANUMERIC_ORDER_REGEX.replace(result) { match ->
            val token = match.value
            val hasLetter = token.any { it.isLetter() }
            val digitCount = token.count { it.isDigit() }
            if (hasLetter && digitCount >= 6) MASK_ORDER_ID else token
        }

        return result
    }

    /**
     * 对整条通知信号执行脱敏，并清除 `notificationKey` 以防泄露内部聊天/账号标识。
     */
    fun sanitize(signal: RawPaymentSignal): RawPaymentSignal = signal.copy(
        title = sanitizeText(signal.title),
        text = sanitizeText(signal.text),
        bigText = sanitizeText(signal.bigText),
        subText = sanitizeText(signal.subText),
        sourceTag = sanitizeText(signal.sourceTag),
        notificationKey = null,
        extraLines = emptyList(),
    )
}
