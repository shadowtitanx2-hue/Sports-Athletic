package com.example.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarItemColors
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemColors
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.R
import com.example.ui.auth.WelcomeAmbientMotionSpec
import com.example.ui.auth.WelcomeStadiumAtmosphereOverlay
import com.example.ui.auth.rememberWelcomeAmbientState
import com.example.ui.publicsite.StaggeredEntrance
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.SportOutline
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeIndigoAccent
import com.example.ui.theme.WelcomeIndigoDeep
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeVioletGlow
import kotlin.math.sin

/**
 * Allows callers (including previews and tests) to toggle the shared infinite-loop ambient lighting
 * layer while still respecting system reduced-motion preferences and Android lifecycle state.
 */
val LocalCinematicAmbientEnabled = compositionLocalOf { true }

enum class CinematicBackdropIntensity(
    val overlayAlpha: Float,
    val photoAlpha: Float,
    val showStadiumPhoto: Boolean
) {
    HERO(overlayAlpha = 0.95f, photoAlpha = 0.28f, showStadiumPhoto = true),
    SUBTLE(overlayAlpha = 0.56f, photoAlpha = 0f, showStadiumPhoto = false)
}

private val CrestBreathEasing = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)

/**
 * Shared midnight-navy, electric-blue, and violet atmospheric backdrop reused by the public home
 * screen, all role dashboards, and gate/loading states. Reuses [WelcomeStadiumAtmosphereOverlay]
 * (draw-phase cached brushes, non-harmonic prime-ms cycles, zero per-frame recomposition, lifecycle
 * aware, reduced-motion safe) and never intercepts touch events.
 */
@Composable
fun CinematicBackground(
    intensity: CinematicBackdropIntensity = CinematicBackdropIntensity.SUBTLE,
    modifier: Modifier = Modifier,
    animationsEnabled: Boolean = LocalCinematicAmbientEnabled.current,
    content: @Composable BoxScope.() -> Unit
) {
    val reducedMotion = rememberPrefersReducedMotion()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isLifecycleVisible = lifecycleState.isAtLeast(Lifecycle.State.STARTED)

    val shouldRunAmbient = WelcomeAmbientMotionSpec.resolveShouldRun(
        animationsEnabled = animationsEnabled,
        reducedMotion = reducedMotion,
        isLifecycleVisible = isLifecycleVisible,
        isExiting = false
    )
    val ambient = rememberWelcomeAmbientState(
        active = shouldRunAmbient,
        reducedMotion = reducedMotion
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(WelcomeAbyss)
            .testTag("cinematic_background")
    ) {
        if (intensity.showStadiumPhoto && intensity.photoAlpha > 0f) {
            Image(
                painter = painterResource(id = R.drawable.img_welcome_stadium_1797523971026),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val breath = if (ambient.isActive) ambient.bgBreath.value else 0f
                        val drift = if (ambient.isActive) sin(ambient.bgDriftRad.value) else 0f
                        val scale = if (ambient.isActive) 1.03f + 0.02f * breath else 1.02f
                        scaleX = scale
                        scaleY = scale
                        translationX = drift * 10f
                        alpha = intensity.photoAlpha
                    }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to WelcomeMidnightNavy.copy(alpha = if (intensity.showStadiumPhoto) 0.72f else 0.92f),
                            0.46f to WelcomeIndigoDeep.copy(alpha = if (intensity.showStadiumPhoto) 0.66f else 0.88f),
                            1.00f to WelcomeAbyss.copy(alpha = 0.98f)
                        )
                    )
                )
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = intensity.overlayAlpha }
        ) {
            WelcomeStadiumAtmosphereOverlay(
                ambient = ambient,
                modifier = Modifier.fillMaxSize(),
                drawScrim = false
            )
        }

        content()
    }
}

/**
 * Renders the official transparent Sports Athletic Lambayeque crest without any white square or
 * circular container, optionally backed by a calm breathing blue/violet halo in the draw phase.
 */
@Composable
fun CinematicCrestBadge(
    sizeDp: Int = 56,
    glowEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberPrefersReducedMotion()
    val ambientEnabled = LocalCinematicAmbientEnabled.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animateGlow = glowEnabled &&
        !reducedMotion &&
        ambientEnabled &&
        lifecycleState.isAtLeast(Lifecycle.State.STARTED)

    val haloAlphaState: State<Float> = if (animateGlow) {
        val transition = rememberInfiniteTransition(label = "cinematic_crest_halo")
        transition.animateFloat(
            initialValue = 0.56f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(WelcomeAmbientMotionSpec.CREST_HALO_MS, easing = CrestBreathEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "cinematic_crest_halo_alpha"
        )
    } else {
        remember(glowEnabled) { mutableStateOf(if (glowEnabled) 0.72f else 0.34f) }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(sizeDp.dp)
            .drawWithCache {
                val radius = (size.minDimension * 0.68f).coerceAtLeast(1f)
                val center = Offset(size.width / 2f, size.height / 2f)
                val haloBrush = Brush.radialGradient(
                    colors = listOf(
                        WelcomeElectricVioletBright.copy(alpha = 0.48f),
                        WelcomeElectricBlue.copy(alpha = 0.24f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius
                )
                onDrawBehind {
                    drawCircle(
                        brush = haloBrush,
                        radius = radius,
                        center = center,
                        alpha = haloAlphaState.value
                    )
                }
            }
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_logo_official_transparent),
            contentDescription = "Escudo oficial Sports Athletic Lambayeque",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .padding((sizeDp * 0.04f).dp)
        )
    }
}

/**
 * Subtle staggered fade + slide-up arrival motion for dashboard content panes. Distinct from the
 * full splash sequence and automatically bypassed when reduced motion is active.
 */
@Composable
fun DashboardEntranceMotion(
    index: Int = 0,
    visible: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val reducedMotion = rememberPrefersReducedMotion()
    var entered by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(visible) {
        if (visible) entered = true
    }

    Box(modifier = modifier) {
        StaggeredEntrance(
            visible = entered && visible,
            delayMs = (index.coerceAtLeast(0) * 45).coerceAtMost(240),
            durationMs = 280,
            reducedMotion = reducedMotion,
            offsetY = 14.dp,
            content = content
        )
    }
}

@Composable
fun CinematicCard(
    modifier: Modifier = Modifier,
    accentColor: Color = SportOutline,
    containerColor: Color = WelcomeSurfaceDark.copy(alpha = 0.92f),
    cornerRadius: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cornerRadius),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        border = BorderStroke(1.dp, accentColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
fun CinematicGradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val shape = RoundedCornerShape(12.dp)
    val baseModifier = if (testTag != null) modifier.testTag(testTag) else modifier
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        contentPadding = PaddingValues(0.dp),
        border = BorderStroke(
            1.dp,
            if (enabled) WelcomeBorderSoft.copy(alpha = 0.45f) else SportOutline.copy(alpha = 0.4f)
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            contentColor = Color.White,
            disabledContentColor = WelcomeTextMuted
        ),
        modifier = baseModifier.heightIn(min = 48.dp)
    ) {
        val brush = if (enabled) {
            Brush.horizontalGradient(listOf(WelcomeElectricViolet, WelcomeIndigoAccent, WelcomeElectricBlue))
        } else {
            Brush.horizontalGradient(listOf(SportOutline.copy(alpha = 0.55f), SportOutline.copy(alpha = 0.4f)))
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .background(brush, shape)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = text,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun CinematicDivider(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.5.dp)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        WelcomeElectricBlue.copy(alpha = 0.25f),
                        WelcomeElectricCyan.copy(alpha = 0.85f),
                        WelcomeElectricVioletBright.copy(alpha = 0.85f),
                        WelcomeVioletGlow.copy(alpha = 0.25f)
                    )
                )
            )
    )
}

@Composable
fun cinematicNavBarColors(): NavigationBarItemColors = NavigationBarItemDefaults.colors(
    selectedIconColor = Color.White,
    selectedTextColor = Color.White,
    indicatorColor = WelcomeElectricViolet,
    unselectedIconColor = WelcomeTextMuted,
    unselectedTextColor = WelcomeTextMuted
)

@Composable
fun cinematicNavRailColors(): NavigationRailItemColors = NavigationRailItemDefaults.colors(
    selectedIconColor = Color.White,
    selectedTextColor = Color.White,
    indicatorColor = WelcomeElectricViolet,
    unselectedIconColor = WelcomeTextMuted,
    unselectedTextColor = WelcomeTextMuted
)
