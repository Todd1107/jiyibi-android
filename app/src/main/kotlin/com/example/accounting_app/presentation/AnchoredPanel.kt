package com.example.accounting_app

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.theme.miuixShape

/** Keep the final layout stable while the surface moves from its actual trigger.
 * Notes moves toward the menu centre before revealing text. The dialler lifts
 * a tinted circle off the dock, leaving a neutral button behind. */
@Composable
fun AnchoredPanel(nav: Navigation, layer: GraphicsLayer, sheet: Sheet, dismiss: () -> Unit, content: @Composable () -> Unit) {
    val menu = sheet == Sheet.More
    val source = if (menu) nav.moreBounds else nav.addBounds
    val progress = remember(sheet) { Animatable(0f, visibilityThreshold = .001f) }
    val returnColor = remember(sheet) { Animatable(0f, visibilityThreshold = .025f) }
    val closing = nav.closing
    LaunchedEffect(sheet, closing) {
        if (closing) {
            coroutineScope {
                if (!menu) launch { returnColor.animateTo(1f, Motion.buttonReturn) }
                progress.animateTo(0f, if (menu) Motion.menuReturn else Motion.editorReturn)
            }
            nav.dismissed(sheet)
        } else progress.animateTo(1f, if (menu) Motion.menu else Motion.editor)
    }
    fun fraction() = progress.value.coerceAtLeast(-.025f)
    val endRadius = if (menu) AppRadius.card else AppRadius.sheet
    val shade = if (isSystemInDarkTheme()) scheme.onSurface.copy(.08f) else scheme.windowDimming.copy(.13f)
    val density = LocalDensity.current
    val ime = with(density) { WindowInsets.ime.getBottom(this).toDp() }
    val gap = if (menu) menuInset else editorInset
    val bottom = if (menu) bottomInset else maxOf(ime, navHeight + navGap) + AppSpacing.gap
    val top = if (menu && !source.isEmpty) with(density) { source.top.toDp() } else pageInset
    Box(Modifier.fillMaxSize().clickable(null, null, onClickLabel = "收起", onClick = dismiss))
    BoxWithConstraints(Modifier.fillMaxSize().padding(start = gap, end = gap, top = top, bottom = bottom)) {
        val width = if (menu) minOf(maxWidth, 192.dp * density.fontScale.coerceIn(1f, 1.5f))
            else minOf(maxWidth, 440.dp)
        val height = if (menu) minOf(maxHeight, 232.dp * density.fontScale.coerceIn(1f, 1.5f))
            else minOf(maxHeight, editorHeight * density.fontScale.coerceIn(1f, 1.4f))
        val circleRadius = minOf(width, height) / 2
        val finalShape = miuixShape(endRadius)
        val base = with(density) {
            val x = (gap + if (menu) maxWidth - width else (maxWidth - width) / 2).toPx()
            val y = (top + if (menu) 0.dp else maxHeight - height).toPx()
            Rect(x, y, x + width.toPx(), y + height.toPx())
        }
        val from = if (source.isEmpty) base else source
        fun reveal(p: Float) = when {
            menu && closing -> Motion.reveal(p, .42f, .96f)
            menu -> Motion.reveal(p, .38f, .78f)
            closing -> Motion.reveal(p, .22f, .73f)
            else -> Motion.reveal(p, .105f, .32f)
        }
        fun tint(p: Float) = when {
            menu -> 1f - Motion.reveal(p, .01f, .18f)
            closing -> (returnColor.value * returnColor.value).coerceIn(0f, 1f)
            else -> 1f - Motion.reveal(p, .035f, .31f)
        }
        Box(Modifier.align(if (menu) Alignment.TopEnd else Alignment.BottomCenter)
            .size(width, height).graphicsLayer {
                val p = fraction()
                val remainingX = 1f - if (menu) Motion.lift(p, .85f) else p
                val remainingY = 1f - Motion.lift(p, if (menu) .95f else .82f)
                translationX = (from.center.x - base.center.x) * remainingX
                translationY = (from.center.y - base.center.y) * remainingY
                scaleX = p + (1f - p) * from.width / size.width.coerceAtLeast(1f)
                scaleY = p + (1f - p) * from.height / size.height.coerceAtLeast(1f)
            }
            .clickable(null, null) {}
            .semantics { paneTitle = if (menu) "更多" else "记一笔" }, contentAlignment = Alignment.Center) {
            // Cache the shadow at its final size. Only transform layers during the lift.
            Box(Modifier.matchParentSize().graphicsLayer { alpha = fraction().coerceIn(0f, 1f) }
                .dropShadow(finalShape, Shadow(AppSpacing.wide, shade, (-2).dp, DpOffset(0.dp, AppSpacing.xs))))
            Box(Modifier.matchParentSize().graphicsLayer {
                val round = 1f - Motion.reveal(fraction(), if (menu) 0f else .19f, .92f)
                shape = if (round == 0f) finalShape else androidx.compose.foundation.shape.RoundedCornerShape(
                    endRadius + (circleRadius - endRadius) * round * round)
                clip = true
            }, contentAlignment = Alignment.Center) {
                if (menu) Frost(layer, Modifier.matchParentSize(), opacity = .87f)
                else Box(Modifier.matchParentSize().background(scheme.surfaceContainer))
                Box(Modifier.fillMaxSize().graphicsLayer {
                    alpha = reveal(fraction())
                    val blur = AppSpacing.sm.toPx() * (1f - alpha)
                    renderEffect = if (menu && android.os.Build.VERSION.SDK_INT >= 31 && blur >= 1f)
                        BlurEffect(blur, blur, TileMode.Clamp) else null
                }) { content() }
                if (!menu) Box(Modifier.matchParentSize().graphicsLayer { alpha = tint(fraction()) }
                    .background(scheme.tertiaryContainer))
                Icon(if (menu) MiuixIcons.More else MiuixIcons.Add, null,
                    Modifier.fillMaxSize(if (menu) .55f else .46f).graphicsLayer {
                        val opacity = tint(fraction())
                        alpha = if (menu) opacity else kotlin.math.sqrt(opacity)
                    }, tint = if (menu) scheme.onSurface else scheme.tertiaryContainerVariant)
                Box(Modifier.matchParentSize().graphicsLayer { alpha = reveal(fraction()) }.edge(finalShape))
            }
        }
    }
}
