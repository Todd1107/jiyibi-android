package com.example.accounting_app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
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

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.pager.*
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import com.example.accounting_app.TransactionDatabase.Action

enum class Screen(val title: String) {
    Home("账单"), Trash("最近删除"), Ocr("OCR 设置"), Notifications("通知读取设置"), About("关于"), Inbox("待确认账单")
}
sealed interface Sheet {
    data object More : Sheet
    data object New : Sheet
    data class Edit(val existing: Entry? = null, val candidate: ImportCandidate? = null) : Sheet
    data class Range(val stats: Boolean) : Sheet
    data class Confirm(val action: Action, val ids: Set<String>) : Sheet
}
class Navigation {
    var page by mutableStateOf(Screen.Home)
    var moreBounds by mutableStateOf(Rect.Zero)
    var addBounds by mutableStateOf(Rect.Zero)
    var drawer by mutableStateOf(false)
    var selected by mutableStateOf(emptySet<String>())
    var filter by mutableStateOf("全部")
    var query by mutableStateOf("")
    var searching by mutableStateOf(false)
    var range by mutableStateOf<Dates?>(null)
    var period by mutableStateOf(Period.Month)
    var custom by mutableStateOf<Dates?>(null)
    var sheet by mutableStateOf<Sheet?>(null, referentialEqualityPolicy())
        private set
    var closing by mutableStateOf(false)
        private set
    var returnDrawer = false
    fun toggle(id: String) { selected = if (id in selected) selected - id else selected + id }
    fun open(item: Sheet) {
        closing = false
        sheet = item
    }
    fun dismissed(item: Sheet) {
        if (sheet === item && closing) {
            sheet = null
            closing = false
        }
    }
    fun back() {
        when {
            sheet != null -> closing = true
            drawer -> drawer = false
            selected.isNotEmpty() && page in listOf(Screen.Home, Screen.Trash) -> selected = emptySet()
            page != Screen.Home -> {
                page = Screen.Home
                drawer = returnDrawer
                returnDrawer = false
            }
            searching -> { searching = false; query = "" }
        }
    }
}

@Composable
fun LedgerApp(model: LedgerModel, pick: (Boolean) -> Unit) {
    val nav = remember { Navigation() }
    val pager = rememberPagerState { 2 }
    val bills = rememberLazyListState()
    val stats = rememberLazyListState()
    val billSurface = titleCollapse(bills, true)
    val statsSurface = titleCollapse(stats, false)
    val editorBlur = animateDpAsState(
        if (nav.sheet == Sheet.New && !nav.closing) AppSpacing.xs else 0.dp, Motion.settle()
    )
    val focus = LocalFocusManager.current
    val layer = rememberGraphicsLayer()
    val overlay = nav.drawer || nav.sheet != null
    val blurPage = nav.drawer || (!nav.closing && (nav.sheet is Sheet.Range || nav.sheet is Sheet.Edit))
    val blurred by animateDpAsState(if (blurPage) AppSpacing.gap else 0.dp, Motion.settle())
    BackHandler(overlay || nav.selected.isNotEmpty() || nav.searching || nav.page != Screen.Home) {
        if (!model.saving && !model.scanning) nav.back()
    }

    LaunchedEffect(model.scanned) {
        val items = model.scanned
        if (items.isNotEmpty()) {
            val editing = (nav.sheet as? Sheet.Edit)?.existing
            if (items.size == 1) nav.open(Sheet.Edit(editing, items.first()))
            else {
                if (nav.sheet != null) nav.back()
                nav.selected = emptySet()
                nav.page = Screen.Inbox
            }
            nav.drawer = false
            model.scanned = emptyList()
        }
    }
    LaunchedEffect(overlay) { if (overlay) focus.clearFocus() }
    Box(Modifier.fillMaxSize().background(scheme.surface)) {
        Box(Modifier.fillMaxSize().blur(blurred)) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                val radius = editorBlur.value.toPx()
                renderEffect = if (android.os.Build.VERSION.SDK_INT >= 31 && radius >= 1f)
                    BlurEffect(radius, radius, TileMode.Clamp) else null
            }) {
            Box(Modifier.fillMaxSize().capture(layer)) {
                HorizontalPager(pager, modifier = Modifier.fillMaxSize(),
                    flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = Motion.paging),
                    beyondViewportPageCount = 1,
                    userScrollEnabled = nav.page == Screen.Home && nav.selected.isEmpty() && !nav.searching) { index ->
                    if (index == 0) Bills(model, nav, list = bills, collapse = billSurface)
                    else Statistics(model.entries, nav, stats, statsSurface)
                }
                AnimatedContent(nav.page, transitionSpec = {
                    ((if (targetState == Screen.Home) EnterTransition.None else Motion.screenIn) togetherWith
                        (if (initialState == Screen.Home) ExitTransition.None else Motion.screenOut)).using(null)
                }) { page ->
                    when (page) {
                        Screen.Home -> Spacer(Modifier.fillMaxSize())
                        Screen.Trash -> Bills(model, nav, true)
                        else -> Settings(model, nav, page)
                    }
                }
            }
            if (nav.page == Screen.Home) {
                val surface: () -> Float = {
                    val fraction = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                    billSurface() * (1f - fraction) + statsSurface() * fraction
                }
                CompositionLocalProvider(LocalHeaderSurface provides surface) {
                val showFilter by remember {
                    derivedStateOf { pager.currentPage + pager.currentPageOffsetFraction < 1f }
                }
                if (showFilter && !nav.searching && nav.selected.isEmpty()) {
                    Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().height(56.dp)
                        .padding(end = menuInset + chipHeight + AppSpacing.gap)
                        .graphicsLayer {
                            alpha = (1f - pager.currentPage - pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                        }, contentAlignment = Alignment.Center) {
                        if (nav.range != null) HyperChip("清除筛选", active = true, icon = MiuixIcons.Filter) {
                            nav.range = null
                        } else Trigger("筛选", MiuixIcons.Filter, nav, Sheet.Range(false))
                    }
                }
                Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().height(56.dp)
                    .padding(end = menuInset), contentAlignment = Alignment.Center) {
                    HyperChip("更多", modifier = Modifier.onGloballyPositioned { nav.moreBounds = it.boundsInRoot() }
                        .alpha(if (nav.sheet == Sheet.More) 0f else 1f), icon = MiuixIcons.More) { nav.open(Sheet.More) }
                }
            }
                }
            }
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = navGap)) {
                val showSelection = nav.selected.isNotEmpty() && (nav.page == Screen.Home || nav.page == Screen.Trash)
                androidx.compose.animation.AnimatedVisibility(showSelection, enter = Motion.enter, exit = Motion.exit) {
                    SelectionBar(model, nav, layer)
                }
                androidx.compose.animation.AnimatedVisibility(!showSelection && nav.page == Screen.Home && !nav.searching,
                    enter = Motion.enter, exit = Motion.exit) {
                    NavigationBar(nav, layer, pager)
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(nav.drawer,
            enter = fadeIn(Motion.settle()), exit = fadeOut(Motion.settle())) {
            Box(Modifier.fillMaxSize().background(scheme.windowDimming)
                .clickable(interactionSource = null, indication = null) { nav.drawer = false })
        }
        AnimatedVisibility(nav.drawer, enter = Motion.drawerIn, exit = Motion.drawerOut) {
            CategoryDrawer(model.entries, nav)
        }
        LedgerOverlay(model, nav, layer, pick)
    }
}


@Composable
private fun SelectionBar(model: LedgerModel, nav: Navigation, layer: GraphicsLayer) {
    val trash = nav.page == Screen.Trash
    val ids = nav.selected
    Box(Modifier.fillMaxWidth(.68f).height(navHeight).floatingSurface()) {
        Frost(layer, Modifier.matchParentSize())
        Row {
            listOf(true, false).forEach { first ->
                val label = if (first) { if (trash) "恢复" else "编辑" } else if (trash) "永久删除" else "删除"
                Box(Modifier.weight(1f).fillMaxHeight().press {
                    when {
                        trash -> nav.open(Sheet.Confirm(if (first) Action.Restore else Action.Erase, ids))
                        !first -> model.change(ids, Action.Trash) {
                            nav.selected = emptySet()
                            model.message("已删除 " + ids.size + " 项")
                        }
                        ids.size != 1 -> model.message("请选择一条账单进行编辑")
                        else -> model.entries.find { it.id in ids }?.let { nav.open(Sheet.Edit(it)) }
                    }
                }, contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(if (!first) MiuixIcons.Delete else if (trash) MiuixIcons.Undo else MiuixIcons.Edit, null)
                        Text(label, style = fonts.footnote2, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
fun Bills(model: LedgerModel, nav: Navigation, trash: Boolean = false, list: LazyListState = rememberLazyListState(),
          collapse: () -> Float = titleCollapse(list, !trash)) {
    val layer = rememberGraphicsLayer()
    val rows = remember(model.entries, nav.filter, nav.range, nav.query) {
        if (trash) model.entries.filter { it.deletedAt != null }.sortedByDescending { it.deletedAt }
        else model.entries.filter { it.matches(nav.filter, nav.query, nav.range) }
    }
    val selected = nav.selected
    val title = if (selected.isNotEmpty()) "已选中 " + selected.size + " 项" else if (trash) "最近删除" else "账单"
    val search = nav.searching && !trash && selected.isEmpty()
    val inboxCount = model.candidates.size
    val focus = LocalFocusManager.current
    LaunchedEffect(nav.query) { if (nav.query.isNotEmpty() && !trash) list.scrollToItem(0) }
    LaunchedEffect(selected.isNotEmpty()) { if (selected.isNotEmpty()) focus.clearFocus() }
    Box(Modifier.fillMaxSize().background(scheme.surface)) {
        LazyColumn(Modifier.fillMaxSize().then(if (search) Modifier.imePadding() else Modifier).capture(layer), state = list,
            contentPadding = PaddingValues(start = AppSpacing.page, end = AppSpacing.page,
                top = headerInset(!trash), bottom = bottomInset + navHeight + AppSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.gap)) {
            if (!trash && !search && inboxCount > 0) item(key = "inbox") {
                Panel(Modifier.ledgerItem(this).press { nav.page = Screen.Inbox; nav.selected = emptySet() }) {
                    Row(Modifier.padding(AppSpacing.page), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Inbox, null)
                        Text("待确认账单 · $inboxCount", Modifier.weight(1f).padding(start = AppSpacing.gap))
                        Icon(Icons.Outlined.ChevronRight, null, tint = muted)
                    }
                }
            }
            if (rows.isEmpty()) item {
                val text = when {
                    model.loadError -> "读取失败，点按重试"
                    trash -> "最近删除为空"
                    search -> "未找到相关账单"
                    nav.range != null -> "当前时间段暂无账单"
                    nav.filter != "全部" -> "当前分类暂无账单"
                    else -> "暂无账单"
                }
                Box(if (model.loadError) Modifier.press { model.reload() } else Modifier) {
                    EmptyState(when {
                        trash -> MiuixIcons.Delete
                        search -> MiuixIcons.Search
                        else -> MiuixIcons.Notes
                    }, text, if (text == "暂无账单") "轻点下方的 + 记一笔" else null)
                }
            }
            items(rows, key = { it.id }) { item ->
                val checked = item.id in selected
                Panel(Modifier.ledgerItem(this)
                    .combinedClickable(interactionSource = null, indication = Motion.row, onLongClick = { nav.toggle(item.id) }) {
                        if (trash || selected.isNotEmpty()) nav.toggle(item.id)
                        else nav.open(Sheet.Edit(item))
                    }, checked) {
                    Row(Modifier.padding(horizontal = AppSpacing.page, vertical = AppSpacing.page + AppSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.gap)) {
                        Symbol(item.category.vector(), item.category.tint())
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                            Text(item.note.ifBlank { item.category.name }, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val detail = when {
                                item.deletedAt != null -> " · 剩余 " +
                                    (7 - (System.currentTimeMillis() - item.deletedAt) / 86400000L).coerceIn(0,7) + " 天"
                                item.pending -> " · 待确认"
                                else -> ""
                            }
                            Text(item.category.name + detail, color = muted, style = fonts.footnote1)
                        }
                        Column(Modifier.widthIn(max = 168.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                            Text((if (item.income) "+¥" else "-¥") + money(item.cents),
                                color = if (item.income) scheme.error else expenseColor,
                                style = amountStyle, maxLines = 1,
                                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                                    minFontSize = fonts.footnote2.fontSize, maxFontSize = amountStyle.fontSize))
                            Text(item.date.displayDate(), color = muted, style = fonts.footnote1)
                        }
                        androidx.compose.animation.AnimatedVisibility(selected.isNotEmpty(),
                            enter = Motion.selectIn, exit = Motion.selectOut) {
                            Checkbox(
                                state = ToggleableState(checked), onClick = null,
                                modifier = Modifier.semantics { stateDescription = if (checked) "已选中" else "未选中" }
                                    .then(if (checked) Modifier else Modifier.border(1.5.dp, muted.copy(.6f), CircleShape)),
                                colors = CheckboxDefaults.checkboxColors(
                                    checkedBackgroundColor = scheme.secondaryContainer,
                                    uncheckedBackgroundColor = Color.Transparent))
                        }
                    }
                }
            }
        }
        Header(title, layer, list, collapse, leading = if (!trash && selected.isEmpty()) null else ({
            if (selected.isNotEmpty()) HyperChip("取消", icon = MiuixIcons.Close) { nav.selected = emptySet() }
            else if (trash) HyperChip("返回分类管理", icon = MiuixIcons.Back) { nav.back() }
        }), actions = {
            when {
                selected.isNotEmpty() -> {
                    val ids = rows.map { it.id }.toSet()
                    HyperChip("全选", active = selected == ids, icon = MiuixIcons.SelectAll) {
                        nav.selected = if (selected == ids) emptySet() else ids
                    }
                }
                trash -> Unit
                search -> HyperChip("关闭搜索", icon = MiuixIcons.Close) { nav.back() }
                else -> Spacer(Modifier.width(chipHeight))
            }
            if (!trash) Spacer(Modifier.width(chipHeight))
        }, search = if (trash) null else ({ Search(nav, selected.isEmpty()) }), searchActive = search) {
            if (trash) {
                if (rows.isNotEmpty() && selected.isEmpty()) {
                    val ids = rows.map { it.id }.toSet()
                    Trigger("全部恢复", null, nav, Sheet.Confirm(Action.Restore, ids))
                    Trigger("全部删除", null, nav, Sheet.Confirm(Action.Erase, ids))
                } else Text("删除的账单保留 7 天", color = muted)
            } else {
                HyperChip("分类管理", icon = MiuixIcons.Folder) { nav.drawer = true }
                filters.forEach { name ->
                    HyperChip(name, active = nav.filter == name) { nav.filter = name; nav.selected = emptySet() }
                }
            }
        }
    }
}

val filters = listOf("全部") + categories.filter { it.type == "expense" }.map { it.name } + "收入"

@Composable
fun Trigger(label: String, icon: ImageVector?, nav: Navigation, target: Sheet, active: Boolean = false) {
    HyperChip(label, active = active, icon = icon) { nav.open(target) }
}
