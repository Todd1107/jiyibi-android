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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.shadow.Shadow
import top.yukonga.miuix.kmp.theme.LocalContentColor
import androidx.compose.ui.draw.dropShadow
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

object AppSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val gap = 12.dp
    val page = 16.dp
    val wide = 24.dp
    val large = 32.dp
}
object AppRadius {
    val small = 12.dp
    val field = 16.dp
    val card = 24.dp
    val sheet = 32.dp
    val confirmation = 48.dp
    val pill = 999.dp
}
val scheme @Composable get() = MiuixTheme.colorScheme
val fonts @Composable get() = MiuixTheme.textStyles
val muted @Composable get() = scheme.onSurfaceVariantSummary
val expenseColor @Composable get() = scheme.onTertiaryContainer
val navHeight = 52.dp
val navGap @Composable get() = maxOf(23.dp, bottomInset)
val dockWidth = 258.dp
val menuInset = 12.dp
val editorInset = 22.dp
val editorHeight = 336.dp
val amountStyle @Composable get() = fonts.title3.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
val totalStyle @Composable get() = fonts.title2.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
val inputAmountStyle @Composable get() = fonts.title1.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
val chipHeight = 44.dp
private val headerHeight = 128.dp
private val largeTitleSpace = 68.dp
private val searchSpace = 60.dp
val compactWindow @Composable get() = with(LocalDensity.current) {
    androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp() < 560.dp
}

@Composable
fun headerInset(hasSearch: Boolean = false): Dp =
    pageInset + headerHeight + (if (compactWindow) 0.dp else largeTitleSpace) +
        (if (hasSearch) searchSpace else 0.dp)
val pageInset @Composable get() = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
val bottomInset @Composable get() = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

@Composable
fun LedgerTheme(content: @Composable () -> Unit) {
    val accent = Color(48, 203, 82)
    val colors = if (isSystemInDarkTheme()) darkColorScheme(
        background = Color.Black, surface = Color.Black, surfaceContainer = Color(28,28,30),
        surfaceContainerHigh = Color(38,38,40), onSurfaceContainerHigh = Color(174,174,180),
        surfaceContainerHighest = Color(52,52,55), onSurfaceVariantSummary = Color(174,174,180),
        secondaryContainer = Color(222,174,64), onSecondaryContainer = Color.Black,
        error = Color(255,108,105), onTertiaryContainer = Color(88,208,144),
        tertiaryContainer = accent, tertiaryContainerVariant = Color.White, surfaceVariant = Color(50,50,53)
    ) else lightColorScheme(
        windowDimming = Color.Black.copy(.20f), secondaryVariant = Color(239,239,239),
        background = Color(243,243,243), surface = Color(243,243,243), surfaceContainer = Color.White,
        surfaceContainerHigh = Color(229,229,229), onSurfaceContainerHigh = Color(143,143,148),
        surfaceContainerHighest = Color(229,229,229), onSurfaceVariantSummary = Color(109,109,115),
        secondaryContainer = Color(247,201,89), onSecondaryContainer = Color.Black,
        error = Color(207,53,61), onTertiaryContainer = Color(15,136,85),
        tertiaryContainer = accent, tertiaryContainerVariant = Color.White, surfaceVariant = Color(250,250,250)
    )
    MiuixTheme(colors = colors) {
        CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
    }
}

@Composable
fun MotionIconButton(click: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.size(chipHeight).press(click = click), contentAlignment = Alignment.Center) { content() }
}

@Composable
fun Modifier.edge(shape: Shape = CircleShape): Modifier {
    val on = scheme.onSurface
    val shade = scheme.windowDimming
    return border(Dp.Hairline, Brush.linearGradient(listOf(
        if (isSystemInDarkTheme()) on.copy(.22f) else scheme.surfaceContainer.copy(.9f),
        on.copy(.025f), shade.copy(.09f)
    )), shape)
}

val LocalHeaderSurface = compositionLocalOf<() -> Float> { { 1f } }

// A short first row can leave the scroll origin before it leaves the padded
// viewport. Keep tracking its measured offset until it actually disappears.
internal fun headerOffset(first: Int, offset: Int, visibleOrigin: Int?, limit: Float): Float =
    when {
        first == 0 -> offset.toFloat()
        visibleOrigin != null -> -visibleOrigin.toFloat()
        else -> limit
    }.coerceIn(0f, limit)

@Composable
private fun headerScroll(list: LazyListState, limit: Float): Float {
    val scroll by remember(list, limit) {
        derivedStateOf {
            val first = list.firstVisibleItemIndex
            val origin = if (first > 0) list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }?.offset else null
            headerOffset(first, list.firstVisibleItemScrollOffset, origin, limit)
        }
    }
    return scroll
}

@Composable
fun titleCollapse(list: LazyListState, hasSearch: Boolean): () -> Float {
    val density = LocalDensity.current
    val start = with(density) { if (hasSearch) searchSpace.toPx() else 0f }
    val distance = with(density) { largeTitleSpace.toPx() }
    val offset = headerScroll(list, start + distance)
    val target = ((offset - start) / distance).coerceIn(0f, 1f)
    val progress = animateFloatAsState(target, Motion.title, visibilityThreshold = .001f)
    return remember(progress) { { progress.value.coerceIn(0f, 1f) } }
}

@Composable
fun HyperChip(label: String, modifier: Modifier = Modifier, active: Boolean = false,
              icon: ImageVector? = null, click: () -> Unit) {
    val dark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(AppRadius.pill)
    val fill by animateColorAsState(if (active) scheme.secondaryContainer else scheme.surfaceContainer, Motion.settle())
    val ink by animateColorAsState(if (active) scheme.onSecondaryContainer else scheme.onSurface, Motion.settle())
    val shadow = if (dark) scheme.onSurface.copy(.05f) else scheme.windowDimming.copy(.04f)
    Box(modifier.semantics { selected = active }.height(chipHeight).then(
        if (icon == MiuixIcons.Folder) Modifier.width(chipHeight + AppSpacing.page)
        else if (icon != null) Modifier.width(chipHeight) else Modifier)
        .press(click = click), contentAlignment = Alignment.Center) {
        val surface = LocalHeaderSurface.current
        Box(Modifier.matchParentSize().graphicsLayer { alpha = surface() }
            .dropShadow(shape, Shadow(AppSpacing.wide, shadow, (-2).dp, DpOffset(0.dp,6.dp)))
            .background(fill, shape).edge(shape))
        if (icon != null) Icon(icon, label, tint = ink)
        else Text(label, Modifier.padding(horizontal = AppSpacing.wide), color = ink,
            style = fonts.body2, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, selected: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(AppRadius.card)
    val border = if (isSystemInDarkTheme()) Modifier.border(1.dp, scheme.onSurface.copy(.1f), shape) else Modifier
    val fill by animateColorAsState(if (selected) scheme.surfaceContainerHighest else scheme.surfaceContainer, Motion.settle())
    Card(modifier.fillMaxWidth().then(border), cornerRadius = AppRadius.card,
        colors = CardDefaults.defaultColors(fill),
        content = content)
}

@Composable
fun ActionButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, click: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    TextButton(label, click, modifier.indication(source, Motion.row), enabled = enabled, cornerRadius = AppRadius.pill,
        interactionSource = source, indication = null,
        colors = ButtonDefaults.textButtonColorsPrimary())
}

@Composable
fun SectionTitle(text: String) = Text(text, style = fonts.title4, fontWeight = FontWeight.SemiBold)

fun Modifier.capture(layer: GraphicsLayer) = drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

@Composable
fun Frost(layer: GraphicsLayer, modifier: Modifier, header: Boolean = false, glass: Color = scheme.surfaceVariant, opacity: Float = .70f) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val tint = if (header) scheme.surface.copy(if (isSystemInDarkTheme()) .95f else 1f)
        else glass.copy(opacity)
    val mask = Brush.verticalGradient(0f to Color.White, .8f to Color.White, 1f to Color.Transparent)
    Box(modifier.onGloballyPositioned { origin = it.positionInRoot() }
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; clip = true }
        .drawWithContent {
            drawContent()
            drawRect(tint)
            if (header) drawRect(mask, blendMode = BlendMode.DstIn)
        }) {
        Canvas(Modifier.matchParentSize().blur(if (header) 80.dp else AppSpacing.wide)) {
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                drawContext.canvas.save()
                if (!header) drawContext.canvas.translate(-origin.x, -origin.y)
                drawLayer(layer)
                drawContext.canvas.restore()
            } else drawRect(tint.copy(.76f))
        }
    }
}

/** Expanded title and search share the list's own scroll position, so the
 * remaining title row and the horizontal chips stay pinned as one surface. */
@Composable
fun Header(
    title: String, layer: GraphicsLayer, list: LazyListState,
    collapse: () -> Float,
    actions: @Composable RowScope.() -> Unit = {},
    leading: (@Composable () -> Unit)? = null,
    search: (@Composable () -> Unit)? = null,
    searchActive: Boolean = false,
    chips: @Composable RowScope.() -> Unit
) {
    val density = LocalDensity.current
    val extra = if (compactWindow) 0.dp else largeTitleSpace
    val searchHeight = if (search == null) 0.dp else searchSpace
    val limit = with(density) { (extra + searchHeight).toPx() }
    val offset = with(density) { headerScroll(list, limit).toDp() }
    val expanded = if (compactWindow) 0f else 1f - collapse()
    val titleSpace = extra * expanded
    val remaining = if (searchActive) searchHeight else (searchHeight - offset).coerceAtLeast(0.dp)
    val height = pageInset + headerHeight + titleSpace + remaining
    Box(Modifier.fillMaxWidth().height(height)) {
        Frost(layer, Modifier.matchParentSize(), true)
        Column(Modifier.statusBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(56.dp + titleSpace).padding(horizontal = AppSpacing.page)) {
                val start = if (leading == null) 0.dp else (chipHeight + AppSpacing.sm) * (1 - expanded)
                val smallScale = fonts.title3.fontSize.value / fonts.title1.fontSize.value
                AnimatedContent(title, Modifier.align(Alignment.CenterStart).offset(y = titleSpace / 2)
                    .padding(start = start, end = (1 - expanded) * 108.dp),
                    transitionSpec = Motion.swap(), contentAlignment = Alignment.CenterStart) { label ->
                    Text(label, modifier = Modifier.graphicsLayer {
                        transformOrigin = TransformOrigin(0f, .5f)
                        scaleX = smallScale + (1f - smallScale) * expanded
                        scaleY = scaleX
                    }, style = fonts.title1, fontWeight = FontWeight.Medium,
                        overflow = TextOverflow.Ellipsis, maxLines = 1)
                }
                Box(Modifier.align(Alignment.TopStart).height(56.dp), contentAlignment = Alignment.Center) {
                    CompositionLocalProvider(LocalHeaderSurface provides { 1f - expanded }) { leading?.invoke() }
                }
                Row(Modifier.align(Alignment.TopEnd).height(56.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    CompositionLocalProvider(LocalHeaderSurface provides { 1f - expanded }) { actions() }
                }
            }
            if (search != null) {
                Box(Modifier.fillMaxWidth().height(remaining).clipToBounds().padding(horizontal = AppSpacing.page)
                    .graphicsLayer { alpha = (remaining / searchSpace).coerceIn(0f, 1f) },
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.requiredHeight(48.dp), contentAlignment = Alignment.Center) { search() }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())
                .padding(start = AppSpacing.page, end = AppSpacing.page, top = AppSpacing.sm, bottom = AppSpacing.page),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.gap), content = chips)
        }
    }
}

@Composable
fun Category.tint(): Color = when (id) {
    "food" -> androidx.compose.ui.graphics.lerp(scheme.secondaryContainer, scheme.error, .55f)
    "transport", "investment" -> scheme.primary
    "shopping", "bonus" -> scheme.error
    "fun" -> androidx.compose.ui.graphics.lerp(scheme.error, scheme.primary, .6f)
    "study" -> androidx.compose.ui.graphics.lerp(expenseColor, scheme.primary, .45f)
    "medical", "salary" -> expenseColor
    "home" -> androidx.compose.ui.graphics.lerp(scheme.secondaryContainer, expenseColor, .5f)
    else -> muted
}

@Composable
fun Symbol(vector: ImageVector, color: Color, size: Dp = chipHeight) {
    val shape = CircleShape
    val fill = Brush.linearGradient(listOf(color.copy(.1f), color.copy(.22f)))
    Box(Modifier.size(size).background(fill, shape).border(1.dp, color.copy(.07f), shape),
        contentAlignment = Alignment.Center) {
        Icon(vector, null, Modifier.size(size * .55f), tint = color)
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, detail: String? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = AppSpacing.large * 2),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        Box(Modifier.size(80.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(54.dp).rotate(-12f).offset((-6).dp, (-5).dp)
                .background(scheme.secondaryContainer.copy(.52f), RoundedCornerShape(AppRadius.field)))
            Box(Modifier.size(56.dp).offset(6.dp, 3.dp).rotate(7f)
                .background(scheme.surfaceContainer.copy(.95f), RoundedCornerShape(AppRadius.field))
                .edge(RoundedCornerShape(AppRadius.field)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(AppSpacing.large), tint = muted)
            }
        }
        Text(title, style = fonts.main, fontWeight = FontWeight.Medium)
        if (detail != null) Text(detail, style = fonts.body2, color = muted)
    }
}

fun Category.vector() = when (id) {
    "food" -> Icons.Outlined.Restaurant
    "transport" -> Icons.Outlined.Subway
    "shopping" -> Icons.Outlined.ShoppingBasket
    "fun" -> Icons.Outlined.Movie
    "medical" -> Icons.Outlined.Medication
    "home" -> Icons.Outlined.Home
    "study" -> Icons.AutoMirrored.Outlined.MenuBook
    "salary" -> Icons.Outlined.Payments
    "bonus" -> Icons.Outlined.Redeem
    "investment" -> Icons.AutoMirrored.Outlined.ShowChart
    else -> Icons.Outlined.MoreHoriz
}
