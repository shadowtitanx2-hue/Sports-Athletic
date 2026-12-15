package com.example.ui.publicsite

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object PublicMotionSpec {
    const val SMALL_ELEMENT_DURATION_MS = 320
    const val TITLE_DURATION_MS = 560
    const val HERO_IMAGE_DURATION_MS = 820
    const val SCROLL_REVEAL_DURATION_MS = 460

    fun resolveDuration(baseMs: Int, reducedMotion: Boolean): Int =
        if (reducedMotion) 80 else baseMs.coerceIn(120, 1000)

    fun resolveDelay(baseDelayMs: Int, reducedMotion: Boolean): Int =
        if (reducedMotion) 0 else baseDelayMs.coerceAtLeast(0)

    fun resolveTranslationPx(basePx: Float, reducedMotion: Boolean): Float =
        if (reducedMotion) 0f else basePx

    fun resolveScale(initialScale: Float, reducedMotion: Boolean): Float =
        if (reducedMotion) 1f else initialScale
}

fun readSystemPrefersReducedMotion(context: Context): Boolean {
    return try {
        val resolver = context.contentResolver
        val animatorScale = Settings.Global.getFloat(
            resolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        val transitionScale = Settings.Global.getFloat(
            resolver,
            Settings.Global.TRANSITION_ANIMATION_SCALE,
            1f
        )
        animatorScale <= 0f || transitionScale <= 0f
    } catch (_: Exception) {
        false
    }
}

@Composable
fun rememberPrefersReducedMotion(): Boolean {
    val context = LocalContext.current
    var reduced by remember(context) { mutableStateOf(readSystemPrefersReducedMotion(context)) }

    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = readSystemPrefersReducedMotion(context)
            }
        }
        try {
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer
            )
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.TRANSITION_ANIMATION_SCALE),
                false,
                observer
            )
        } catch (_: Exception) {
            // Safe fallback on restricted test environments
        }
        onDispose {
            try {
                resolver.unregisterContentObserver(observer)
            } catch (_: Exception) {
            }
        }
    }
    return reduced
}

@Composable
fun StaggeredEntrance(
    visible: Boolean,
    delayMs: Int,
    durationMs: Int,
    reducedMotion: Boolean,
    offsetY: Dp = 18.dp,
    initialScale: Float = 1f,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val resolvedDelay = PublicMotionSpec.resolveDelay(delayMs, reducedMotion)
    val resolvedDuration = PublicMotionSpec.resolveDuration(durationMs, reducedMotion)
    val resolvedOffsetPx = with(density) {
        PublicMotionSpec.resolveTranslationPx(offsetY.toPx(), reducedMotion)
    }
    val resolvedStartScale = PublicMotionSpec.resolveScale(initialScale, reducedMotion)

    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(
            durationMillis = resolvedDuration,
            delayMillis = resolvedDelay,
            easing = FastOutSlowInEasing
        ),
        label = "stagger_alpha"
    )
    val translationY by animateFloatAsState(
        targetValue = if (visible) 0f else resolvedOffsetPx,
        animationSpec = tween(
            durationMillis = resolvedDuration,
            delayMillis = resolvedDelay,
            easing = FastOutSlowInEasing
        ),
        label = "stagger_ty"
    )
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else resolvedStartScale,
        animationSpec = tween(
            durationMillis = resolvedDuration,
            delayMillis = resolvedDelay,
            easing = FastOutSlowInEasing
        ),
        label = "stagger_scale"
    )

    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha
            this.translationY = translationY
            this.scaleX = scale
            this.scaleY = scale
        }
    ) {
        content()
    }
}

@Composable
fun ScrollRevealSection(
    revealKey: String,
    listState: LazyListState,
    reducedMotion: Boolean,
    staggerDelayMs: Int = 0,
    offsetY: Dp = 20.dp,
    modifier: Modifier = Modifier,
    content: @Composable (revealed: Boolean) -> Unit
) {
    var hasRevealed by rememberSaveable(revealKey) { mutableStateOf(false) }
    val isCurrentlyVisible by remember(listState, revealKey) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.any { it.key == revealKey }
        }
    }

    LaunchedEffect(isCurrentlyVisible) {
        if (isCurrentlyVisible && !hasRevealed) {
            hasRevealed = true
        }
    }

    val effectiveVisible = hasRevealed || reducedMotion
    val density = LocalDensity.current
    val resolvedOffsetPx = with(density) {
        PublicMotionSpec.resolveTranslationPx(offsetY.toPx(), reducedMotion)
    }
    val duration = PublicMotionSpec.resolveDuration(PublicMotionSpec.SCROLL_REVEAL_DURATION_MS, reducedMotion)
    val delay = PublicMotionSpec.resolveDelay(staggerDelayMs, reducedMotion)

    val alpha by animateFloatAsState(
        targetValue = if (effectiveVisible) 1f else 0f,
        animationSpec = tween(durationMillis = duration, delayMillis = delay, easing = FastOutSlowInEasing),
        label = "reveal_alpha_$revealKey"
    )
    val translationY by animateFloatAsState(
        targetValue = if (effectiveVisible) 0f else resolvedOffsetPx,
        animationSpec = tween(durationMillis = duration, delayMillis = delay, easing = FastOutSlowInEasing),
        label = "reveal_ty_$revealKey"
    )

    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha
            this.translationY = translationY
        }
    ) {
        content(effectiveVisible)
    }
}

@Composable
fun rememberAnimatedCounter(
    targetValue: Int,
    active: Boolean,
    reducedMotion: Boolean
): Int {
    val animated by animateIntAsState(
        targetValue = if (active || reducedMotion) targetValue else 0,
        animationSpec = tween(
            durationMillis = PublicMotionSpec.resolveDuration(650, reducedMotion),
            easing = FastOutSlowInEasing
        ),
        label = "counter_$targetValue"
    )
    return if (reducedMotion) targetValue else animated
}
