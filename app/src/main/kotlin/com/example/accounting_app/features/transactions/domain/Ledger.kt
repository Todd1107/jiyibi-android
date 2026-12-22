package com.example.accounting_app

import java.math.BigDecimal
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID

data class Category(val id: String, val name: String, val code: Int, val type: String = "expense")
val categories = listOf(
    Category("food", "餐饮", 0xf316), Category("transport", "交通", 0xefcd),
    Category("shopping", "购物", 0xf37e), Category("fun", "娱乐", 0xf1f5),
    Category("medical", "医疗", 0xf1bf), Category("home", "居住", 0xf107),
    Category("study", "学习", 0xf1c2), Category("other", "其他", 0xf8d9),
    Category("salary", "工资", 0xf266, "income"), Category("bonus", "奖金", 0xf2f4, "income"),
    Category("investment", "理财", 0xf0254, "income"), Category("income-other", "其他", 0xf8d9, "income")
)
fun other(type: String) = categories.first { it.name == "其他" && it.type == type }

data class Entry(
    val id: String = UUID.randomUUID().toString(),
    val cents: Long,
    val note: String,
    val category: Category,
    val date: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    val pending: Boolean = false
) {
    val income get() = category.type == "income"
    val typeName get() = when (category.type) { "income" -> "收入"; "transfer" -> "转账"; else -> "支出" }
    fun matches(filter: String, query: String, dates: Dates?): Boolean {
        if (deletedAt != null || dates != null && date !in dates) return false
        if (filter != "全部" && !(if (filter == "收入") income else category.name == filter)) return false
        val q = query.trim().lowercase()
        return q.isEmpty() || listOf(note, category.name, typeName, money(cents)).any { source ->
            var start = 0
            q.all { c ->
                start = source.indexOf(c, start, ignoreCase = true) + 1
                start > 0
            }
        }
    }
}

private val decimal = Regex("""(?:[0-9]{1,16}(?:\.[0-9]{0,2})?|\.[0-9]{1,2})""")
fun parseCents(value: String): Long? = value.trim().takeIf(decimal::matches)
    ?.toBigDecimalOrNull()?.movePointRight(2)?.toLong()?.takeIf { it > 0 }
fun money(cents: Long) = BigDecimal.valueOf(cents, 2).toPlainString()
private val timeFormat = DateTimeFormatter.ofPattern("M月d日 HH:mm")
fun Long.localTime(): LocalDateTime = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDateTime()
fun Long.displayDate(): String = localTime().format(timeFormat)

data class Dates(val first: LocalDate, val last: LocalDate) {
    init { require(!last.isBefore(first)) }
    operator fun contains(timestamp: Long) = timestamp.localTime().toLocalDate() in first..last
}
enum class Period(val label: String, val prefix: String) {
    Week("周", "本周"), Month("月", "本月"), Year("年", "今年"), Custom("自定义", "自定义");
    fun dates(today: LocalDate = LocalDate.now()): Dates = when (this) {
        Week -> today.with(DayOfWeek.MONDAY).let { Dates(it, it.plusDays(6)) }
        Year -> Dates(today.withDayOfYear(1), today.withDayOfYear(today.lengthOfYear()))
        else -> Dates(today.withDayOfMonth(1), today.withDayOfMonth(today.lengthOfMonth()))
    }
}

data class Totals(val income: Long, val expense: Long, val shares: List<Pair<String, Long>>)
fun totals(entries: List<Entry>, dates: Dates): Totals {
    val active = entries.filter { it.deletedAt == null && it.date in dates }
    // Preserve the original treatment of all non-income entries as outflows.
    val byCategory = active.filterNot { it.income }
        .groupBy { it.category.name }.map { (key, rows) -> key to rows.sumOf { it.cents } }
        .sortedByDescending { it.second }
    return Totals(active.filter { it.income }.sumOf { it.cents }, byCategory.sumOf { it.second }, byCategory)
}
