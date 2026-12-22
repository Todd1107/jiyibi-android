package com.example.accounting_app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.core.snap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DonutSmall
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import kotlin.math.abs
import kotlin.math.roundToInt

// Coordinates range from the first icon's centre (0) to the second one's (1).
internal fun dockPosition(fraction: Float): Float = (fraction * 2f - .5f).coerceIn(0f, 1f)

@Composable
fun Modifier.floatingSurface(): Modifier {
    val shadow = if (isSystemInDarkTheme()) scheme.onSurface.copy(.065f) else scheme.windowDimming.copy(.115f)
    return dropShadow(CircleShape, Shadow(AppSpacing.wide, shadow, (-2).dp, DpOffset(0.dp, AppSpacing.xs)))
        .clip(CircleShape).edge()
}

@Composable
fun NavigationBar(nav: Navigation, layer: GraphicsLayer, pager: PagerState) {
    val scope = rememberCoroutineScope()
    var navigation by remember { mutableStateOf<Job?>(null) }
    var destination by remember { mutableStateOf<Int?>(null) }
    var finger by remember { mutableStateOf<Float?>(null) }
    val dark = isSystemInDarkTheme()

    fun select(index: Int) {
        navigation?.cancel()
        destination = index
        navigation = scope.launch(start = CoroutineStart.LAZY) {
            try {
                pager.animateScrollToPage(index, animationSpec = Motion.paging)
            } finally {
                if (navigation === coroutineContext[Job]) destination = null
            }
        }
        navigation?.start()
    }
    val go by rememberUpdatedState(::select)
    val touched = finger
    val followPager = touched == null && destination == null && pager.isScrollInProgress
    val target = touched ?: destination?.toFloat() ?: pager.currentPage.toFloat()
    val animatedTravel by animateFloatAsState(target, when {
        touched != null -> Motion.touch()
        destination != null -> Motion.release()
        followPager -> snap()
        else -> Motion.settle()
    })
    // Read the fractional scroll offset only in the draw phase.
    fun travel() = if (followPager) pager.currentPage + pager.currentPageOffsetFraction else animatedTravel
    val pressure by animateFloatAsState(if (touched != null) 1f else 0f,
        if (touched != null) Motion.touch() else Motion.release())
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.page), contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth, dockWidth)
        Row(Modifier.width(width).height(navHeight), horizontalArrangement = Arrangement.spacedBy(AppSpacing.gap)) {
            Box(Modifier.weight(1f).fillMaxHeight().floatingSurface().selectableGroup()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val widthPx = size.width.toFloat()
                        val heightPx = size.height.toFloat()
                        fun update(x: Float) { finger = dockPosition(x / widthPx) }
                        update(down.position.x)
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.singleOrNull() ?: break
                                if (change.id != down.id || change.isConsumed) break
                                val (x, y) = change.position
                                change.consume()
                                if (y !in -heightPx..heightPx * 2 || x !in -heightPx..widthPx + heightPx) break
                                update(x)
                                if (!change.pressed) {
                                    go(dockPosition(x / widthPx).roundToInt())
                                    break
                                }
                            }
                        } finally {
                            finger = null
                        }
                    }
                }) {
                Frost(layer, Modifier.matchParentSize())
                val shade = scheme.onSurface
                // One shared highlight. It compresses under the finger and follows the pager on page swipes.
                Box(Modifier.fillMaxWidth(.5f).fillMaxHeight().padding(AppSpacing.xs)
                    .graphicsLayer {
                        val inset = AppSpacing.xs.toPx()
                        val p = pressure.coerceIn(0f, 1f)
                        val stretch = minOf(inset, size.width * .045f) * p
                        val x = travel()
                        translationX = x * (size.width + inset * 2) + (1 - 2 * x) * stretch
                        scaleX = 1f + 2 * stretch / size.width.coerceAtLeast(1f)
                        scaleY = 1f - .065f * p
                        alpha = (if (dark) .15f else .065f) + .09f * p
                    }.background(shade, CircleShape))
                Row(Modifier.fillMaxSize()) {
                    listOf("账单", "收支统计").forEachIndexed { i, label ->
                        Column(Modifier.weight(1f).fillMaxHeight()
                            .semantics(mergeDescendants = true) {
                                role = Role.Tab
                                selected = pager.currentPage == i
                                onClick { go(i); true }
                            }
                            .graphicsLayer {
                                val p = pressure.coerceIn(0f, 1f) * (1 - abs(i - travel())).coerceIn(0f, 1f)
                                alpha = 1f - .36f * p
                                scaleX = 1f - .045f * p
                                scaleY = scaleX
                            }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(if (i == 0) Icons.AutoMirrored.Filled.ReceiptLong else Icons.Filled.DonutSmall, null,
                                Modifier.size(AppSpacing.wide), tint = shade)
                            Text(label, style = fonts.footnote2, color = shade, fontWeight = FontWeight.Medium,
                                maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                                    minFontSize = fonts.footnote2.fontSize * .8f, maxFontSize = fonts.footnote2.fontSize))
                        }
                    }
                }
            }
            val open = nav.sheet == Sheet.New
            val rotation = animateFloatAsState(if (open && !nav.closing) 45f else 0f, Motion.editor)
            val fill = if (open) scheme.surfaceVariant else scheme.tertiaryContainer
            val ink = if (open) scheme.onSurface else scheme.tertiaryContainerVariant
            Box(Modifier.size(navHeight).onGloballyPositioned { nav.addBounds = it.boundsInRoot() }
                .press { if (open) nav.back() else nav.open(Sheet.New) }.floatingSurface()
                .background(fill), contentAlignment = Alignment.Center) {
                Icon(MiuixIcons.Add, if (open) "收起记账" else "添加", Modifier.size(AppSpacing.wide).graphicsLayer { rotationZ = rotation.value }, tint = ink)
            }
        }
    }
}
