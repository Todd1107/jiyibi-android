package com.example.accounting_app

import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneId

data class Line(val text: String, val confidence: Double, val top: Double = 0.0, val bottom: Double = 0.0)

object OcrParser {
    private val paid = Regex("实际支付|实付金额|实收金额|实付|实收|应付|合计|总计|总额|价税合计|TOTAL", RegexOption.IGNORE_CASE)
    private val merchant = Regex("""(?:收款方全称|商户名称|商户|商家|收款方|付款方|店铺|门店)[：:\s]*(.+)""")
    private val currency = Regex("""([+-]?)\s*[¥￥]\s*([0-9]+(?:\.[0-9]{1,2})?)""")
    private val signed = Regex("""([+-])\s*([0-9]+\.[0-9]{1,2})""")
    private val amount = Regex("""\d+(?:\.\d{1,2})?""")
    private val time = Regex("""(?:(?:(\d{4})[-年/.]|(?=\d{1,2}[-月/]))(\d{1,2})[-月/.](\d{1,2})日?|(昨天|今天|前天))\s*(?:(\d{1,2}):(\d{2})(?::(\d{2}))?)?""")
    private val generic = Regex("账单详情|支付成功|付款成功|扣款|微信支付|支付宝|支付时间|付款方式|储蓄卡|银行卡|信用卡|^使用|账单管理|服务详情|管理免密支付|商品说明|账单分类|^标签|^更多|^餐饮美食|生活服务|交通出行|订单号|交易号|合计|实付|^支付$|^收入|^支出")
    private val receipt = Regex("发票|小票|收据|收银员|单价|数量|找零|税额|折扣|抹零|应收|合计|总计|TOTAL", RegexOption.IGNORE_CASE)
    private val income = Regex("收款到账|收款(?!方)|退款|入账|收入|到账通知")
    private val expenses = Regex("付款成功|支付成功|消费|扣款|支出")
    private val discount = Regex("""(?:优惠|折扣|减免|抹零)[^\d]{0,6}(\d+(?:\.\d{1,2})?)""")
    private val keyword = Regex("""(?:支付|付款|收款|到账|退款|金额|消费|扣款)[^\d]{0,8}([0-9]+(?:\.[0-9]{1,2})?)\s*元?$""")
    private data class Hit(val row: Int, val cents: Long, val sign: String, val title: String, val label: String)

    fun parse(lines: List<Line>, hash: String, camera: Boolean, now: Long = System.currentTimeMillis()): List<ImportCandidate> {
        if (lines.isEmpty()) return emptyList()
        val texts = lines.map { it.text.trim().replace(",", "").replace(Regex("[−—－]"), "-").replace('＋', '+') }
        val content = texts.joinToString("\n")
        val physical = camera || receipt.containsMatchIn(content)
        val confidence = lines.map { it.confidence }.average()
        val totals = texts.mapIndexedNotNull { i, s ->
            val label = paid.findAll(s).maxByOrNull { if (it.value.startsWith("实")) 1 else 0 }
                ?: return@mapIndexedNotNull null
            val tail = s.substring(label.range.last + 1)
            val value = amount.findAll(tail).firstOrNull { match ->
                tail.getOrNull(match.range.last + 1) !in listOf('件', '项', '个', '种')
            }?.value ?: texts.getOrNull(i + 1)
                ?.takeIf { it.matches(Regex("""[¥￥]?\s*\d+(?:\.\d{1,2})?元?""")) }?.let { amount.find(it)?.value }
            val cents = value?.let(::parseCents) ?: return@mapIndexedNotNull null
            Hit(i, cents, "", "", label.value)
        }.sortedByDescending { if (it.label.startsWith("实")) 2 else if (it.label.startsWith("应")) 1 else 0 }
        val hits = when {
            totals.isNotEmpty() -> totals.take(1)
            physical -> emptyList()
            else -> screenAmounts(texts, lines)
        }
        val explicit = texts.firstNotNullOfOrNull { merchant.find(it)?.groupValues?.get(1) }
        val saving = discount.find(content)?.groupValues?.get(1)?.let(::parseCents)
        return hits.mapIndexed { index, hit ->
            val nearby = (hit.row - 1 downTo maxOf(0, hit.row - 5)).map { texts[it] }
            val name = (if (hits.size == 1) explicit?.let(::clean) else null) ?: clean(hit.title)
                ?: (if (physical) texts else nearby).firstNotNullOfOrNull(::clean) ?: "OCR识别（待分类）"
            val marker = (if (hits.size == 1) texts else nearby + texts.drop(hit.row + 1).take(1))
                .firstNotNullOfOrNull { time.find(it) }
            val date = marker?.let { parseTime(it, now) }
            val type = when (hit.sign) {
                "+" -> "income"
                "-" -> "expense"
                else -> if (income.containsMatchIn(content) && !expenses.containsMatchIn(content)) "income" else "expense"
            }
            val evidence = buildString {
                append(hit.label + " ¥" + money(hit.cents))
                if (saving != null) append(" · 优惠 ¥" + money(saving))
                if (totals.size > 1) append(" · 多个金额，请核对")
                if (date == null) append(" · 使用导入时间")
            }
            val key = listOf(hash, index, name, marker?.value, hit.cents).joinToString("|")
            ImportCandidate(amountInCents = hit.cents, note = name.take(64), type = type,
                occurredAt = date ?: now, confidence = confidence, evidence = evidence,
                source = if (physical) Source.receiptOcr else Source.screenOcr,
                dedupeKey = sha256(key.toByteArray()))
        }
    }

    private fun screenAmounts(texts: List<String>, lines: List<Line>): List<Hit> {
        val hits = texts.mapIndexedNotNull { i, text ->
            if (text.matches(Regex("""^(支出|收入|本月|本周|总支出|总收入).*""")) ||
                discount.containsMatchIn(text) || time.find(text)?.range?.first == 0)
                return@mapIndexedNotNull null
            val match = currency.find(text) ?: signed.find(text) ?: return@mapIndexedNotNull null
            val cents = parseCents(match.groupValues[2]) ?: return@mapIndexedNotNull null
            Hit(i, cents, match.groupValues[1], text.substringBefore(match.value), "账单金额")
        }
        if (hits.isNotEmpty()) {
            val maxHeight = hits.maxOf { lines[it.row].bottom - lines[it.row].top }
            return hits.filter { it.sign.isNotEmpty() || lines[it.row].bottom - lines[it.row].top >= maxHeight * .6 }
        }
        return texts.mapIndexedNotNull { i, text ->
            if (time.containsMatchIn(text) || discount.containsMatchIn(text)) return@mapIndexedNotNull null
            val raw = keyword.find(text)?.groupValues?.get(1)
                ?: Regex("""^\d+\.\d{2}$""").find(text)?.value ?: return@mapIndexedNotNull null
            parseCents(raw)?.let { Hit(i, it, "", "", "识别金额") }
        }.take(1)
    }

    private fun clean(text: String): String? = text.trim().trimEnd('>', '›', '»').trim().takeIf {
        it.isNotBlank() && it.any(Char::isLetter) && !generic.containsMatchIn(it) &&
            !time.containsMatchIn(it) && !currency.containsMatchIn(it) && !signed.containsMatchIn(it) &&
            !Regex("""\d{7,}|^\d+月|^\d{1,2}:""").containsMatchIn(it)
    }

    private fun parseTime(m: MatchResult, now: Long): Long? = runCatching {
        val g = m.groupValues
        val today = now.localTime().toLocalDate()
        val day = when (g[4]) {
            "昨天" -> today.minusDays(1)
            "前天" -> today.minusDays(2)
            "今天" -> today
            else -> LocalDate.of(g[1].toIntOrNull() ?: today.year, g[2].toInt(), g[3].toInt())
        }
        day.atTime(g[5].toIntOrNull() ?: 0, g[6].toIntOrNull() ?: 0, g[7].toIntOrNull() ?: 0)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.getOrNull()
}

fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
    .digest(bytes).joinToString("") { "%02x".format(it) }
