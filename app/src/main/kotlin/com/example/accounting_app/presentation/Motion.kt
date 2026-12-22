package com.example.accounting_app

import androidx.compose.animation.*
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.utils.SinkFeedback

/** Only transitions that have no matching Miuix component belong here. Response is in seconds. */
object Motion {
    fun <T> touch() = folmeSpring<T>(damping = .9f, response = .16f)
    fun <T> release() = folmeSpring<T>(damping = .8f, response = .28f)
    // Match the settling behaviour of Miuix Dialog and BottomSheet respectively.
    fun <T> settle() = folmeSpring<T>(damping = .9f, response = .30f)
    fun <T> page() = folmeSpring<T>(damping = .9f, response = .38f)
    // Pager animates a full screen in pixels and consumes taps until the spring settles.
    val title = folmeSpring<Float>(damping = .97f, response = .185f)
    val paging = folmeSpring<Float>(damping = .96f, response = .285f)
    val menu = folmeSpring<Float>(damping = .79f, response = .335f)
    val editor = folmeSpring<Float>(damping = .775f, response = .41f)
    val menuReturn = folmeSpring<Float>(damping = .82f, response = .265f)
    val editorReturn = folmeSpring<Float>(damping = .91f, response = .222f)
    val buttonReturn = folmeSpring<Float>(damping = .8f, response = .53f)

    // Keep the lift ahead of the expanding surface. Continue past rest with
    // a reduced slope so a spring overshoot cannot reverse the direction.
    fun lift(p: Float, lead: Float) = p + lead * p * (1f - p).coerceAtLeast(0f)
    fun reveal(p: Float, start: Float, end: Float) = ((p - start) / (end - start)).coerceIn(0f, 1f)

    val button = SinkFeedback(animationSpec = release())
    val row = SinkFeedback(sinkAmount = .98f, animationSpec = release())

    val enter = fadeIn(settle()) + scaleIn(release(), initialScale = .94f)
    val exit = fadeOut(touch()) + scaleOut(settle(), targetScale = .94f)
    val selectIn = enter + expandHorizontally(settle())
    val selectOut = exit + shrinkHorizontally(settle())
    val drawerIn = slideInHorizontally(page()) { -it }
    val drawerOut = slideOutHorizontally(page()) { -it }
    val screenIn = slideInHorizontally(page()) { it / 4 } + fadeIn(settle())
    val screenOut = slideOutHorizontally(page()) { it / 4 } + fadeOut(settle())

    fun <S> swap(): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        (fadeIn(settle()) togetherWith fadeOut(touch())).using(null)
    }
}

fun Modifier.press(longClick: (() -> Unit)? = null, click: () -> Unit) =
    combinedClickable(interactionSource = null, indication = Motion.button,
        onLongClick = longClick, onClick = click)

fun Modifier.ledgerItem(scope: LazyItemScope) = with(scope) {
    this@ledgerItem.animateItem(
        fadeInSpec = Motion.settle(), placementSpec = Motion.page(), fadeOutSpec = Motion.touch()
    )
}
