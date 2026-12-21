package io.github.twc528491.betterledger.domain.sensing

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * 统一的通知信号模型，供通知监听服务、预过滤器、样本采集器及 Debug 调试注入共用。
 * 纯 Kotlin 数据结构，不依赖任何 Android Framework 类型。
 */
@Serializable
data class RawPaymentSignal(
    val packageName: String,
    val channelId: String? = null,
    val title: String? = null,
    val text: String? = null,
    val bigText: String? = null,
    val subText: String? = null,
    val postTime: Long,
    val notificationKey: String? = null,
    val sourceTag: String? = null,
    /**
     * 通知的其余文字：多行文本、消息列表（“发送者: 内容”）与摘要。只在内存里参与识别
     * （见 [SignalSupplement]），不参与序列化，也不会进入样本。
     */
    @Transient val extraLines: List<String> = emptyList(),
) {
    /**
     * 合并通知正文（[text] 与 [bigText]），去重避免同一段正文重复拼接。
     */
    fun combinedBody(): String {
        val t = text?.trim().orEmpty()
        val bt = bigText?.trim().orEmpty()
        return when {
            t.isEmpty() && bt.isEmpty() -> ""
            t.isEmpty() -> bt
            bt.isEmpty() -> t
            bt.contains(t) -> bt
            t.contains(bt) -> t
            else -> "$t\n$bt"
        }
    }

    /**
     * 合并标题、副标题与正文，用于非微信渠道的通用关键词与金额检索。
     */
    fun fullText(): String {
        val parts = buildList {
            title?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            subText?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            combinedBody().takeIf { it.isNotEmpty() }?.let(::add)
        }.distinct()
        return parts.joinToString("\n")
    }
}
