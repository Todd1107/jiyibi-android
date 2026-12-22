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

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.extra.SuperArrow

@Composable
fun CategoryDrawer(entries: List<Entry>, nav: Navigation) {
    val active = entries.filter { it.deletedAt == null }
    val shape = RoundedCornerShape(AppRadius.sheet)
    Column(Modifier.fillMaxHeight().fillMaxWidth(.87f).systemBarsPadding()
        .padding(start = AppSpacing.page, top = AppSpacing.sm, bottom = AppSpacing.sm)
        .clip(shape).background(scheme.surfaceContainer).edge(shape)
        .clickable(null, null) {}.padding(AppSpacing.gap)) {
        MotionIconButton({ nav.drawer = false }) {
            Icon(MiuixIcons.Close, "关闭")
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(top = AppSpacing.sm)) {
            (listOf("全部", "最近删除") + filters.drop(1)).forEach { label ->
                if (label == filters[1]) HorizontalDivider(Modifier.padding(horizontal = AppSpacing.page,
                    vertical = AppSpacing.gap), color = scheme.onSurface.copy(.10f))
                val count = when (label) {
                    "最近删除" -> entries.size - active.size
                    "收入" -> active.count { it.income }
                    "全部" -> active.size
                    else -> active.count { it.category.name == label }
                }
                val icon = when (label) {
                    "最近删除" -> MiuixIcons.Delete
                    "全部" -> MiuixIcons.Notes
                    else -> MiuixIcons.Folder
                }
                Row(Modifier.fillMaxWidth().background(if (nav.filter == label) scheme.surface else Color.Transparent,
                    RoundedCornerShape(AppRadius.field)).press {
                        nav.drawer = false
                        nav.selected = emptySet()
                        if (label == "最近删除") { nav.returnDrawer = true; nav.page = Screen.Trash }
                        else nav.filter = label
                    }.padding(AppSpacing.page), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.page)) {
                    Icon(icon, null)
                    Text(if (label == "全部") "全部内容" else label, Modifier.weight(1f))
                    Text(count.toString(), style = fonts.body1, color = muted)
                }
            }
        }
    }
}

@Composable
fun MoreMenu(select: (Screen) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
        .padding(vertical = AppSpacing.sm)) {
        listOf(
            Triple(Screen.Ocr, MiuixIcons.Scan, "拍照与相册"),
            Triple(Screen.Notifications, MiuixIcons.Messages, "应用与后台权限"),
            Triple(Screen.Inbox, MiuixIcons.Notes, "识别与通知"),
            Triple(Screen.About, MiuixIcons.Info, "")
        ).forEach { (page, icon, summary) ->
            Row(Modifier.fillMaxWidth().heightIn(min = if (summary.isEmpty()) 44.dp else 58.dp)
                .press { select(page) }.padding(horizontal = AppSpacing.page),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                Icon(icon, null, Modifier.size(AppSpacing.wide))
                Column(Modifier.weight(1f)) {
                    Text(page.title, style = fonts.body1, fontWeight = FontWeight.Medium, maxLines = 1,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                            minFontSize = fonts.footnote2.fontSize, maxFontSize = fonts.body1.fontSize))
                    if (summary.isNotEmpty()) Text(summary, style = fonts.footnote1, color = muted)
                }
                if (summary.isNotEmpty()) Icon(MiuixIcons.ChevronForward, null, Modifier.size(AppSpacing.page), tint = muted)
            }
        }
    }
}

@Composable
private fun GroupLabel(title: String) {
    Text(title, Modifier.padding(start = AppSpacing.page, top = AppSpacing.sm), style = fonts.body2,
        fontWeight = FontWeight.Medium, color = muted)
}

@Composable
fun Settings(model: LedgerModel, nav: Navigation, page: Screen) {
    val notices = if (page == Screen.About) rememberNotices() else emptyList()
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(page) { mutableStateOf(false) }
    val (featured, other) = remember(notices) {
        val projects = setOf("compose-miuix-ui/miuix", "PaddlePaddle/PaddleOCR", "benyshen/realtime-ocr-android",
            "microsoft/onnxruntime", "opencv/opencv")
        notices.partition { it.url.removePrefix("https://github.com/") in projects }
    }
    val settings = model.settings
    val paymentApps = listOf("微信" to "com.tencent.mm", "支付宝" to "com.eg.android.AlipayGphone",
        "云闪付" to "com.unionpay")
    val candidates = model.candidates.filter {
        page == Screen.Inbox || (page == Screen.Notifications && it.source == Source.notification) ||
            (page == Screen.Ocr && it.source != Source.notification)
    }
    Column(Modifier.fillMaxSize().background(scheme.surface).clickable(null, null) {}.systemBarsPadding().padding(horizontal = AppSpacing.page)) {
        MotionIconButton(nav::back) {
            Icon(MiuixIcons.Back, "返回")
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(AppSpacing.gap),
            contentPadding = PaddingValues(vertical = AppSpacing.page)) {
            item {
                Text(page.title, Modifier.padding(bottom = AppSpacing.sm), style = fonts.title1,
                    fontWeight = FontWeight.Medium)
            }
            when (page) {
                Screen.Ocr -> item {
                    Panel {
                        SuperSwitch(model.camera, { model.visibility(true, it) }, "拍照识别入口", summary = "记账时调用系统相机",
                            startAction = { Icon(MiuixIcons.Scan, null, Modifier.padding(end = AppSpacing.page)) })
                        SuperSwitch(model.gallery, { model.visibility(false, it) }, "相册识别入口", summary = "使用系统图片选择器",
                            startAction = { Icon(MiuixIcons.Album, null, Modifier.padding(end = AppSpacing.page)) })
                    }
                    Text("可从相册分享付款截图或小票。图片在本机识别，处理后删除临时副本。",
                        Modifier.padding(AppSpacing.page), color = muted, style = fonts.body2)
                }
                Screen.Notifications -> {
                    item {
                        val connected by PaymentNotificationListenerService.connected.collectAsState()
                        val result by PaymentNotificationListenerService.result.collectAsState()
                        val status = when {
                            !model.access -> "请先授予系统通知使用权，再开启通知读取"
                            !model.enabled -> "通知读取已关闭"
                            model.allowed.isEmpty() -> "请在下方至少选择一个支付应用"
                            !connected -> "服务未连接，点按重试"
                            !model.background -> "已连接，仅在记一笔前台接收。切到支付应用前请按需开启后台运行"
                            else -> "已连接。识别成功后请在下方核对，确认后计入账单"
                        }
                        Panel {
                            SuperSwitch(model.enabled, {
                                if (it && !model.access) settings.openSystemAccessSettings()
                                else {
                                    settings.enabled = it
                                    model.enabled = it
                                    PaymentNotificationListenerService.result.value = null
                                    if (it) PaymentNotificationListenerService.sync(model.getApplication())
                                }
                            }, "通知读取", summary = "仅处理已选应用，系统授权后需单独开启")
                            SuperSwitch(model.background, { settings.backgroundEnabled = it; model.background = it },
                                "允许后台运行", summary = "关闭时仅在应用前台处理")
                            SuperArrow("系统通知使用权", summary = if (model.access) "已授权，点按可撤销" else "未授权，前往系统设置",
                                onClick = settings::openSystemAccessSettings)
                        }
                        val retry = if (!connected && model.enabled && model.access)
                            Modifier.press { PaymentNotificationListenerService.reconnect(model.getApplication()) }
                        else Modifier
                        Text(status, retry.padding(AppSpacing.page), style = fonts.body2, color = muted)
                        if (model.enabled && model.access && connected && model.allowed.isNotEmpty()) {
                            Text("打开应用或重新连接时自动补读通知栏中已选应用的支付通知，重复记录会跳过。",
                                Modifier.padding(horizontal = AppSpacing.page), style = fonts.body2, color = muted)
                        }
                        if (model.enabled && model.access && connected && result != null) {
                            Text("最近一次 · " + result, Modifier.padding(horizontal = AppSpacing.page), style = fonts.body2, color = muted)
                        }
                    }
                    item { GroupLabel("允许读取的应用") }
                    item {
                        Panel {
                            paymentApps.forEach { (title, pkg) ->
                                SuperSwitch(pkg in model.allowed, {
                                    model.allowed = if (it) model.allowed + pkg else model.allowed - pkg
                                    settings.setAllowedPackages(model.allowed)
                                    if (it && model.enabled) PaymentNotificationListenerService.sync(model.getApplication())
                                }, title)
                            }
                        }
                    }
                }
                Screen.About -> item {
                    Panel {
                        Column(Modifier.padding(AppSpacing.wide), verticalArrangement = Arrangement.spacedBy(AppSpacing.page)) {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                                Symbol(MiuixIcons.Notes, scheme.secondaryContainer, 72.dp)
                                Text("记一笔", style = fonts.title2, fontWeight = FontWeight.Medium)
                                Text("版本 " + BuildConfig.VERSION_NAME, style = fonts.footnote1, color = muted)
                            }
                            HorizontalDivider()
                            Text("账单、通知和图片仅在本机处理。卸载或清除应用数据会删除账本。", color = muted)
                            Text("界面    Jetpack Compose · Miuix 0.8.8", style = fonts.body2, color = muted)
                            Text("识别    PaddleOCR · ONNX Runtime · OpenCV", style = fonts.body2, color = muted)
                        }
                    }
                }
                else -> Unit
            }
            if (page == Screen.About) {
                item { GroupLabel("开源项目与许可") }
                items(featured, key = { it.name }) { NoticeRow(it) }
                if (other.isNotEmpty()) item {
                    Panel {
                        SuperArrow(if (expanded) "收起其他许可" else "查看其他许可（${other.size}）",
                            summary = "AndroidX、Kotlin、原生库及其他依赖", onClick = { expanded = !expanded })
                    }
                }
                if (expanded) items(other, key = { it.name }) { NoticeRow(it) }
            }
            if (page != Screen.About) {
                if (page != Screen.Inbox) item { GroupLabel(if (page == Screen.Ocr) "待确认图片账单" else "待确认通知") }
                if (candidates.isEmpty()) item { EmptyState(MiuixIcons.All, "暂无待确认账单") }
                items(candidates, key = { it.id }) { candidate ->
                    Panel(Modifier.ledgerItem(this)) {
                        Column(Modifier.padding(AppSpacing.page), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                            Text(candidate.note, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(candidate.occurredAt.displayDate() + " · " + when (candidate.source) {
                                Source.notification -> "通知"
                                Source.screenOcr -> "截图"
                                Source.receiptOcr -> "小票"
                            }, color = muted, style = fonts.footnote1)
                            if (candidate.evidence.isNotBlank()) Text(candidate.evidence, style = fonts.body2)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("¥" + money(candidate.amountInCents), Modifier.weight(1f), style = amountStyle, maxLines = 1,
                                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(fonts.footnote2.fontSize, amountStyle.fontSize),
                                    color = if (candidate.type == "income") scheme.error else expenseColor)
                                Text("忽略", Modifier.press { model.ignore(candidate.id) }.padding(AppSpacing.gap))
                                ActionButton("核对账单") {
                                    nav.open(Sheet.Edit(candidate = candidate))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
