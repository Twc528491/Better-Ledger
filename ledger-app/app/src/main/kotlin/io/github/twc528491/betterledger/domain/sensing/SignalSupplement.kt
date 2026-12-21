package io.github.twc528491.betterledger.domain.sensing

/**
 * 通知其余文字字段（多行文本、消息列表、摘要）的补充读取。
 *
 * 这些字段只在标题和正文说不清楚时用：正文里没有金额 / 动账词 / 商户名。规则比正文更严：
 * - 逐行检查，验证码、非动账通知和微信聊天形态的行直接丢弃；
 * - 标题是泛称“微信”时，每一行都必须以官方发送者开头；
 * - 只要出现与正文不同的金额就整体放弃：一条折叠通知里可能有好几笔付款，不能张冠李戴。
 */
internal object SignalSupplement {

    /** 正文因这些原因被拒绝时，可以看其余字段；其他拒绝原因（聊天、伪装来源、验证码等）是最终结论。 */
    private val RETRYABLE = setOf(
        PrefilterRejectionReason.EMPTY_CONTENT,
        PrefilterRejectionReason.MISSING_AMOUNT,
        PrefilterRejectionReason.MISSING_TRANSACTION_KEYWORD,
    )

    fun canRescue(reason: PrefilterRejectionReason?): Boolean = reason in RETRYABLE

    /** @return 正文并入安全行之后的信号（不再带 [RawPaymentSignal.extraLines]）；没有可用内容时为 null。 */
    fun merge(signal: RawPaymentSignal): RawPaymentSignal? {
        val category = NotificationWhitelist.classify(signal.packageName) ?: return null
        val body = signal.combinedBody()
        val known = signal.fullText()
        val lines = signal.extraLines
            .flatMap { it.lineSequence() }
            .map { it.trim() }
            .filter { it.isNotEmpty() && !known.contains(it) && isSafe(it, signal, category) }
            .distinct()
        if (lines.isEmpty()) return null

        val fromBody = PaymentTextExtractor.allAmounts(known)
        val fromLines = lines.flatMapTo(mutableSetOf()) { PaymentTextExtractor.allAmounts(it) }
        val consistent = if (fromBody.isEmpty()) fromLines.size <= 1 else fromBody.containsAll(fromLines)
        if (!consistent) return null

        return signal.copy(
            text = null,
            bigText = (listOf(body) + lines).filter { it.isNotEmpty() }.joinToString("\n"),
            extraLines = emptyList(),
        )
    }

    private fun isSafe(line: String, signal: RawPaymentSignal, category: NotificationSourceCategory): Boolean {
        if (SamplePrefilter.containsVerificationCode(line) || SamplePrefilter.containsNonTransactionNotice(line)) {
            return false
        }
        if (category != NotificationSourceCategory.WECHAT) return true
        if (SamplePrefilter.isWeChatChatPattern(line)) return false
        return SamplePrefilter.isWeChatPaymentSource(signal.title.orEmpty(), signal.subText.orEmpty()) ||
            SamplePrefilter.isWeChatGenericTitleWithOfficialSender(signal.title.orEmpty(), line)
    }
}
