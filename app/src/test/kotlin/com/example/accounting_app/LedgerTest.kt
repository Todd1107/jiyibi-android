package com.example.accounting_app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class LedgerTest {
    @Test fun integerMoney() {
        assertEquals(1L, parseCents(".01"))
        assertEquals(1234599L, parseCents("12345.99"))
        assertEquals("90071992547409.93", money(9007199254740993))
        listOf("", "0", "0.00", "-1", "0.001", "1e9", "1.1.2").forEach { assertNull(parseCents(it)) }
    }

    @Test fun dateSearchAndStatistics() {
        val monday = LocalDate.of(2024, 2, 26)
        val week = Period.Week.dates(monday.plusDays(3))
        assertEquals(Dates(monday, monday.plusDays(6)), week)
        val month = Period.Month.dates(monday)
        assertEquals(29, month.last.dayOfMonth)
        val boundary = month.last.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val row = Entry(cents = 1100, note = "午间工作餐", category = categories.first(), date = boundary - 1)
        assertTrue(row.matches("餐饮", "午餐", month))
        assertFalse(row.matches("交通", "", month))
        val rows = listOf(row, row.copy(date = boundary), row.copy(deletedAt = boundary),
            row.copy(category = other("income"), cents = 8888))
        assertEquals(Totals(8888, 1100, listOf("餐饮" to 1100L)), totals(rows, month))
    }

    private fun scan(vararg lines: String, camera: Boolean = false) =
        OcrParser.parse(lines.map { Line(it, .95) }, "fixture", camera)

    @Test fun ocrMerchantAndSummary() {
        val item = scan("支付成功", "实付 ¥25.50", "商户：便利店").single()
        assertEquals("便利店", item.note)
        assertEquals(2550L, item.amountInCents)
        assertEquals("U净", scan("U净 >", "-0.12", "自动扣款成功").single().note)
        assertEquals(2308L, scan("支出 ¥115.39 收入 ¥0.00", "公瑾爆蛋拌饭 -23.08", "11-04 11:01").single().amountInCents)
    }

    @Test fun decimalAmountsAreNotDates() {
        assertEquals(1120L, scan("11.20").single().amountInCents)
        val dated = scan("11.20", "2026.11.01 15:45").single()
        assertEquals("2026-11-01T15:45", dated.occurredAt.localTime().toString())
    }

    @Test fun listRows() {
        val rows = scan("11月", "支出 ¥115.39", "收入 ¥0.00", "外卖 -23.08", "饮水支付 -0.12", "饮水支付 -0.18")
        assertEquals(listOf(2308L,12L,18L), rows.map { it.amountInCents })
        assertEquals(listOf("外卖","饮水支付","饮水支付"), rows.map { it.note })
        val chat = scan("微信支付", "昨天 13:28", "洗洋洋校园生活平台", "使用工商银行储蓄卡支付", "¥5.40",
            "昨天 14:03", "洗洋洋校园生活平台", "使用工商银行储蓄卡支付", "¥4.50")
        assertEquals(listOf(540L,450L), chat.map { it.amountInCents })
        assertTrue(chat.all { it.note == "洗洋洋校园生活平台" })
    }

    @Test fun receiptPrioritizesPaid() {
        assertEquals(1550L, scan("合计 2件 ¥15.50", camera = true).single().amountInCents)
        assertEquals(860L, scan("合计 10.50 实付 8.60", camera = true).single().amountInCents)
        val item = scan("便利店", "2026-11-01 18:20", "面包 ¥5.00", "合计 10.00", "优惠 1.50", "实付", "¥8.50", camera = true).single()
        assertEquals(850L, item.amountInCents)
        assertEquals(Source.receiptOcr, item.source)
        assertTrue(item.evidence.contains("1.50"))
        assertEquals("2026-11-01T18:20", item.occurredAt.localTime().toString())
        assertTrue(scan("便利店", "饮料 ¥5.00", "面包 ¥7.00", camera = true).isEmpty())
    }

    @Test fun paymentFormatsAndDirection() {
        fun parse(body: String) = PaymentNotificationParser.parse("com.tencent.mm", "key", "微信支付",
            body, "", "", emptyList(), 1000L)
        assertEquals(123456L, parse("你已向商店付款 ￥１,２３４.５６")?.amountInCents)
        assertEquals("expense", parse("已支付 8.50 元")?.type)
        assertEquals("income", parse("到账提醒 99.00元")?.type)
        assertEquals("income", parse("微信支付退款到账 ￥12.01")?.type)
        assertEquals(567L, parse("支付成功 订单金额10元 实付5.67元 优惠4.33元")?.amountInCents)
        assertEquals(123L, parse("消费人民币1.23元，余额200元")?.amountInCents)
        assertEquals(parse("已付款 ￥8.90")?.dedupeKey, parse("已付款 8.90元")?.dedupeKey)
    }

    @Test fun ignoreUncertainNotifications() {
        for (body in listOf("支付失败 10元", "付款请求 99元", "您收到一条消息", "预计到账 20元",
            "支付成功 ¥1.234", "已支付 19元 30元", "待支付 88元", "消费提醒 余额 88元", "退款申请 10元")) {
            assertNull(body, PaymentNotificationParser.parse("pkg", "key", "支付", body, "", "", emptyList(), 100L))
        }
    }

    @Test fun titleOffsetSurvivesFirstRowChange() {
        assertEquals(95f, headerOffset(0, 95, null, 128f), 0f)
        assertEquals(96f, headerOffset(1, 0, -96, 128f), 0f)
        assertEquals(128f, headerOffset(2, 40, null, 128f), 0f)
    }

    @Test fun alipayAmountBeforeDirection() {
        val payment = requireNotNull(PaymentNotificationParser.parse("com.eg.android.AlipayGphone",
            "fixture", "交易提醒", "16.80元支出，支付给测试商店。", "", "", emptyList(), 1000L))
        assertEquals(1680L, payment.amountInCents)
        assertEquals("expense", payment.type)
        assertEquals("支付宝", payment.note)
        assertEquals(1000L, payment.occurredAt)
    }

    @Test fun notificationParser() {
        fun parse(text: String) = PaymentNotificationParser.parse("com.tencent.mm", "fixture", "微信支付",
            text, "", "", emptyList(), 12345678)
        assertNull(parse("订单已创建"))
        assertEquals(920L, parse("付款成功 ¥9.20")?.amountInCents)
        assertEquals("income", parse("收款到账 29元")?.type)
    }
}


