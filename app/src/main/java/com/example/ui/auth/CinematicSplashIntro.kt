package com.example.ui.auth

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.theme.BarlowCondensedFontFamily
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldSoft
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.SportBlack
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

enum class CinematicIntroMode {
    FULL,
    SHORT,
    REDUCED_MOTION
}

data class CinematicIntroTimings(
    val mode: CinematicIntroMode,
    val totalDurationMs: Int,
    val stadiumRevealEnd: Float,
    val crestRevealStart: Float,
    val crestRevealEnd: Float,
    val brandRevealStart: Float,
    val brandRevealEnd: Float,
    val exitFadeStart: Float,
    val exitFadeDurationMs: Int
)

/**
 * Pure, deterministic policy controlling intro playback mode, duration, and scene choreography.
 * Ensures the intro plays at most once per cold process start and respects reduced motion.
 */
object CinematicIntroPolicy {
    const val FULL_DURATION_MS = 2950
    const val SHORT_DURATION_MS = 1200
    const val REDUCED_MOTION_DURATION_MS = 220

    fun shouldShowIntro(alreadyPlayedThisProcess: Boolean): Boolean = !alreadyPlayedThisProcess

    fun resolveMode(
        hasSeenIntroBefore: Boolean,
        reducedMotion: Boolean
    ): CinematicIntroMode = when {
        reducedMotion -> CinematicIntroMode.REDUCED_MOTION
        hasSeenIntroBefore -> CinematicIntroMode.SHORT
        else -> CinematicIntroMode.FULL
    }

    fun timingsFor(mode: CinematicIntroMode): CinematicIntroTimings = when (mode) {
        CinematicIntroMode.FULL -> CinematicIntroTimings(
            mode = mode,
            totalDurationMs = FULL_DURATION_MS,
            stadiumRevealEnd = 0.30f,
            crestRevealStart = 0.18f,
            crestRevealEnd = 0.56f,
            brandRevealStart = 0.44f,
            brandRevealEnd = 0.78f,
            exitFadeStart = 0.84f,
            exitFadeDurationMs = 460
        )

        CinematicIntroMode.SHORT -> CinematicIntroTimings(
            mode = mode,
            totalDurationMs = SHORT_DURATION_MS,
            stadiumRevealEnd = 0.32f,
            crestRevealStart = 0.12f,
            crestRevealEnd = 0.56f,
            brandRevealStart = 0.38f,
            brandRevealEnd = 0.74f,
            exitFadeStart = 0.80f,
            exitFadeDurationMs = 280
        )

        CinematicIntroMode.REDUCED_MOTION -> CinematicIntroTimings(
            mode = mode,
            totalDurationMs = REDUCED_MOTION_DURATION_MS,
            stadiumRevealEnd = 0.0f,
            crestRevealStart = 0.0f,
            crestRevealEnd = 0.0f,
            brandRevealStart = 0.0f,
            brandRevealEnd = 0.0f,
            exitFadeStart = 1.0f,
            exitFadeDurationMs = 140
        )
    }

    /** Normalized [0f, 1f] progress inside a sub-window [start, end]. */
    fun segment(progress: Float, start: Float, end: Float): Float {
        if (end <= start) return if (progress >= end) 1f else 0f
        return ((progress - start) / (end - start)).coerceIn(0f, 1f)
    }

    /** Smooth ease-out cubic curve. */
    fun easeOutCubic(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        val inv = 1f - c
        return 1f - inv * inv * inv
    }

    /** Subtle sports-impact overshoot curve without excessive bounce. */
    fun easeOutBackSubtle(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        val c1 = 0.95f
        val c3 = c1 + 1f
        val x = c - 1f
        return (1f + c3 * x * x * x + c1 * x * x).coerceIn(0f, 1.08f)
    }
}

private data class ArenaParticleSeed(
    val xFraction: Float,
    val startYFraction: Float,
    val speed: Float,
    val radiusDp: Float,
    val driftAmplitude: Float,
    val phaseRad: Float,
    val maxAlpha: Float,
    val isGold: Boolean,
    val isRed: Boolean
)

private val ArenaParticles: List<ArenaParticleSeed> = listOf(
    ArenaParticleSeed(0.08f, 0.92f, 0.36f, 2.0f, 0.014f, 0.4f, 0.55f, isGold = false, isRed = false),
    ArenaParticleSeed(0.16f, 0.78f, 0.28f, 1.5f, 0.010f, 1.2f, 0.42f, isGold = true, isRed = false),
    ArenaParticleSeed(0.24f, 0.96f, 0.42f, 2.4f, 0.016f, 2.5f, 0.48f, isGold = false, isRed = false),
    ArenaParticleSeed(0.31f, 0.68f, 0.24f, 1.4f, 0.008f, 0.9f, 0.36f, isGold = false, isRed = true),
    ArenaParticleSeed(0.39f, 0.85f, 0.32f, 1.8f, 0.012f, 3.1f, 0.44f, isGold = true, isRed = false),
    ArenaParticleSeed(0.47f, 0.99f, 0.38f, 2.2f, 0.011f, 1.8f, 0.40f, isGold = false, isRed = false),
    ArenaParticleSeed(0.55f, 0.74f, 0.26f, 1.6f, 0.009f, 4.2f, 0.46f, isGold = true, isRed = false),
    ArenaParticleSeed(0.63f, 0.89f, 0.34f, 2.1f, 0.015f, 2.0f, 0.50f, isGold = false, isRed = false),
    ArenaParticleSeed(0.71f, 0.81f, 0.30f, 1.5f, 0.010f, 5.1f, 0.42f, isGold = false, isRed = true),
    ArenaParticleSeed(0.79f, 0.94f, 0.40f, 2.3f, 0.014f, 0.6f, 0.54f, isGold = true, isRed = false),
    ArenaParticleSeed(0.87f, 0.72f, 0.25f, 1.6f, 0.012f, 3.7f, 0.38f, isGold = false, isRed = false),
    ArenaParticleSeed(0.93f, 0.88f, 0.35f, 1.9f, 0.011f, 2.8f, 0.48f, isGold = false, isRed = false),
    ArenaParticleSeed(0.12f, 0.48f, 0.22f, 1.4f, 0.008f, 1.5f, 0.30f, isGold = false, isRed = false),
    ArenaParticleSeed(0.28f, 0.36f, 0.20f, 1.6f, 0.010f, 4.8f, 0.32f, isGold = true, isRed = false),
    ArenaParticleSeed(0.52f, 0.30f, 0.19f, 1.3f, 0.009f, 2.2f, 0.28f, isGold = false, isRed = false),
    ArenaParticleSeed(0.74f, 0.42f, 0.23f, 1.7f, 0.011f, 0.3f, 0.34f, isGold = true, isRed = false),
    ArenaParticleSeed(0.84f, 0.32f, 0.21f, 1.4f, 0.008f, 3.9f, 0.30f, isGold = false, isRed = false),
    ArenaParticleSeed(0.42f, 0.58f, 0.27f, 1.5f, 0.010f, 5.6f, 0.34f, isGold = false, isRed = true)
)

/**
 * Full-screen cinematic introduction for Sports Athletic Lambayeque.
 *
 * Scenes:
 * 1. Stadium reveal with progressive volumetric electric-blue, red, and gold arena spotlights + particles.
 * 2. Official transparent crest reveal (no white background box) with ambient blue/gold halo & specular arc.
 * 3. Brand typography (`SPORTS ATHLETIC` / `LAMBAYEQUE`), luminous divider, and slogan.
 * 4. Brief hold, lighting softening, and continuous handoff to the already-mounted root destination.
 */
@Composable
fun CinematicSplashIntro(
    mode: CinematicIntroMode,
    onIntroFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val timings = remember(mode) { CinematicIntroPolicy.timingsFor(mode) }
    val progressAnim = remember(mode) {
        Animatable(if (mode == CinematicIntroMode.REDUCED_MOTION) 0.78f else 0f)
    }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(mode, lifecycleOwner) {
        if (mode == CinematicIntroMode.REDUCED_MOTION) {
            delay(timings.totalDurationMs.toLong())
            onIntroFinished()
        } else {
            progressAnim.snapTo(0f)
            progressAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = timings.totalDurationMs,
                    easing = LinearEasing
                )
            )
            onIntroFinished()
        }
    }

    val progress = progressAnim.value
    val isReduced = mode == CinematicIntroMode.REDUCED_MOTION

    // Scene choreography scalars
    val stadiumT = if (isReduced) 1f else CinematicIntroPolicy.easeOutCubic(
        CinematicIntroPolicy.segment(progress, 0f, timings.stadiumRevealEnd)
    )
    val crestRawT = if (isReduced) 1f else CinematicIntroPolicy.segment(
        progress,
        timings.crestRevealStart,
        timings.crestRevealEnd
    )
    val crestAlpha = if (isReduced) 1f else CinematicIntroPolicy.easeOutCubic(crestRawT)
    val crestScale = if (isReduced) 1f else {
        0.74f + 0.26f * CinematicIntroPolicy.easeOutBackSubtle(crestRawT)
    }

    val brandT = if (isReduced) 1f else CinematicIntroPolicy.easeOutCubic(
        CinematicIntroPolicy.segment(progress, timings.brandRevealStart, timings.brandRevealEnd)
    )
    val sloganT = if (isReduced) 1f else CinematicIntroPolicy.easeOutCubic(
        CinematicIntroPolicy.segment(
            progress,
            timings.brandRevealStart + 0.12f,
            (timings.brandRevealEnd + 0.06f).coerceAtMost(timings.exitFadeStart)
        )
    )
    val exitSoftenT = if (isReduced) 0f else CinematicIntroPolicy.easeOutCubic(
        CinematicIntroPolicy.segment(progress, timings.exitFadeStart, 1f)
    )

    val brandTopText = stringResource(R.string.splash_brand_top)
    val brandBottomText = stringResource(R.string.splash_brand_bottom)
    val sloganText = stringResource(R.string.splash_slogan)
    val crestCd = stringResource(R.string.splash_crest_cd)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(SportBlack)
            .testTag("cinematic_splash_intro")
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "$brandTopText $brandBottomText. $sloganText"
            }
    ) {
        val minDim = min(maxWidth, maxHeight)
        val isCompactHeight = maxHeight < 520.dp
        val crestSize = (minDim * if (isCompactHeight) 0.34f else 0.48f)
            .coerceIn(132.dp, 236.dp)
        val titleSizeSp = when {
            isCompactHeight -> 30f
            minDim >= 520.dp -> 48f
            else -> 38f
        }
        val subtitleSizeSp = when {
            isCompactHeight -> 19f
            minDim >= 520.dp -> 28f
            else -> 23f
        }
        val sloganSizeSp = when {
            isCompactHeight -> 10.5f
            minDim >= 520.dp -> 13f
            else -> 11.5f
        }

        // Layer 1: Edge-to-edge night basketball stadium with subtle cinematic zoom-out
        Image(
            painter = painterResource(id = R.drawable.img_welcome_stadium_1797523971026),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val kenBurns = if (isReduced) 1.0f else 1.09f - 0.08f * progress
                    scaleX = kenBurns
                    scaleY = kenBurns
                    alpha = (0.12f + 0.72f * stadiumT) * (1f - 0.25f * exitSoftenT)
                }
        )

        // Layer 2: Rich dark vignette gradient to anchor contrast and preserve sports depth
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to WelcomeAbyss.copy(alpha = 0.88f),
                        0.32f to NavyDeep.copy(alpha = 0.56f),
                        0.58f to SportBlack.copy(alpha = 0.68f),
                        0.82f to NavyDeep.copy(alpha = 0.88f),
                        1.00f to SportBlack.copy(alpha = 0.96f)
                    )
                )
        )

        // Layer 3: Volumetric spotlights + subtle floating arena particles + ambient ring glow
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = 1f - 0.45f * exitSoftenT
                }
        ) {
            drawVolumetricArenaLighting(
                stadiumT = stadiumT,
                crestT = crestAlpha,
                progress = progress,
                isReduced = isReduced
            )
            if (!isReduced) {
                drawFloatingArenaParticles(
                    progress = progress,
                    visibility = (0.35f + 0.65f * stadiumT)
                )
            }
        }

        // Layer 4: Foreground brand centerpiece inside system safe bars
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = if (isCompactHeight) 16.dp else 28.dp)
                .graphicsLayer {
                    val gentleExitScale = 1f + 0.03f * exitSoftenT
                    scaleX = gentleExitScale
                    scaleY = gentleExitScale
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Crest stage with ambient halo and luminous sweeping arc strictly BEHIND the transparent PNG
            Box(
                modifier = Modifier
                    .size(crestSize + 52.dp)
                    .graphicsLayer {
                        scaleX = crestScale
                        scaleY = crestScale
                        alpha = crestAlpha
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerOffset = Offset(size.width * 0.5f, size.height * 0.5f)
                    val radius = size.minDimension * 0.46f

                    // Electric blue + navy outer radial glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.00f to GoldAccent.copy(alpha = 0.28f * crestAlpha),
                                0.38f to WelcomeElectricBlue.copy(alpha = 0.30f * crestAlpha),
                                0.68f to WelcomeElectricCyan.copy(alpha = 0.12f * crestAlpha),
                                1.00f to Color.Transparent
                            ),
                            center = centerOffset,
                            radius = radius * 1.35f
                        ),
                        radius = radius * 1.35f,
                        center = centerOffset
                    )

                    // Subtle thin outer halo ring with rotating energy arc
                    drawCircle(
                        color = WelcomeElectricCyan.copy(alpha = 0.18f * crestAlpha),
                        radius = radius * 0.96f,
                        center = centerOffset,
                        style = Stroke(width = 1.dp.toPx())
                    )
                    if (!isReduced) {
                        val spinDeg = progress * 190f - 45f
                        rotate(degrees = spinDeg, pivot = centerOffset) {
                            drawArc(
                                brush = Brush.sweepGradient(
                                    colorStops = arrayOf(
                                        0.00f to Color.Transparent,
                                        0.18f to WelcomeElectricCyan.copy(alpha = 0.72f * crestAlpha),
                                        0.32f to GoldAccent.copy(alpha = 0.86f * crestAlpha),
                                        0.44f to SportRed.copy(alpha = 0.55f * crestAlpha),
                                        0.56f to Color.Transparent,
                                        1.00f to Color.Transparent
                                    ),
                                    center = centerOffset
                                ),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                    }
                }

                // Official crest — transparent RGBA PNG with ZERO white box or circle background
                Image(
                    painter = painterResource(id = R.drawable.img_logo_official_transparent),
                    contentDescription = crestCd,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(crestSize)
                        .testTag("cinematic_splash_crest")
                )
            }

            Spacer(modifier = Modifier.height(if (isCompactHeight) 10.dp else 22.dp))

            // Brand wordmark lockup
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = brandT
                        translationY = if (isReduced) 0f else (1f - brandT) * 26.dp.toPx()
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = brandTopText,
                    style = TextStyle(
                        fontFamily = BarlowCondensedFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = titleSizeSp.sp,
                        lineHeight = (titleSizeSp * 0.98f).sp,
                        letterSpacing = 2.4.sp,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White, WelcomeTextPrimary, Color(0xFFDCEBFF))
                        )
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.testTag("cinematic_splash_title")
                )

                Text(
                    text = brandBottomText,
                    style = TextStyle(
                        fontFamily = BarlowCondensedFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = subtitleSizeSp.sp,
                        lineHeight = (subtitleSizeSp * 1.08f).sp,
                        letterSpacing = 5.4.sp,
                        brush = Brush.horizontalGradient(
                            colors = listOf(GoldSoft, GoldAccent, Color(0xFFF59E0B), GoldSoft)
                        )
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.testTag("cinematic_splash_subtitle")
                )

                Spacer(modifier = Modifier.height(if (isCompactHeight) 10.dp else 14.dp))

                // Luminous animated divider line expanding from center
                Box(
                    modifier = Modifier
                        .width(210.dp)
                        .height(2.5.dp)
                        .graphicsLayer {
                            scaleX = if (isReduced) 1f else (0.12f + 0.88f * sloganT)
                            alpha = sloganT
                        }
                        .background(
                            Brush.horizontalGradient(
                                0.00f to Color.Transparent,
                                0.22f to WelcomeElectricBlue,
                                0.50f to GoldAccent,
                                0.78f to SportRed,
                                1.00f to Color.Transparent
                            )
                        )
                )

                Spacer(modifier = Modifier.height(if (isCompactHeight) 8.dp else 12.dp))

                // Institutional slogan
                Text(
                    text = sloganText,
                    style = TextStyle(
                        fontFamily = PlusJakartaSansFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = sloganSizeSp.sp,
                        letterSpacing = 2.8.sp,
                        color = WelcomeTextSecondary
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .graphicsLayer {
                            alpha = sloganT
                            translationY = if (isReduced) 0f else (1f - sloganT) * 12.dp.toPx()
                        }
                        .testTag("cinematic_splash_slogan")
                )
            }
        }
    }
}

private fun DrawScope.drawVolumetricArenaLighting(
    stadiumT: Float,
    crestT: Float,
    progress: Float,
    isReduced: Boolean
) {
    val w = size.width
    val h = size.height
    val drift = if (isReduced) 0f else sin(progress * 2f * PI.toFloat()) * (w * 0.05f)

    // Left electric blue arena spotlight cone
    val leftAlpha = (0.18f + 0.24f * stadiumT).coerceIn(0f, 0.42f)
    val leftCone = Path().apply {
        moveTo(w * 0.14f, -h * 0.04f)
        lineTo(w * 0.28f, -h * 0.04f)
        lineTo(w * 0.70f + drift, h * 0.78f)
        lineTo(w * 0.06f + drift * 0.4f, h * 0.88f)
        close()
    }
    drawPath(
        path = leftCone,
        brush = Brush.verticalGradient(
            0.00f to WelcomeElectricCyan.copy(alpha = leftAlpha),
            0.42f to WelcomeElectricBlue.copy(alpha = leftAlpha * 0.55f),
            1.00f to Color.Transparent
        )
    )

    // Right warm gold / subtle crimson spotlight cone balancing the academy palette
    val rightAlpha = (0.14f + 0.22f * stadiumT).coerceIn(0f, 0.36f)
    val rightCone = Path().apply {
        moveTo(w * 0.74f, -h * 0.04f)
        lineTo(w * 0.88f, -h * 0.04f)
        lineTo(w * 0.96f - drift * 0.5f, h * 0.86f)
        lineTo(w * 0.32f - drift, h * 0.74f)
        close()
    }
    drawPath(
        path = rightCone,
        brush = Brush.verticalGradient(
            0.00f to GoldSoft.copy(alpha = rightAlpha * 0.85f),
            0.45f to SportRed.copy(alpha = rightAlpha * 0.38f),
            1.00f to Color.Transparent
        )
    )

    // Soft top stadium rim glow behind the lights
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                WelcomeElectricCyan.copy(alpha = 0.24f * stadiumT),
                WelcomeElectricBlue.copy(alpha = 0.10f * stadiumT),
                Color.Transparent
            ),
            center = Offset(w * 0.5f, h * 0.04f),
            radius = w * 0.85f
        ),
        radius = w * 0.85f,
        center = Offset(w * 0.5f, h * 0.04f)
    )

    // Subtle court floor horizon reflection intensifying during crest reveal
    val floorCenter = Offset(w * 0.5f, h * 0.94f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                WelcomeElectricBlue.copy(alpha = 0.20f * crestT),
                GoldAccent.copy(alpha = 0.10f * crestT),
                Color.Transparent
            ),
            center = floorCenter,
            radius = w * 0.72f
        ),
        radius = w * 0.72f,
        center = floorCenter
    )
}

private fun DrawScope.drawFloatingArenaParticles(
    progress: Float,
    visibility: Float
) {
    val w = size.width
    val h = size.height
    for (p in ArenaParticles) {
        val rawY = p.startYFraction - progress * p.speed
        val yFrac = ((rawY % 1f) + 1f) % 1f
        val sway = sin(progress * 2.4f * PI + p.phaseRad).toFloat() * p.driftAmplitude
        val xFrac = (p.xFraction + sway).coerceIn(0.02f, 0.98f)
        val fadeEdge = (yFrac * 5f).coerceIn(0f, 1f) * ((1f - yFrac) * 6f).coerceIn(0f, 1f)
        val alpha = p.maxAlpha * visibility * fadeEdge
        if (alpha <= 0.01f) continue

        val color = when {
            p.isGold -> GoldSoft.copy(alpha = alpha)
            p.isRed -> SportRed.copy(alpha = alpha * 0.85f)
            else -> WelcomeElectricCyan.copy(alpha = alpha)
        }
        val radiusPx = p.radiusDp.dp.toPx()
        val pos = Offset(xFrac * w, yFrac * h)
        drawCircle(color = color.copy(alpha = alpha * 0.28f), radius = radiusPx * 2.8f, center = pos)
        drawCircle(color = color, radius = radiusPx, center = pos)
    }
}
