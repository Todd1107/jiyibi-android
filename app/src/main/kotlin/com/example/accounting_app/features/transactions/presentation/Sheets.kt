package com.example.accounting_app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import top.yukonga.miuix.kmp.basic.*

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import top.yukonga.miuix.kmp.extra.WindowBottomSheet
import top.yukonga.miuix.kmp.extra.WindowDialog
import androidx.compose.foundation.text.KeyboardOptions
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import com.example.accounting_app.TransactionDatabase.Action
import java.time.LocalDate
import java.time.YearMonth
import androidx.compose.ui.graphics.layer.GraphicsLayer
import top.yukonga.miuix.kmp.theme.miuixShape
import androidx.compose.ui.text.style.TextAlign

/** Keep the overlay alive until the corresponding exit animation finishes. */
@Composable
fun LedgerOverlay(model: LedgerModel, nav: Navigation, layer: GraphicsLayer, pick: (Boolean) -> Unit) {
    val sheet = nav.sheet
    if (sheet != null) {
        val dismiss = { if (nav.sheet === sheet && !model.saving) nav.back() }
        val finished = { nav.dismissed(sheet) }
        when (sheet) {
            Sheet.More -> AnchoredPanel(nav, layer, sheet, dismiss) {
                MoreMenu { if (!nav.closing) { nav.page = it; nav.back() } }
            }
            Sheet.New -> AnchoredPanel(nav, layer, sheet, dismiss) {
                Editor(model, nav, remember { Sheet.Edit() }, pick, compact = true)
            }
            is Sheet.Confirm -> WindowDialog(
                show = !nav.closing, backgroundColor = Color.Transparent,
                outsideMargin = DpSize(AppSpacing.gap, maxOf(AppSpacing.sm, AppSpacing.large - bottomInset)),
                insideMargin = DpSize.Zero,
                onDismissRequest = dismiss, onDismissFinished = finished
            ) { Confirmation(model, nav, sheet) }
            else -> WindowBottomSheet(
                show = !nav.closing,
                modifier = Modifier.fillMaxHeight(.7f),
                backgroundColor = scheme.surface, cornerRadius = AppRadius.sheet,
                insideMargin = DpSize(AppSpacing.page, AppSpacing.sm),
                allowDismiss = !model.saving && !model.scanning,
                onDismissRequest = dismiss, onDismissFinished = finished
            ) {
                Box(Modifier.fillMaxSize().navigationBarsPadding()) {
                    when (sheet) {
                        is Sheet.Edit -> key(sheet) { Editor(model, nav, sheet, pick) }
                        is Sheet.Range -> DateRange(nav, sheet.stats)
                    }
                }
            }
        }
    }
    WindowDialog(show = model.scanning, backgroundColor = scheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.page),
            verticalAlignment = Alignment.CenterVertically) {
            InfiniteProgressIndicator(size = AppSpacing.wide, color = scheme.primary)
            Text("正在本地识别…")
        }
    }
}

@Composable
fun SheetTitle(label: String, nav: Navigation, icons: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        Text(label, Modifier.weight(1f), style = fonts.title2, fontWeight = FontWeight.Medium)
        icons()
        HyperChip("关闭", icon = MiuixIcons.Close) { nav.back() }
    }
}

@Composable
fun Editor(model: LedgerModel, nav: Navigation, sheet: Sheet.Edit, pick: (Boolean) -> Unit, compact: Boolean = false) {
    val original = sheet.existing
    val candidate = sheet.candidate
    val draft = candidate?.draft() ?: original
    var value by remember { mutableStateOf(draft?.let { money(it.cents) }.orEmpty()) }
    var note by remember { mutableStateOf(draft?.note.orEmpty()) }
    var selected by remember { mutableStateOf(draft?.category ?: categories.first()) }
    var invalid by remember { mutableStateOf(false) }
    val gap = if (compact) AppSpacing.sm else AppSpacing.gap
    val field = if (compact) scheme.surface else scheme.surfaceContainer
    Column(Modifier.fillMaxSize().padding(if (compact) AppSpacing.page else 0.dp),
        verticalArrangement = Arrangement.spacedBy(gap)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(gap)) {
            if (!compact) SheetTitle(if (original != null) "编辑账单" else if (candidate != null) "确认账单" else "记一笔", nav) {
                if (candidate == null) {
                    if (model.camera) HyperChip("拍照识别", icon = MiuixIcons.Scan) { pick(true) }
                    if (model.gallery) HyperChip("从相册选择", icon = MiuixIcons.Album) { pick(false) }
                }
            }
            if (candidate != null) {
                Text(candidate.occurredAt.displayDate() + " · " + candidate.evidence.ifEmpty { candidate.sourcePackage },
                    style = fonts.body2, color = muted)
                val similar = model.candidates.any { it.id != candidate.id && it.amountInCents == candidate.amountInCents &&
                    it.type == candidate.type && kotlin.math.abs(it.occurredAt - candidate.occurredAt) < 120000L }
                if (similar || model.entries.any { it.id != original?.id && it.deletedAt == null && it.cents == candidate.amountInCents &&
                        it.category.type == candidate.type && kotlin.math.abs(it.date - candidate.occurredAt) < 120000L })
                    Text("已有相近时间的同额账单，请检查是否重复", color = scheme.error, style = fonts.body2)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TabRowWithContour(
                        tabs = listOf("支出", "收入"), selectedTabIndex = if (selected.type == "income") 1 else 0,
                        onTabSelected = { index ->
                            val type = if (index == 0) "expense" else "income"
                            if (type != selected.type) selected = categories.first { it.type == type }
                        },
                        height = if (compact) chipHeight else chipHeight + AppSpacing.sm, maxWidth = Dp.Infinity,
                        cornerRadius = chipHeight / 2, colors = TabRowDefaults.tabRowColors(
                            backgroundColor = scheme.surfaceContainerHigh, contentColor = muted,
                            selectedBackgroundColor = scheme.surfaceContainer, selectedContentColor = scheme.onSurface
                        )
                    )
                }
                if (compact && model.camera) MotionIconButton({ pick(true) }) { Icon(MiuixIcons.Scan, "拍照识别") }
                if (compact && model.gallery) MotionIconButton({ pick(false) }) { Icon(MiuixIcons.Album, "从相册选择") }
            }
            Box(contentAlignment = Alignment.CenterStart) {
                TextField(value, { value = it.replace('，', '.').replace(',', '.'); invalid = false },
                    Modifier.fillMaxWidth(), singleLine = true, label = "", useLabelAsPlaceholder = true,
                    cornerRadius = AppRadius.card, borderColor = scheme.secondaryContainer,
                    leadingIcon = { Text("¥", Modifier.padding(start = AppSpacing.page, end = AppSpacing.sm), style = fonts.title2, color = if (selected.type == "income") scheme.error else expenseColor) },
                    textStyle = inputAmountStyle.copy(color = if (selected.type == "income") scheme.error else expenseColor),
                    insideMargin = if (compact) DpSize(AppSpacing.page, AppSpacing.sm) else TextFieldDefaults.InsideMargin,
                    labelColor = muted, backgroundColor = field,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (value.isEmpty()) Text("0.00", Modifier.padding(start = chipHeight + AppSpacing.xs),
                    style = inputAmountStyle, color = muted.copy(.62f))
            }
            AnimatedVisibility(invalid, enter = Motion.enter, exit = Motion.exit) {
                Text(if (value.isBlank() || value.toBigDecimalOrNull()?.signum() != 1) "金额必须大于 0"
                    else "请填写有效金额，最多两位小数", color = scheme.error, style = fonts.body2)
            }
            if (!compact) Row(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.xs),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                SectionTitle("分类")
                Text(selected.name, color = muted, style = fonts.body2)
            }
            categories.filter { it.type == selected.type }.chunked(4).forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    group.forEach { category ->
                        val active = category.id == selected.id
                        val ink by animateColorAsState(if (active) scheme.onSecondaryContainer else scheme.onSurface, Motion.settle())
                        val tile by animateColorAsState(
                            if (active) scheme.secondaryContainer else field, Motion.settle())
                        Column(Modifier.weight(1f).press { selected = category }
                            .background(tile, RoundedCornerShape(AppRadius.field))
                            .padding(vertical = if (compact) AppSpacing.xs else AppSpacing.gap), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                            Icon(category.vector(), null, Modifier.size(if (compact) 20.dp else AppSpacing.wide), tint = if (active) ink else category.tint())
                            Text(category.name, color = ink, style = if (compact) fonts.footnote1 else fonts.body2)
                        }
                    }
                }
            }
            if (!compact) TextField(note, { note = it }, Modifier.fillMaxWidth(), backgroundColor = scheme.surfaceContainer,
                cornerRadius = AppRadius.card, borderColor = scheme.secondaryContainer,
                labelColor = muted, label = "添加备注", useLabelAsPlaceholder = true, maxLines = 3,
                leadingIcon = { Icon(MiuixIcons.Edit, null, Modifier.padding(horizontal = AppSpacing.page), muted) })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            if (compact) TextField(note, { note = it }, Modifier.weight(1f), singleLine = true,
                backgroundColor = field, cornerRadius = AppRadius.card, borderColor = scheme.primary,
                insideMargin = DpSize(AppSpacing.gap, AppSpacing.sm),
                labelColor = muted, label = "添加备注", useLabelAsPlaceholder = true)
            ActionButton(if (candidate != null) "确认入账" else "保存", if (compact) Modifier.width(96.dp) else Modifier.fillMaxWidth(), enabled = !model.saving && !nav.closing) {
                val cents = parseCents(value)
                if (cents == null) invalid = true else if (!nav.closing) {
                    val base = original ?: draft ?: Entry(cents = cents, note = note, category = selected)
                    model.save(base.copy(cents = cents, note = note.trim(), category = selected, pending = false),
                        original, candidate) {
                        nav.selected = emptySet()
                        if (nav.sheet === sheet || (compact && nav.sheet == Sheet.New)) nav.back()
                    }
                }
            }
        }
    }
}

@Composable
fun Search(nav: Navigation, enabled: Boolean) {
    val focus = LocalFocusManager.current
    InputField(
        query = nav.query, onQueryChange = { nav.query = it },
        onSearch = { focus.clearFocus() },
        expanded = nav.searching && enabled, onExpandedChange = { nav.searching = it },
        modifier = Modifier.fillMaxWidth().height(48.dp), enabled = enabled,
        label = "搜索", textStyle = fonts.main.copy(fontWeight = FontWeight.Normal),
        leadingIcon = {
            Icon(MiuixIcons.Search, null, Modifier.padding(start = AppSpacing.page, end = AppSpacing.sm)
                .size(AppSpacing.wide), tint = scheme.onSurfaceContainerHigh)
        },
        trailingIcon = {
            if (nav.query.isNotEmpty()) MotionIconButton({ nav.query = "" }) {
                Icon(MiuixIcons.Clear, "清除搜索", tint = muted)
            }
        }
    )
}

@Composable
fun Confirmation(model: LedgerModel, nav: Navigation, confirm: Sheet.Confirm) {
    val erase = confirm.action == Action.Erase
    val verb = if (erase) "删除" else "恢复"
    Column(Modifier.fillMaxWidth().clip(miuixShape(AppRadius.confirmation)).background(scheme.surfaceContainer)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = AppSpacing.wide).padding(top = 20.dp, bottom = AppSpacing.wide),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("${verb}账单？", style = fonts.main, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(AppSpacing.page))
        Text("确认${if (erase) "永久" else ""}${verb}所选的${confirm.ids.size}条账单？",
            style = fonts.body1, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.gap)) {
            val button = Modifier.weight(1f).height(48.dp)
            val enabled = !model.saving && !nav.closing
            TextButton("取消", { nav.back() }, button, enabled, cornerRadius = AppRadius.field)
            TextButton(verb, {
                model.change(confirm.ids, confirm.action) {
                    nav.selected = emptySet()
                    if (nav.sheet === confirm) nav.back()
                }
            }, button, enabled, cornerRadius = AppRadius.field,
                colors = ButtonDefaults.textButtonColors(textColor = if (erase) scheme.error else expenseColor))
        }
    }
}

@Composable
fun DateRange(nav: Navigation, stats: Boolean) {
    val initial = if (stats) nav.custom else nav.range
    var start by remember { mutableStateOf(initial?.first) }
    var end by remember { mutableStateOf(initial?.last) }
    var month by remember { mutableStateOf(YearMonth.from(start ?: LocalDate.now())) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.gap)) {
        SheetTitle(if (stats) "自定义时间" else "筛选日期", nav)
        Text(listOfNotNull(start, end).joinToString("  至  ").ifEmpty { "选择开始和结束日期" }, color = muted, style = fonts.body2)
        Panel {
            Column(Modifier.padding(AppSpacing.gap)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    HyperChip("上个月", icon = MiuixIcons.ChevronBackward) { month = month.minusMonths(1) }
                    AnimatedContent(month, transitionSpec = Motion.swap()) {
                        SectionTitle(it.year.toString() + " 年 " + it.monthValue + " 月")
                    }
                    HyperChip("下个月", icon = MiuixIcons.ChevronForward) { month = month.plusMonths(1) }
                }
                val first = month.atDay(1).dayOfWeek.value - 1
                for (week in -1..((first + month.lengthOfMonth() - 1) / 7)) {
                    Row {
                        repeat(7) { day ->
                            val number = week * 7 + day - first + 1
                            val date = if (number in 1..month.lengthOfMonth()) month.atDay(number) else null
                            val active = date != null && (date == start || date == end)
                            val inside = date != null && start != null && end != null && date in start!!..end!!
                            val color by animateColorAsState(when {
                                active -> scheme.secondaryContainer
                                inside -> scheme.secondaryContainer.copy(.24f)
                                else -> scheme.secondaryContainer.copy(0f)
                            }, Motion.settle())
                            val action = if (date == null) Modifier else Modifier.press {
                                when {
                                    start == null || end != null -> { start = date; end = null }
                                    date < start!! -> { end = start; start = date }
                                    else -> end = date
                                }
                            }
                            Box(Modifier.weight(1f).aspectRatio(1f).then(action).background(color, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Text(if (week == -1) "一二三四五六日"[day].toString() else date?.dayOfMonth?.toString().orEmpty(),
                                    style = fonts.body2, color = if (active) scheme.onSecondaryContainer else scheme.onSurface)
                            }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.gap)) {
            ActionButton("应用", Modifier.weight(1f), enabled = start != null) {
                val dates = Dates(start!!, end ?: start!!)
                if (stats) { nav.custom = dates; nav.period = Period.Custom } else nav.range = dates
                nav.back()
            }
        }
    }
}
