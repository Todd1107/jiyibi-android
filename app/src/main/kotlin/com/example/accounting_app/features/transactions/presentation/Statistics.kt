package com.example.accounting_app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

import androidx.compose.ui.graphics.drawscope.Stroke
import java.util.Locale
import java.time.format.DateTimeFormatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedContent

@Composable
fun Statistics(entries: List<Entry>, nav: Navigation, list: LazyListState, collapse: () -> Float) {
    val layer = rememberGraphicsLayer()
    val dateFormat = remember { DateTimeFormatter.ofPattern("M月d日") }
    val dates = if (nav.period == Period.Custom) nav.custom ?: Period.Month.dates() else nav.period.dates()
    val summary = remember(entries, dates) { totals(entries, dates) }
    val income = scheme.error
    val expense = expenseColor
    val ratio by animateFloatAsState(summary.income.toFloat() /
        (summary.income.toFloat() + summary.expense).coerceAtLeast(1f), Motion.settle())
    val year = dates.first.year.toString() + "年"
    val label = if (dates.first.year == dates.last.year)
        year + dates.first.format(dateFormat) + " – " + dates.last.format(dateFormat)
        else dates.first.toString() + " – " + dates.last.toString()
    Box(Modifier.fillMaxSize().background(scheme.surface)) {
        LazyColumn(Modifier.fillMaxSize().capture(layer), state = list, verticalArrangement = Arrangement.spacedBy(AppSpacing.gap),
            contentPadding = PaddingValues(AppSpacing.page, headerInset(),
                AppSpacing.page, bottomInset + navHeight + AppSpacing.large)) {
            item {
                Panel {
                    Column(Modifier.fillMaxWidth().padding(AppSpacing.wide), verticalArrangement = Arrangement.spacedBy(AppSpacing.page)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            SectionTitle("收支统计")
                            Spacer(Modifier.weight(1f))
                            Text(label, style = fonts.footnote1, color = muted)
                        }
                        Row(Modifier.fillMaxWidth()) {
                            listOf(true, false).forEach { isIncome ->
                                Column(Modifier.weight(1f), horizontalAlignment = if (isIncome) Alignment.Start else Alignment.End) {
                                    Text(if (isIncome) "收入" else "支出", style = fonts.body2, color = muted)
                                    Text("¥" + money(if (isIncome) summary.income else summary.expense),
                                        style = totalStyle, color = if (isIncome) income else expense,
                                        maxLines = 1,
                                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                                            minFontSize = fonts.footnote1.fontSize, maxFontSize = fonts.title2.fontSize))
                                }
                            }
                        }
                        Canvas(Modifier.fillMaxWidth().height(AppSpacing.gap).clip(CircleShape).background(scheme.surface)) {
                            val split = size.width * ratio
                            val halfGap = if (ratio in 0.01f..0.99f) 1.dp.toPx() else 0f
                            if (split > 0) drawRect(income, size = Size((split - halfGap).coerceAtLeast(0f), size.height))
                            if (summary.expense > 0 && ratio < 1f) drawRect(expense, Offset(split + halfGap, 0f),
                                Size((size.width - split - halfGap).coerceAtLeast(0f), size.height))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(nav.period.prefix + "结余", style = fonts.body1)
                            val balance = summary.income - summary.expense
                            Text(if (balance < 0) "-¥" + money(-balance) else "¥" + money(balance),
                                style = amountStyle)
                        }
                    }
                }
            }
            item {
                Panel {
                    Column(Modifier.fillMaxWidth().padding(AppSpacing.wide), verticalArrangement = Arrangement.spacedBy(AppSpacing.page)) {
                        SectionTitle(nav.period.prefix + "支出占比")
                        AnimatedContent(summary, Modifier.fillMaxWidth().height(220.dp),
                            transitionSpec = Motion.swap(), contentAlignment = Alignment.Center) { data ->
                            if (data.shares.isEmpty()) EmptyState(Icons.Outlined.DonutSmall, "当前范围暂无支出")
                            else ExpenseRing(data)
                        }
                    }
                }
            }
            if (summary.shares.isNotEmpty()) item(key = "shareDetails") {
                Panel(Modifier.ledgerItem(this)) {
                    Column(Modifier.padding(AppSpacing.wide), verticalArrangement = Arrangement.spacedBy(AppSpacing.page)) {
                        SectionTitle("支出分类")
                        summary.shares.forEach { (label, cents) ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AppSpacing.gap)) {
                                val category = categories.firstOrNull { it.name == label } ?: other("expense")
                                Symbol(category.vector(), category.tint(), AppSpacing.large)
                                Text(label, Modifier.weight(1f))
                                Text(String.format(Locale.ROOT, "%.1f%%", 100f * cents / summary.expense), color = muted, style = fonts.body2)
                                Text("¥" + money(cents), style = amountStyle)
                            }
                        }
                    }
                }
            }
        }
        Header("收支统计", layer, list, collapse) {
            Period.entries.forEach { p ->
                if (p == Period.Custom) Trigger(p.label, null, nav, Sheet.Range(true), nav.period == p)
                else HyperChip(p.label, active = nav.period == p) { nav.period = p }
            }
        }
    }
}

@Composable
private fun ExpenseRing(data: Totals) {
    // Each side of the transition owns its category list, including during rapid filter changes.
    val palette = data.shares.map { (name, _) ->
        (categories.firstOrNull { it.name == name } ?: other("expense")).tint()
    }
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(168.dp)) {
            var start = -90f
            data.shares.forEachIndexed { index, (_, value) ->
                val sweep = 360f * value / data.expense
                val gap = if (palette.size > 1) minOf(2f, sweep * .15f) else 0f
                drawArc(palette[index], start + gap / 2, sweep - gap, false,
                    style = Stroke(AppSpacing.wide.toPx()))
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("总支出", style = fonts.footnote1, color = muted)
            Text("¥" + money(data.expense), style = amountStyle)
        }
    }
}
