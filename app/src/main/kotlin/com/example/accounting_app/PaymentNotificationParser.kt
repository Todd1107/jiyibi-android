package com.example.accounting_app

import java.text.Normalizer
import java.security.MessageDigest

data class ParsedPaymentNotification(
    val sourcePackage: String,
    val amountInCents: Long,
    val type: String,
    val note: String,
    val occurredAt: Long,
    val confidence: Double,
    val dedupeKey: String,
)

object PaymentNotificationParser {
    private const val number = """(?:\d{1,3}(?:,\d{3}){1,2}|\d{1,9})(?:\.\d{1,2})?"""
    private val amount = Regex(
        """(?:[¥]|人民币|CNY|RMB)\s*($number)(?!\d|[.,]\d)|(?<![\d.,])($number)\s*元""",
        RegexOption.IGNORE_CASE
    )
    private val income = Regex("收款(?:成功|到账|金额|通知|码)?|收到转账|收到付款|转入|入账|收入|到账|退款|退回")
    private val expense = Regex("支付成功|付款成功|成功支付|成功付款|已支付|已付款|支付金额|付款金额|实付|消费|扣款|支出|转出|向.{1,40}?(?:支付|付款|转账)")
    private val blocked = Regex("失败|未成功|待支付|待付款|未支付|未付款|支付请求|付款请求|待收款|收款请求|已取消|退款中|退款申请|申请退款|待到账|预计到账|优惠券|验证码")
    private val actual = Regex("""(?:实际支付|实付|实际付款|实际到账|实收|扣款金额|支付金额|付款金额|收款金额|交易金额)\s*[:为]?\s*$""")
    private val unrelated = Regex("""(?:余额|优惠|立减|折扣|减免|手续费|原价|积分|可用额度)\s*[:为]?\s*$""")

    fun parse(
        sourcePackage: String,
        notificationKey: String,
        title: String,
        text: String,
        bigText: String,
        subText: String,
        textLines: List<String>,
        postTime: Long,
    ): ParsedPaymentNotification? {
        val content = (listOf(title, text, bigText, subText) + textLines)
            .map { Normalizer.normalize(it.trim(), Normalizer.Form.NFKC) }
            .filter(String::isNotBlank).distinct().joinToString(" ")
        if (blocked.containsMatchIn(content)) return null
        val type = when {
            "退款" in content || "退回" in content -> "income"
            expense.containsMatchIn(content) -> "expense"
            income.containsMatchIn(content) -> "income"
            else -> return null
        }
        val values = amount.findAll(content).mapNotNull { match ->
            val prefix = content.substring(0, match.range.first).takeLast(16)
            if (unrelated.containsMatchIn(prefix)) return@mapNotNull null
            val value = (match.groups[1] ?: match.groups[2])!!.value.replace(",", "")
            val cents = parseCents(value) ?: return@mapNotNull null
            cents to actual.containsMatchIn(prefix)
        }.toList()
        val preferred = values.filter { it.second }.ifEmpty { values }
        val cents = preferred.map { it.first }.distinct().singleOrNull() ?: return null
        val note = when (sourcePackage) {
            "com.tencent.mm" -> "微信支付"
            "com.eg.android.AlipayGphone" -> "支付宝"
            "com.unionpay" -> "云闪付"
            else -> "支付通知"
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$sourcePackage|$notificationKey|$postTime|$type|$cents".toByteArray())
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        return ParsedPaymentNotification(sourcePackage, cents, type, note, postTime,
            if (preferred.first().second) 0.92 else 0.78, digest)
    }
}
