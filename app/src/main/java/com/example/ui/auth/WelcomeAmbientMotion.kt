package com.example.ui.auth

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.components.OfficialCrestBadge
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeIndigoAccent
import com.example.ui.theme.WelcomeIndigoDeep
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeVioletGlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val WelcomeAmbientActiveKey = SemanticsPropertyKey<Boolean>("WelcomeAmbientActive")
internal var SemanticsPropertyReceiver.welcomeAmbientActive by WelcomeAmbientActiveKey

private const val TWO_PI = (PI * 2.0).toFloat()
private val SineInOutEasing = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)

/**
 * Non-harmonic cycle durations (in milliseconds) and deterministic particle/streak seeds so
 * continuous ambient layers never repeat in lockstep, never pause between loops, and never
 * rely on per-frame randomness.
 */
internal object WelcomeAmbientMotionSpec {
    const val BG_BREATH_MS = 6_700
    const val BG_GLOW_VIOLET_MS = 8_300
    const val BG_DRIFT_MS = 19_100
    const val BG_STREAKS_MS = 11_300
    const val BG_PARTICLES_SLOW_MS = 23_300
    const val BG_PARTICLES_FAST_MS = 14_900
    const val BG_FLARE_MS = 7_900

    const val CREST_HALO_MS = 5_300
    const val CREST_RING_PRIMARY_MS = 13_700
    const val CREST_RING_SECONDARY_MS = 21_100
    const val CREST_SPARKLE_MS = 6_100

    const val TITLE_GLOW_MS = 7_100
    const val DIVIDER_SWEEP_MS = 5_900

    const val BTN_PRIMARY_SHIFT_MS = 9_700
    const val BTN_PRIMARY_PULSE_MS = 4_700
    const val BTN_CREATE_BORDER_MS = 8_900
    const val BTN_GUEST_GLOW_MS = 5_700

    // All 22 particles use integer speed multipliers so wrap-around at t = 1 -> 0 is seamless.
    val particles: List<AmbientParticle> = listOf(
        // Far depth layer (9 tiny slow particles)
        AmbientParticle(0.08f, 0.12f, 1.1f, 0.24f, 6f, 0.1f, 1, useFastClock = false, isCyan = true, hasHalo = false),
        AmbientParticle(0.19f, 0.47f, 1.3f, 0.22f, 8f, 1.4f, 1, useFastClock = false, isCyan = false, hasHalo = false),
        AmbientParticle(0.31f, 0.78f, 1.0f, 0.26f, 5f, 2.7f, 1, useFastClock = false, isCyan = true, hasHalo = false),
        AmbientParticle(0.44f, 0.29f, 1.2f, 0.20f, 7f, 3.8f, 1, useFastClock = false, isCyan = false, hasHalo = false),
        AmbientParticle(0.57f, 0.63f, 1.4f, 0.25f, 6f, 0.9f, 1, useFastClock = false, isCyan = false, hasHalo = false),
        AmbientParticle(0.68f, 0.18f, 1.1f, 0.22f, 8f, 4.5f, 1, useFastClock = false, isCyan = true, hasHalo = false),
        AmbientParticle(0.79f, 0.84f, 1.3f, 0.24f, 5f, 2.1f, 1, useFastClock = false, isCyan = false, hasHalo = false),
        AmbientParticle(0.89f, 0.39f, 1.2f, 0.21f, 7f, 5.2f, 1, useFastClock = false, isCyan = true, hasHalo = false),
        AmbientParticle(0.94f, 0.69f, 1.0f, 0.19f, 4f, 3.3f, 1, useFastClock = false, isCyan = false, hasHalo = false),
        // Mid depth layer (8 particles)
        AmbientParticle(0.14f, 0.82f, 1.7f, 0.38f, 10f, 0.5f, 1, useFastClock = true, isCyan = true, hasHalo = false),
        AmbientParticle(0.26f, 0.24f, 1.9f, 0.34f, 11f, 1.9f, 1, useFastClock = true, isCyan = false, hasHalo = false),
        AmbientParticle(0.38f, 0.56f, 1.6f, 0.32f, 9f, 3.1f, 1, useFastClock = true, isCyan = true, hasHalo = false),
        AmbientParticle(0.51f, 0.91f, 1.8f, 0.36f, 10f, 4.2f, 1, useFastClock = true, isCyan = false, hasHalo = false),
        AmbientParticle(0.63f, 0.35f, 2.0f, 0.35f, 12f, 1.2f, 1, useFastClock = true, isCyan = false, hasHalo = false),
        AmbientParticle(0.74f, 0.68f, 1.7f, 0.40f, 9f, 2.6f, 1, useFastClock = true, isCyan = true, hasHalo = false),
        AmbientParticle(0.84f, 0.15f, 1.9f, 0.36f, 11f, 5.0f, 1, useFastClock = true, isCyan = false, hasHalo = false),
        AmbientParticle(0.22f, 0.61f, 1.5f, 0.30f, 8f, 4.8f, 2, useFastClock = false, isCyan = true, hasHalo = false),
        // Near depth layer (5 soft-bokeh particles)
        AmbientParticle(0.11f, 0.53f, 2.4f, 0.46f, 13f, 0.8f, 2, useFastClock = false, isCyan = true, hasHalo = true),
        AmbientParticle(0.34f, 0.11f, 2.7f, 0.42f, 14f, 2.3f, 2, useFastClock = true, isCyan = false, hasHalo = true),
        AmbientParticle(0.61f, 0.77f, 2.3f, 0.44f, 12f, 3.9f, 2, useFastClock = false, isCyan = false, hasHalo = true),
        AmbientParticle(0.78f, 0.42f, 2.6f, 0.48f, 13f, 1.6f, 2, useFastClock = true, isCyan = true, hasHalo = true),
        AmbientParticle(0.91f, 0.88f, 2.2f, 0.40f, 11f, 4.7f, 2, useFastClock = false, isCyan = false, hasHalo = true)
    )

    val streaks: List<DiagonalStreak> = listOf(
        DiagonalStreak(0.00f, 0.08f, 0.62f, 0.28f, 0.34f, 1.6f, isCyan = true, speedMultiplier = 1),
        DiagonalStreak(0.37f, 0.16f, 0.70f, 0.26f, 0.32f, 1.5f, isCyan = false, speedMultiplier = 1),
        DiagonalStreak(0.69f, 0.48f, 0.86f, 0.24f, 0.28f, 1.9f, isCyan = false, speedMultiplier = 1),
        DiagonalStreak(0.19f, 0.54f, 0.90f, 0.22f, 0.26f, 1.8f, isCyan = true, speedMultiplier = 1),
        DiagonalStreak(0.54f, 0.28f, 0.76f, 0.20f, 0.22f, 1.3f, isCyan = true, speedMultiplier = 2)
    )

    val stadiumFlares: List<StadiumFlare> = listOf(
        StadiumFlare(0.16f, 0.19f, 0.04f, 7.5f, isCyan = true),
        StadiumFlare(0.84f, 0.22f, 0.26f, 8.0f, isCyan = false),
        StadiumFlare(0.24f, 0.36f, 0.51f, 6.0f, isCyan = true),
        StadiumFlare(0.76f, 0.39f, 0.73f, 6.5f, isCyan = false),
        StadiumFlare(0.50f, 0.14f, 0.89f, 5.5f, isCyan = false)
    )

    val crestSparkleAnglesDeg: FloatArray = floatArrayOf(28f, 96f, 158f, 214f, 282f, 336f)
    val crestSparklePhases: FloatArray = floatArrayOf(0.05f, 0.23f, 0.41f, 0.59f, 0.77f, 0.92f)

    fun resolveShouldRun(
        animationsEnabled: Boolean,
        reducedMotion: Boolean,
        isLifecycleVisible: Boolean,
        isExiting: Boolean
    ): Boolean = animationsEnabled && !reducedMotion && isLifecycleVisible && !isExiting

    /** Smooth raised-cosine pulse in [0, 1] active only within [window] width after [phase]. */
    fun pulseWindow(progress: Float, phase: Float, window: Float = 0.24f): Float {
        if (progress < 0f || window <= 0f) return 0f
        val delta = positiveMod(progress - phase, 1f)
        if (delta >= window) return 0f
        val s = sin((delta / window) * PI).toFloat()
        return s * s
    }

    fun positiveMod(value: Float, mod: Float): Float {
        val r = value % mod
        return if (r < 0f) r + mod else r
    }
}

@Immutable
internal data class AmbientParticle(
    val xFraction: Float,
    val yOffset: Float,
    val radiusDp: Float,
    val maxAlpha: Float,
    val swayDp: Float,
    val swayPhase: Float,
    val speedMultiplier: Int,
    val useFastClock: Boolean,
    val isCyan: Boolean,
    val hasHalo: Boolean
)

@Immutable
internal data class DiagonalStreak(
    val phase: Float,
    val startYFraction: Float,
    val endYFraction: Float,
    val lengthFraction: Float,
    val maxAlpha: Float,
    val strokeDp: Float,
    val isCyan: Boolean,
    val speedMultiplier: Int
)

@Immutable
internal data class StadiumFlare(
    val xFraction: Float,
    val yFraction: Float,
    val phase: Float,
    val sizeDp: Float,
    val isCyan: Boolean
)

private class ConstantFloatState(override val value: Float) : State<Float>

/**
 * Holds [State] handles backed by a single Compose [rememberInfiniteTransition].
 * Consumers MUST read `.value` exclusively inside draw / graphicsLayer phases so
 * continuous motion triggers zero recompositions per frame.
 */
@Immutable
internal class WelcomeAmbientState(
    val isActive: Boolean,
    val bgBreath: State<Float>,
    val bgGlowViolet: State<Float>,
    val bgDriftRad: State<Float>,
    val bgStreaks: State<Float>,
    val bgParticlesSlow: State<Float>,
    val bgParticlesFast: State<Float>,
    val bgFlare: State<Float>,
    val crestHalo: State<Float>,
    val crestRingPrimaryDeg: State<Float>,
    val crestRingSecondaryDeg: State<Float>,
    val crestSparkle: State<Float>,
    val titleGlow: State<Float>,
    val dividerSweep: State<Float>,
    val btnPrimaryShift: State<Float>,
    val btnPrimaryPulse: State<Float>,
    val btnCreateBorder: State<Float>,
    val btnGuestGlow: State<Float>
) {
    fun captureFrozenSnapshot(): WelcomeAmbientState = WelcomeAmbientState(
        isActive = false,
        bgBreath = ConstantFloatState(bgBreath.value),
        bgGlowViolet = ConstantFloatState(bgGlowViolet.value),
        bgDriftRad = ConstantFloatState(bgDriftRad.value),
        bgStreaks = ConstantFloatState(bgStreaks.value),
        bgParticlesSlow = ConstantFloatState(bgParticlesSlow.value),
        bgParticlesFast = ConstantFloatState(bgParticlesFast.value),
        bgFlare = ConstantFloatState(bgFlare.value),
        crestHalo = ConstantFloatState(crestHalo.value),
        crestRingPrimaryDeg = ConstantFloatState(crestRingPrimaryDeg.value),
        crestRingSecondaryDeg = ConstantFloatState(crestRingSecondaryDeg.value),
        crestSparkle = ConstantFloatState(crestSparkle.value),
        titleGlow = ConstantFloatState(titleGlow.value),
        dividerSweep = ConstantFloatState(dividerSweep.value),
        btnPrimaryShift = ConstantFloatState(btnPrimaryShift.value),
        btnPrimaryPulse = ConstantFloatState(btnPrimaryPulse.value),
        btnCreateBorder = ConstantFloatState(btnCreateBorder.value),
        btnGuestGlow = ConstantFloatState(btnGuestGlow.value)
    )

    companion object {
        /** Refined, serene static lighting used when reduced motion is enabled. */
        val Static = WelcomeAmbientState(
            isActive = false,
            bgBreath = ConstantFloatState(0.50f),
            bgGlowViolet = ConstantFloatState(0.52f),
            bgDriftRad = ConstantFloatState(0f),
            bgStreaks = ConstantFloatState(-1f),
            bgParticlesSlow = ConstantFloatState(-1f),
            bgParticlesFast = ConstantFloatState(-1f),
            bgFlare = ConstantFloatState(-1f),
            crestHalo = ConstantFloatState(0.58f),
            crestRingPrimaryDeg = ConstantFloatState(32f),
            crestRingSecondaryDeg = ConstantFloatState(212f),
            crestSparkle = ConstantFloatState(-1f),
            titleGlow = ConstantFloatState(0.45f),
            dividerSweep = ConstantFloatState(-1f),
            btnPrimaryShift = ConstantFloatState(0.32f),
            btnPrimaryPulse = ConstantFloatState(0.48f),
            btnCreateBorder = ConstantFloatState(-1f),
            btnGuestGlow = ConstantFloatState(0.50f)
        )
    }
}

private class AmbientFrozenHolder {
    var lastLive: WelcomeAmbientState? = null
    var frozen: WelcomeAmbientState = WelcomeAmbientState.Static
}

@Composable
internal fun rememberWelcomeAmbientState(
    active: Boolean,
    reducedMotion: Boolean
): WelcomeAmbientState {
    val holder = remember { AmbientFrozenHolder() }

    if (!active) {
        if (reducedMotion) {
            holder.lastLive = null
            holder.frozen = WelcomeAmbientState.Static
        } else {
            val previousLive = holder.lastLive
            if (previousLive != null) {
                holder.frozen = Snapshot.withoutReadObservation {
                    previousLive.captureFrozenSnapshot()
                }
                holder.lastLive = null
            }
        }
        return holder.frozen
    }

    val transition = rememberInfiniteTransition(label = "welcome_ambient_transition")
    val bgBreath = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.BG_BREATH_MS, easing = SineInOutEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bg_breath"
    )
    val bgGlowViolet = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.BG_GLOW_VIOLET_MS, easing = SineInOutEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bg_glow_violet"
    )
    val bgDriftRad = transition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.BG_DRIFT_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bg_drift_rad"
    )
    val bgStreaks = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.BG_STREAKS_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bg_streaks"
    )
    val bgParticlesSlow = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.BG_PARTICLES_SLOW_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bg_particles_slow"
    )
    val bgParticlesFast = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.BG_PARTICLES_FAST_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bg_particles_fast"
    )
    val bgFlare = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.BG_FLARE_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bg_flare"
    )
    val crestHalo = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.CREST_HALO_MS, easing = SineInOutEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "crest_halo"
    )
    val crestRingPrimaryDeg = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.CREST_RING_PRIMARY_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "crest_ring_primary"
    )
    val crestRingSecondaryDeg = transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.CREST_RING_SECONDARY_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "crest_ring_secondary"
    )
    val crestSparkle = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.CREST_SPARKLE_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "crest_sparkle"
    )
    val titleGlow = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.TITLE_GLOW_MS, easing = SineInOutEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "title_glow"
    )
    val dividerSweep = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.DIVIDER_SWEEP_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "divider_sweep"
    )
    val btnPrimaryShift = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.BTN_PRIMARY_SHIFT_MS, easing = SineInOutEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "btn_primary_shift"
    )
    val btnPrimaryPulse = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.BTN_PRIMARY_PULSE_MS, easing = SineInOutEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "btn_primary_pulse"
    )
    val btnCreateBorder = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.BTN_CREATE_BORDER_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "btn_create_border"
    )
    val btnGuestGlow = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(WelcomeAmbientMotionSpec.BTN_GUEST_GLOW_MS, easing = SineInOutEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "btn_guest_glow"
    )

    val live = remember(transition) {
        WelcomeAmbientState(
            isActive = true,
            bgBreath = bgBreath,
            bgGlowViolet = bgGlowViolet,
            bgDriftRad = bgDriftRad,
            bgStreaks = bgStreaks,
            bgParticlesSlow = bgParticlesSlow,
            bgParticlesFast = bgParticlesFast,
            bgFlare = bgFlare,
            crestHalo = crestHalo,
            crestRingPrimaryDeg = crestRingPrimaryDeg,
            crestRingSecondaryDeg = crestRingSecondaryDeg,
            crestSparkle = crestSparkle,
            titleGlow = titleGlow,
            dividerSweep = dividerSweep,
            btnPrimaryShift = btnPrimaryShift,
            btnPrimaryPulse = btnPrimaryPulse,
            btnCreateBorder = btnCreateBorder,
            btnGuestGlow = btnGuestGlow
        )
    }
    holder.lastLive = live
    return live
}

/**
 * Full-bleed atmospheric backdrop rendered strictly in the draw phase with cached brushes:
 * contrast-safe scrim, breathing/drifting blue & violet stadium orbs, diagonal sweeping light
 * streaks, 3-layer ascending particles (22 total), occasional glints, and subtle court arc.
 */
@Composable
internal fun WelcomeStadiumAtmosphereOverlay(
    ambient: WelcomeAmbientState,
    modifier: Modifier = Modifier,
    drawScrim: Boolean = true
) {
    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val scrimBrush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to WelcomeAbyss.copy(alpha = 0.42f),
                    0.34f to WelcomeMidnightNavy.copy(alpha = 0.54f),
                    0.66f to WelcomeAbyss.copy(alpha = 0.85f),
                    1.00f to WelcomeAbyss.copy(alpha = 0.96f)
                )
            )
            val blueOrbRadius = (w * 0.82f).coerceAtLeast(1f)
            val blueOrbBrush = Brush.radialGradient(
                colors = listOf(
                    WelcomeElectricBlue.copy(alpha = 0.34f),
                    WelcomeElectricCyan.copy(alpha = 0.12f),
                    Color.Transparent
                ),
                center = Offset.Zero,
                radius = blueOrbRadius
            )
            val violetOrbRadius = (w * 0.85f).coerceAtLeast(1f)
            val violetOrbBrush = Brush.radialGradient(
                colors = listOf(
                    WelcomeElectricVioletBright.copy(alpha = 0.36f),
                    WelcomeElectricViolet.copy(alpha = 0.14f),
                    Color.Transparent
                ),
                center = Offset.Zero,
                radius = violetOrbRadius
            )
            val centerOrbRadius = (w * 0.68f).coerceAtLeast(1f)
            val centerOrbBrush = Brush.radialGradient(
                colors = listOf(WelcomeIndigoAccent.copy(alpha = 0.22f), Color.Transparent),
                center = Offset.Zero,
                radius = centerOrbRadius
            )
            val arcDiameter = w * 1.35f
            val arcTopLeft = Offset((w - arcDiameter) / 2f, h * 0.78f)
            val arcSize = Size(arcDiameter, arcDiameter * 0.62f)
            val arcStroke = Stroke(width = 1.dp.toPx())
            val guideStroke = 1.dp.toPx()

            onDrawBehind {
                if (drawScrim) {
                    drawRect(brush = scrimBrush)
                }

                val breath = ambient.bgBreath.value
                val violetBreath = ambient.bgGlowViolet.value
                val drift = ambient.bgDriftRad.value
                val cosD = cos(drift)
                val sinD = sin(drift)

                // Drifting electric blue floodlight orb (left)
                translate(left = w * (0.12f + 0.08f * cosD), top = h * (0.26f + 0.05f * sinD)) {
                    scale(scale = 0.86f + 0.14f * breath, pivot = Offset.Zero) {
                        drawCircle(
                            brush = blueOrbBrush,
                            radius = blueOrbRadius,
                            center = Offset.Zero,
                            alpha = 0.42f + 0.36f * breath
                        )
                    }
                }

                // Counter-drifting electric violet floodlight orb (right)
                translate(left = w * (0.88f - 0.07f * sinD), top = h * (0.30f + 0.06f * cosD)) {
                    scale(scale = 0.86f + 0.14f * violetBreath, pivot = Offset.Zero) {
                        drawCircle(
                            brush = violetOrbBrush,
                            radius = violetOrbRadius,
                            center = Offset.Zero,
                            alpha = 0.44f + 0.38f * violetBreath
                        )
                    }
                }

                // Subtle central arena uplift tying top & bottom together
                translate(left = w * 0.50f, top = h * (0.62f - 0.02f * cosD)) {
                    drawCircle(
                        brush = centerOrbBrush,
                        radius = centerOrbRadius,
                        center = Offset.Zero,
                        alpha = 0.28f + 0.26f * ((breath + violetBreath) * 0.5f)
                    )
                }

                // Whisper-soft structural diagonal guides (always present, including static mode)
                drawLine(
                    color = WelcomeElectricCyan.copy(alpha = 0.07f),
                    start = Offset(0f, h * 0.22f),
                    end = Offset(w * 0.54f, h * 0.45f),
                    strokeWidth = guideStroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = WelcomeVioletGlow.copy(alpha = 0.08f),
                    start = Offset(w, h * 0.20f),
                    end = Offset(w * 0.46f, h * 0.43f),
                    strokeWidth = guideStroke,
                    cap = StrokeCap.Round
                )

                // Traveling diagonal luminous streaks
                val streakClock = ambient.bgStreaks.value
                if (streakClock >= 0f) {
                    drawDiagonalStreaks(w, h, streakClock)
                }

                // Ascending 3-depth luminous particles (22 deterministic particles)
                val slowClock = ambient.bgParticlesSlow.value
                val fastClock = ambient.bgParticlesFast.value
                if (slowClock >= 0f && fastClock >= 0f) {
                    drawAscendingParticles(w, h, slowClock, fastClock)
                }

                // Occasional discreet upper-stadium lens glints
                val flareClock = ambient.bgFlare.value
                if (flareClock >= 0f) {
                    drawStadiumFlares(w, h, flareClock)
                }

                // Subtle breathing court-arc silhouette framing the lower edge
                drawArc(
                    color = WelcomeVioletGlow.copy(alpha = 0.06f + 0.06f * violetBreath),
                    startAngle = 195f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = arcStroke
                )
            }
        }
    )
}

private fun DrawScope.drawDiagonalStreaks(w: Float, h: Float, clock: Float) {
    val streaks = WelcomeAmbientMotionSpec.streaks
    for (i in streaks.indices) {
        val s = streaks[i]
        val p = WelcomeAmbientMotionSpec.positiveMod(clock * s.speedMultiplier + s.phase, 1f)
        val env = sin(p * PI).toFloat()
        val alpha = s.maxAlpha * env * env
        if (alpha <= 0.01f) continue

        val headT = -s.lengthFraction + p * (1f + s.lengthFraction * 2f)
        val tailT = headT - s.lengthFraction
        val fromLeft = s.isCyan
        val startX = if (fromLeft) w * (-0.10f + 1.20f * tailT) else w * (1.10f - 1.20f * tailT)
        val endX = if (fromLeft) w * (-0.10f + 1.20f * headT) else w * (1.10f - 1.20f * headT)
        val startY = h * (s.startYFraction + (s.endYFraction - s.startYFraction) * tailT)
        val endY = h * (s.startYFraction + (s.endYFraction - s.startYFraction) * headT)
        val coreColor = if (s.isCyan) WelcomeElectricCyan else WelcomeVioletGlow
        val strokePx = s.strokeDp.dp.toPx()

        drawLine(
            color = coreColor.copy(alpha = alpha * 0.28f),
            start = Offset(startX, startY),
            end = Offset(endX, endY),
            strokeWidth = strokePx * 3.4f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = coreColor.copy(alpha = alpha),
            start = Offset(startX, startY),
            end = Offset(endX, endY),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawAscendingParticles(w: Float, h: Float, slowClock: Float, fastClock: Float) {
    val particles = WelcomeAmbientMotionSpec.particles
    for (i in particles.indices) {
        val pt = particles[i]
        val baseClock = if (pt.useFastClock) fastClock else slowClock
        val yNorm = WelcomeAmbientMotionSpec.positiveMod(pt.yOffset - baseClock * pt.speedMultiplier, 1f)
        val edgeFade = when {
            yNorm < 0.14f -> yNorm / 0.14f
            yNorm > 0.88f -> (1f - yNorm) / 0.12f
            else -> 1f
        }
        val alpha = pt.maxAlpha * edgeFade
        if (alpha <= 0.01f) continue

        val swayPx = sin(yNorm * TWO_PI + pt.swayPhase) * pt.swayDp.dp.toPx()
        val cx = w * pt.xFraction + swayPx
        val cy = h * yNorm
        val radiusPx = pt.radiusDp.dp.toPx()
        val color = if (pt.isCyan) WelcomeElectricCyan else WelcomeVioletGlow

        if (pt.hasHalo) {
            drawCircle(
                color = color.copy(alpha = alpha * 0.26f),
                radius = radiusPx * 2.8f,
                center = Offset(cx, cy)
            )
        }
        drawCircle(
            color = color.copy(alpha = alpha),
            radius = radiusPx,
            center = Offset(cx, cy)
        )
    }
}

private fun DrawScope.drawStadiumFlares(w: Float, h: Float, clock: Float) {
    val flares = WelcomeAmbientMotionSpec.stadiumFlares
    for (i in flares.indices) {
        val f = flares[i]
        val pulse = WelcomeAmbientMotionSpec.pulseWindow(clock, f.phase, window = 0.22f)
        if (pulse <= 0.02f) continue
        val color = if (f.isCyan) WelcomeElectricCyan else WelcomeBorderSoft
        drawStarGlint(
            center = Offset(w * f.xFraction, h * f.yFraction),
            armPx = f.sizeDp.dp.toPx() * (0.65f + 0.35f * pulse),
            color = color,
            alpha = 0.58f * pulse
        )
    }
}

private fun DrawScope.drawStarGlint(center: Offset, armPx: Float, color: Color, alpha: Float) {
    val strokePx = (armPx * 0.16f).coerceIn(0.9f, 2.2f)
    drawCircle(color = color.copy(alpha = alpha * 0.30f), radius = armPx * 0.72f, center = center)
    drawLine(
        color = color.copy(alpha = alpha),
        start = Offset(center.x - armPx, center.y),
        end = Offset(center.x + armPx, center.y),
        strokeWidth = strokePx,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color.copy(alpha = alpha),
        start = Offset(center.x, center.y - armPx),
        end = Offset(center.x, center.y + armPx),
        strokeWidth = strokePx,
        cap = StrokeCap.Round
    )
    drawCircle(color = Color.White.copy(alpha = alpha), radius = strokePx * 0.85f, center = center)
}

/**
 * Official SAL crest framed strictly on the outside by a breathing violet/blue halo, two
 * independently rotating luminous rings, and occasional orbital glints. The official crest
 * asset itself is never rotated, recolored, deformed, or obscured.
 */
@Composable
internal fun WelcomeCrestEmblem(
    crestSizeDp: Int,
    ambient: WelcomeAmbientState,
    modifier: Modifier = Modifier
) {
    val staticInnerRing = remember {
        Brush.linearGradient(
            colors = listOf(
                WelcomeElectricCyan.copy(alpha = 0.72f),
                WelcomeElectricBlue.copy(alpha = 0.85f),
                WelcomeElectricVioletBright,
                WelcomeVioletGlow.copy(alpha = 0.85f)
            )
        )
    }

    Box(
        modifier = modifier
            .drawWithCache {
                val boxCenter = Offset(size.width * 0.5f, size.height * 0.5f)
                val baseRadius = size.maxDimension * 0.5f
                val maxHaloRadius = (baseRadius * 2.05f).coerceAtLeast(1f)
                val primaryRingRadius = baseRadius + 6.5.dp.toPx()
                val secondaryRingRadius = baseRadius + 14.dp.toPx()
                val sparkleOrbitRadius = baseRadius + 11.dp.toPx()

                val haloBrush = Brush.radialGradient(
                    colors = listOf(
                        WelcomeElectricVioletBright.copy(alpha = 0.52f),
                        WelcomeElectricBlue.copy(alpha = 0.24f),
                        WelcomeIndigoDeep.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = boxCenter,
                    radius = maxHaloRadius
                )
                val primarySweep = Brush.sweepGradient(
                    colorStops = arrayOf(
                        0.00f to Color.Transparent,
                        0.16f to WelcomeElectricCyan.copy(alpha = 0.82f),
                        0.34f to WelcomeElectricBlue,
                        0.55f to WelcomeElectricVioletBright,
                        0.72f to WelcomeVioletGlow,
                        0.82f to Color.White.copy(alpha = 0.90f),
                        0.92f to WelcomeElectricViolet.copy(alpha = 0.25f),
                        1.00f to Color.Transparent
                    ),
                    center = boxCenter
                )
                val primaryGlowStroke = Stroke(width = 5.5.dp.toPx(), cap = StrokeCap.Round)
                val primaryCoreStroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                val secondaryTrackStroke = Stroke(width = 0.9.dp.toPx())
                val secondaryArcStroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                val secondaryTopLeft = Offset(boxCenter.x - secondaryRingRadius, boxCenter.y - secondaryRingRadius)
                val secondarySize = Size(secondaryRingRadius * 2f, secondaryRingRadius * 2f)
                val glintArmPx = 5.5.dp.toPx()

                onDrawBehind {
                    val halo = ambient.crestHalo.value
                    val primaryDeg = ambient.crestRingPrimaryDeg.value
                    val secondaryDeg = ambient.crestRingSecondaryDeg.value
                    val sparkleClock = ambient.crestSparkle.value

                    // Breathing outer halo behind the emblem
                    scale(scale = 0.86f + 0.14f * halo, pivot = center) {
                        drawCircle(
                            brush = haloBrush,
                            radius = maxHaloRadius,
                            center = center,
                            alpha = 0.56f + 0.40f * halo
                        )
                    }

                    // Primary luminous rotating ring
                    rotate(degrees = primaryDeg, pivot = center) {
                        drawCircle(
                            brush = primarySweep,
                            radius = primaryRingRadius,
                            center = center,
                            alpha = 0.28f + 0.16f * halo,
                            style = primaryGlowStroke
                        )
                        drawCircle(
                            brush = primarySweep,
                            radius = primaryRingRadius,
                            center = center,
                            alpha = 0.78f + 0.18f * halo,
                            style = primaryCoreStroke
                        )
                    }

                    // Secondary fainter outer ring with independent counter-rotation
                    drawCircle(
                        color = WelcomeVioletGlow.copy(alpha = 0.12f),
                        radius = secondaryRingRadius,
                        center = center,
                        style = secondaryTrackStroke
                    )
                    rotate(degrees = secondaryDeg, pivot = center) {
                        drawArc(
                            color = WelcomeElectricCyan.copy(alpha = 0.30f + 0.16f * halo),
                            startAngle = 12f,
                            sweepAngle = 76f,
                            useCenter = false,
                            topLeft = secondaryTopLeft,
                            size = secondarySize,
                            style = secondaryArcStroke
                        )
                        drawArc(
                            color = WelcomeVioletGlow.copy(alpha = 0.28f + 0.16f * halo),
                            startAngle = 196f,
                            sweepAngle = 54f,
                            useCenter = false,
                            topLeft = secondaryTopLeft,
                            size = secondarySize,
                            style = secondaryArcStroke
                        )
                    }

                    // Occasional discreet orbital glints strictly outside the crest border
                    if (sparkleClock >= 0f) {
                        val angles = WelcomeAmbientMotionSpec.crestSparkleAnglesDeg
                        val phases = WelcomeAmbientMotionSpec.crestSparklePhases
                        for (i in angles.indices) {
                            val pulse = WelcomeAmbientMotionSpec.pulseWindow(sparkleClock, phases[i], window = 0.26f)
                            if (pulse <= 0.02f) continue
                            val rad = ((angles[i] + primaryDeg * 0.25f) * PI / 180.0).toFloat()
                            val pt = Offset(
                                x = center.x + cos(rad) * sparkleOrbitRadius,
                                y = center.y + sin(rad) * sparkleOrbitRadius
                            )
                            drawStarGlint(
                                center = pt,
                                armPx = glintArmPx * (0.6f + 0.4f * pulse),
                                color = if (i % 2 == 0) WelcomeElectricCyan else WelcomeBorderSoft,
                                alpha = 0.78f * pulse
                            )
                        }
                    }
                }
            }
            .shadow(
                elevation = 16.dp,
                shape = CircleShape,
                ambientColor = WelcomeElectricVioletBright,
                spotColor = WelcomeElectricBlue
            )
            .clip(CircleShape)
            .background(WelcomeMidnightNavy)
            .border(width = 2.5.dp, brush = staticInnerRing, shape = CircleShape)
            .padding(5.dp)
            .clip(CircleShape)
            .background(Color.White)
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        OfficialCrestBadge(sizeDp = crestSizeDp)
    }
}

/** Decorative horizontal gradient rule with a soft luminous highlight sweeping across it. */
@Composable
internal fun WelcomeLuminousDivider(
    width: Dp,
    height: Dp,
    sweepState: State<Float>,
    phaseOffset: Float = 0f,
    softEdges: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(50))
            .drawWithCache {
                val w = size.width.coerceAtLeast(1f)
                val baseBrush = if (softEdges) {
                    Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, WelcomeVioletGlow.copy(alpha = 0.50f), Color.Transparent)
                    )
                } else {
                    Brush.horizontalGradient(
                        colors = listOf(WelcomeElectricBlue, WelcomeElectricVioletBright, WelcomeVioletGlow)
                    )
                }
                val highlightWidth = (w * 0.48f).coerceAtLeast(1f)
                val highlightBrush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        WelcomeElectricCyan.copy(alpha = 0.65f),
                        Color.White.copy(alpha = 0.92f),
                        WelcomeVioletGlow.copy(alpha = 0.65f),
                        Color.Transparent
                    ),
                    startX = 0f,
                    endX = highlightWidth
                )
                onDrawBehind {
                    drawRect(brush = baseBrush)
                    val raw = sweepState.value
                    if (raw >= 0f) {
                        val p = WelcomeAmbientMotionSpec.positiveMod(raw + phaseOffset, 1f)
                        val env = sin(p * PI).toFloat()
                        val offsetX = -highlightWidth + p * (w + highlightWidth)
                        translate(left = offsetX) {
                            drawRect(
                                brush = highlightBrush,
                                size = Size(highlightWidth, size.height),
                                alpha = (if (softEdges) 0.72f else 0.92f) * env
                            )
                        }
                    }
                }
            }
    )
}

/**
 * Cached [drawWithCache] modifier that draws the continuous luminous violet beam orbiting the
 * rounded-rectangle perimeter of the "Crear cuenta" button via [PathMeasure] (zero allocations
 * per frame, constant travel speed around straight edges and corners).
 */
internal fun Modifier.welcomeOrbitingBorder(
    cornerRadius: Dp,
    progressState: State<Float>,
    baseAlpha: Float
): Modifier = drawWithCache {
    val radiusPx = cornerRadius.toPx()
    val inset = 0.8.dp.toPx()
    val outlinePath = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(inset, inset, size.width - inset, size.height - inset),
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )
        )
    }
    val measure = PathMeasure().apply { setPath(outlinePath, forceClosed = false) }
    val totalLength = measure.length.coerceAtLeast(1f)
    val baseBrush = Brush.horizontalGradient(
        colors = listOf(
            Color.White.copy(alpha = baseAlpha),
            WelcomeBorderSoft.copy(alpha = baseAlpha),
            Color.White.copy(alpha = baseAlpha * 0.86f)
        )
    )
    val baseStroke = Stroke(width = 1.2.dp.toPx())
    val haloStroke = Stroke(width = 4.6.dp.toPx(), cap = StrokeCap.Round)
    val midStroke = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
    val coreStroke = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round)
    val segA = Path()
    val segB = Path()

    onDrawWithContent {
        drawContent()
        drawPath(path = outlinePath, brush = baseBrush, style = baseStroke)

        val p = progressState.value
        if (p >= 0f) {
            val head = p * totalLength
            val trailLen = totalLength * 0.22f
            val coreLen = totalLength * 0.085f
            drawWrappedSegment(measure, totalLength, head - trailLen, head, segA, segB, WelcomeElectricVioletBright.copy(alpha = 0.34f), haloStroke)
            drawWrappedSegment(measure, totalLength, head - trailLen * 0.72f, head, segA, segB, WelcomeVioletGlow.copy(alpha = 0.86f), midStroke)
            drawWrappedSegment(measure, totalLength, head - coreLen, head, segA, segB, Color.White.copy(alpha = 0.92f), coreStroke)
        }
    }
}

private fun DrawScope.drawWrappedSegment(
    measure: PathMeasure,
    totalLength: Float,
    rawStart: Float,
    rawEnd: Float,
    segA: Path,
    segB: Path,
    color: Color,
    stroke: Stroke
) {
    segA.rewind()
    segB.rewind()
    val start = WelcomeAmbientMotionSpec.positiveMod(rawStart, totalLength)
    val end = WelcomeAmbientMotionSpec.positiveMod(rawEnd, totalLength)
    if (start < end) {
        measure.getSegment(start, end, segA, startWithMoveTo = true)
        drawPath(path = segA, color = color, style = stroke)
    } else {
        measure.getSegment(start, totalLength, segA, startWithMoveTo = true)
        measure.getSegment(0f, end, segB, startWithMoveTo = true)
        drawPath(path = segA, color = color, style = stroke)
        drawPath(path = segB, color = color, style = stroke)
    }
}

/**
 * Helper drawing the shifting violet-indigo-blue gradient fill for the primary "Iniciar sesión"
 * button without allocating brushes per frame.
 */
internal fun Modifier.welcomePrimaryButtonAuraAndFill(
    cornerRadius: Dp,
    shiftState: State<Float>,
    pulseState: State<Float>,
    pressed: Boolean,
    hovered: Boolean
): Modifier = drawWithCache {
    val radiusPx = cornerRadius.toPx()
    val w = size.width.coerceAtLeast(1f)
    val h = size.height.coerceAtLeast(1f)
    val fillPath = Path().apply {
        addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(radiusPx, radiusPx)))
    }
    val wideBrush = Brush.horizontalGradient(
        colors = listOf(
            WelcomeElectricViolet,
            WelcomeIndigoAccent,
            WelcomeElectricBlue,
            WelcomeElectricVioletBright,
            WelcomeIndigoAccent,
            WelcomeElectricViolet
        ),
        startX = 0f,
        endX = w * 3f
    )
    val borderBrush = Brush.horizontalGradient(
        colors = listOf(
            WelcomeVioletGlow.copy(alpha = 0.78f),
            WelcomeElectricCyan.copy(alpha = 0.44f),
            WelcomeVioletGlow.copy(alpha = 0.78f)
        )
    )
    val topSheenBrush = Brush.verticalGradient(
        colors = listOf(Color.White.copy(alpha = 0.20f), Color.Transparent),
        startY = 0f,
        endY = h * 0.52f
    )
    val auraRadius = (w * 0.62f).coerceAtLeast(1f)
    val auraBrush = Brush.radialGradient(
        colors = listOf(
            WelcomeElectricVioletBright.copy(alpha = 0.52f),
            WelcomeElectricBlue.copy(alpha = 0.20f),
            Color.Transparent
        ),
        center = Offset(w * 0.5f, h * 0.5f),
        radius = auraRadius
    )
    val borderStroke = Stroke(width = 1.dp.toPx())
    val corner = CornerRadius(radiusPx, radiusPx)
    val auraPadX = 14.dp.toPx()
    val auraPadY = 10.dp.toPx()

    onDrawBehind {
        val pulse = pulseState.value
        val shift = shiftState.value

        // Pulsing exterior ambient glow (never changes layout size or triggers bounce)
        if (!pressed) {
            drawRoundRect(
                brush = auraBrush,
                topLeft = Offset(-auraPadX, -auraPadY),
                size = Size(w + auraPadX * 2f, h + auraPadY * 2f),
                cornerRadius = CornerRadius(radiusPx + auraPadY, radiusPx + auraPadY),
                alpha = (0.34f + 0.34f * pulse) * if (hovered) 1.15f else 1f
            )
        }

        // Smoothly shifting horizontal violet-blue gradient fill clipped to rounded rect
        clipPath(fillPath) {
            translate(left = -w * 2f * shift) {
                drawRect(brush = wideBrush, size = Size(w * 3f, h))
            }
            drawRect(brush = topSheenBrush, alpha = 0.60f + 0.35f * pulse)
            if (pressed) {
                drawRect(color = WelcomeAbyss.copy(alpha = 0.26f))
            }
        }

        // Crisp luminous perimeter border
        drawRoundRect(
            brush = borderBrush,
            cornerRadius = corner,
            alpha = 0.72f + 0.26f * pulse,
            style = borderStroke
        )
    }
}
