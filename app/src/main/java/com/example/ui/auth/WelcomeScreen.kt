package com.example.ui.auth

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.R
import com.example.security.GuestRestrictedReason
import com.example.security.findActivity
import com.example.ui.publicsite.PublicMotionSpec
import com.example.ui.publicsite.StaggeredEntrance
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.BarlowCondensedFontFamily
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeIndigoAccent
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.ui.theme.WelcomeVioletGlow
import kotlin.math.sin

private enum class WelcomeButtonStyle {
    PRIMARY_VIOLET,
    SECONDARY_DARK_SOFT_BORDER,
    GUEST_DARK_VIOLET_BORDER
}

@Composable
fun WelcomeScreen(
    onSignInClick: () -> Unit,
    onCreateAccountClick: () -> Unit,
    onContinueAsGuestClick: () -> Unit,
    modifier: Modifier = Modifier,
    animationsEnabled: Boolean = true,
    savedAccountsCount: Int = 0,
    onOpenSavedAccounts: () -> Unit = {},
    pendingSetupMessage: String? = null,
    onRetryStatus: (() -> Unit)? = null
) {
    val reducedMotion = rememberPrefersReducedMotion()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isLifecycleVisible = lifecycleState.isAtLeast(Lifecycle.State.STARTED)

    var entered by remember { mutableStateOf(reducedMotion) }
    var isExiting by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { entered = true }
    LaunchedEffect(animationsEnabled) {
        if (animationsEnabled) isExiting = false
    }

    val shouldRunAmbientMotion = WelcomeAmbientMotionSpec.resolveShouldRun(
        animationsEnabled = animationsEnabled,
        reducedMotion = reducedMotion,
        isLifecycleVisible = isLifecycleVisible,
        isExiting = isExiting
    )
    val ambient = rememberWelcomeAmbientState(
        active = shouldRunAmbientMotion,
        reducedMotion = reducedMotion
    )

    val triggerNavigation: (() -> Unit) -> Unit = { action ->
        isExiting = true
        action()
    }

    EnsureLightSystemBarIcons(enabled = true)

    val bgAlpha by animateFloatAsState(
        targetValue = if (entered || reducedMotion) 1f else 0.35f,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else PublicMotionSpec.resolveDuration(720, false),
            easing = FastOutSlowInEasing
        ),
        label = "welcome_bg_alpha"
    )
    val bgEntranceScale by animateFloatAsState(
        targetValue = if (entered || reducedMotion) 1f else 1.04f,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else PublicMotionSpec.resolveDuration(860, false),
            easing = FastOutSlowInEasing
        ),
        label = "welcome_bg_scale"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(WelcomeAbyss)
            .testTag("welcome_screen")
            .semantics { welcomeAmbientActive = shouldRunAmbientMotion }
    ) {
        // Full-bleed night stadium backdrop with subtle continuous breathing/drift in graphicsLayer
        Image(
            painter = painterResource(id = R.drawable.img_welcome_stadium_1797523971026),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val liveBreath = if (ambient.isActive) ambient.bgBreath.value else 0f
                    val liveDrift = if (ambient.isActive) sin(ambient.bgDriftRad.value) else 0f
                    val ambientScale = if (ambient.isActive) 1.028f + 0.022f * liveBreath else 1f
                    alpha = bgAlpha
                    scaleX = bgEntranceScale * ambientScale
                    scaleY = bgEntranceScale * ambientScale
                    translationX = liveDrift * 6.dp.toPx()
                }
        )

        // Cached infinite Canvas atmosphere: lights, diagonal beams, 22 particles & glints
        WelcomeStadiumAtmosphereOverlay(
            ambient = ambient,
            modifier = Modifier.fillMaxSize()
        )

        // Safe-area foreground content with adaptive spacing and scroll fallback on compact heights
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            val isCompactHeight = maxHeight < 660.dp
            val isWide = maxWidth >= 600.dp
            val crestSize = when {
                isCompactHeight -> 90
                isWide -> 124
                else -> 110
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(
                        horizontal = if (isWide) 32.dp else 24.dp,
                        vertical = if (isCompactHeight) 16.dp else 24.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Header: Official SAL crest (static inside rotating outer rings), title & slogan
                Column(
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .fillMaxWidth()
                        .padding(top = if (isCompactHeight) 14.dp else 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val logoDescription = stringResource(R.string.welcome_logo_cd)
                    StaggeredEntrance(
                        visible = entered,
                        delayMs = 40,
                        durationMs = 440,
                        reducedMotion = reducedMotion,
                        offsetY = 0.dp,
                        initialScale = 0.90f
                    ) {
                        WelcomeCrestEmblem(
                            crestSizeDp = crestSize,
                            ambient = ambient,
                            modifier = Modifier
                                .testTag("welcome_official_logo")
                                .semantics(mergeDescendants = true) {
                                    contentDescription = logoDescription
                                }
                        )
                    }

                    Spacer(modifier = Modifier.height(if (isCompactHeight) 18.dp else 24.dp))

                    StaggeredEntrance(
                        visible = entered,
                        delayMs = 140,
                        durationMs = 380,
                        reducedMotion = reducedMotion,
                        offsetY = 12.dp
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.welcome_academy_title),
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontFamily = BarlowCondensedFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = if (isCompactHeight) 22.sp else 25.sp,
                                    lineHeight = if (isCompactHeight) 26.sp else 29.sp,
                                    letterSpacing = 1.6.sp,
                                    shadow = Shadow(
                                        color = WelcomeElectricBlue.copy(alpha = 0.34f),
                                        blurRadius = 12f
                                    )
                                ),
                                color = WelcomeTextPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .graphicsLayer { alpha = 0.91f + 0.09f * ambient.titleGlow.value }
                                    .testTag("welcome_academy_name")
                            )

                            WelcomeLuminousDivider(
                                width = 64.dp,
                                height = 2.5.dp,
                                sweepState = ambient.dividerSweep
                            )

                            Text(
                                text = stringResource(R.string.welcome_slogan),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.7.sp
                                ),
                                color = WelcomeBorderSoft,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .graphicsLayer { alpha = 0.88f + 0.10f * (1f - ambient.titleGlow.value) }
                                    .testTag("welcome_slogan")
                            )
                        }
                    }
                }

                // Center: Welcome message + 3 sequential primary actions
                Column(
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .fillMaxWidth()
                        .padding(vertical = if (isCompactHeight) 20.dp else 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    StaggeredEntrance(
                        visible = entered,
                        delayMs = 240,
                        durationMs = 400,
                        reducedMotion = reducedMotion,
                        offsetY = 14.dp
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.welcome_greeting_title),
                                style = MaterialTheme.typography.displayLarge.copy(
                                    fontFamily = BarlowCondensedFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = if (isCompactHeight) 36.sp else 44.sp,
                                    lineHeight = if (isCompactHeight) 40.sp else 48.sp,
                                    letterSpacing = 0.8.sp,
                                    shadow = Shadow(
                                        color = WelcomeElectricVioletBright.copy(alpha = 0.42f),
                                        blurRadius = 18f
                                    )
                                ),
                                color = WelcomeTextPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .drawWithCache {
                                        val r = (size.width * 0.72f).coerceAtLeast(1f)
                                        val aura = Brush.radialGradient(
                                            colors = listOf(
                                                WelcomeElectricVioletBright.copy(alpha = 0.28f),
                                                WelcomeElectricBlue.copy(alpha = 0.08f),
                                                Color.Transparent
                                            ),
                                            center = Offset(size.width * 0.5f, size.height * 0.5f),
                                            radius = r
                                        )
                                        onDrawBehind {
                                            val glow = ambient.titleGlow.value
                                            scale(scale = 0.90f + 0.12f * glow, pivot = center) {
                                                drawCircle(
                                                    brush = aura,
                                                    radius = r,
                                                    center = center,
                                                    alpha = 0.45f + 0.45f * glow
                                                )
                                            }
                                        }
                                    }
                                    .graphicsLayer { alpha = 0.95f + 0.05f * ambient.titleGlow.value }
                                    .testTag("welcome_title")
                            )
                            Text(
                                text = stringResource(R.string.welcome_greeting_subtitle),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = if (isCompactHeight) 14.sp else 15.5.sp,
                                    lineHeight = if (isCompactHeight) 20.sp else 23.sp
                                ),
                                color = WelcomeTextSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .widthIn(max = 340.dp)
                                    .testTag("welcome_subtitle")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(if (isCompactHeight) 22.dp else 32.dp))

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        StaggeredEntrance(
                            visible = entered,
                            delayMs = 320,
                            durationMs = 340,
                            reducedMotion = reducedMotion,
                            offsetY = 16.dp
                        ) {
                            WelcomeActionButton(
                                text = stringResource(R.string.welcome_btn_login),
                                icon = Icons.AutoMirrored.Filled.Login,
                                iconContentDescription = stringResource(R.string.welcome_login_icon_cd),
                                style = WelcomeButtonStyle.PRIMARY_VIOLET,
                                ambient = ambient,
                                reducedMotion = reducedMotion,
                                onClick = { triggerNavigation(onSignInClick) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("welcome_login_button")
                            )
                        }

                        StaggeredEntrance(
                            visible = entered,
                            delayMs = 400,
                            durationMs = 340,
                            reducedMotion = reducedMotion,
                            offsetY = 16.dp
                        ) {
                            WelcomeActionButton(
                                text = stringResource(R.string.welcome_btn_create_account),
                                icon = Icons.Default.PersonAdd,
                                iconContentDescription = stringResource(R.string.welcome_create_account_icon_cd),
                                style = WelcomeButtonStyle.SECONDARY_DARK_SOFT_BORDER,
                                ambient = ambient,
                                reducedMotion = reducedMotion,
                                onClick = { triggerNavigation(onCreateAccountClick) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("welcome_create_account_button")
                            )
                        }

                        StaggeredEntrance(
                            visible = entered,
                            delayMs = 480,
                            durationMs = 340,
                            reducedMotion = reducedMotion,
                            offsetY = 16.dp
                        ) {
                            WelcomeActionButton(
                                text = stringResource(R.string.welcome_btn_guest),
                                icon = Icons.Default.Visibility,
                                iconContentDescription = stringResource(R.string.welcome_guest_icon_cd),
                                style = WelcomeButtonStyle.GUEST_DARK_VIOLET_BORDER,
                                ambient = ambient,
                                reducedMotion = reducedMotion,
                                onClick = { triggerNavigation(onContinueAsGuestClick) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("welcome_guest_button")
                            )
                        }

                        if (savedAccountsCount > 0) {
                            StaggeredEntrance(
                                visible = entered,
                                delayMs = 520,
                                durationMs = 300,
                                reducedMotion = reducedMotion,
                                offsetY = 12.dp
                            ) {
                                androidx.compose.material3.TextButton(
                                    onClick = { triggerNavigation(onOpenSavedAccounts) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("welcome_saved_accounts_button")
                                ) {
                                    Text(
                                        text = "${stringResource(R.string.welcome_btn_saved_accounts)} ($savedAccountsCount)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = WelcomeTextSecondary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        if (!pendingSetupMessage.isNullOrBlank()) {
                            StaggeredEntrance(
                                visible = entered,
                                delayMs = 530,
                                durationMs = 300,
                                reducedMotion = reducedMotion,
                                offsetY = 8.dp
                            ) {
                                Surface(
                                    color = Color(0xFF1E293B).copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("welcome_defaults_banner")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Info,
                                            contentDescription = null,
                                            tint = GoldAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = pendingSetupMessage,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.85f),
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (onRetryStatus != null) {
                                            TextButton(
                                                onClick = onRetryStatus,
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("welcome_retry_status_button")
                                            ) {
                                                Text(
                                                    "Reintentar",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = GoldAccent
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer
                StaggeredEntrance(
                    visible = entered,
                    delayMs = 540,
                    durationMs = 320,
                    reducedMotion = reducedMotion,
                    offsetY = 8.dp
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 460.dp)
                            .fillMaxWidth()
                            .padding(bottom = 4.dp)
                            .testTag("welcome_footer"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        WelcomeLuminousDivider(
                            width = 84.dp,
                            height = 1.dp,
                            sweepState = ambient.dividerSweep,
                            phaseOffset = 0.5f,
                            softEdges = true
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.welcome_footer_title),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = BarlowCondensedFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                letterSpacing = 1.9.sp
                            ),
                            color = WelcomeTextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = stringResource(R.string.welcome_footer_subtitle),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                letterSpacing = 2.2.sp
                            ),
                            color = WelcomeTextMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeActionButton(
    text: String,
    icon: ImageVector,
    iconContentDescription: String,
    style: WelcomeButtonStyle,
    ambient: WelcomeAmbientState,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()

    // Scale reacts strictly to press/hover — never bounces or pulses ambiently
    val pressScale by animateFloatAsState(
        targetValue = when {
            reducedMotion -> 1f
            pressed -> 0.975f
            hovered -> 1.012f
            else -> 1f
        },
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 140),
        label = "welcome_btn_scale"
    )

    val cornerDp = 16.dp
    val shape = RoundedCornerShape(cornerDp)
    val darkFillColor by animateColorAsState(
        targetValue = when (style) {
            WelcomeButtonStyle.PRIMARY_VIOLET -> WelcomeElectricViolet
            WelcomeButtonStyle.SECONDARY_DARK_SOFT_BORDER ->
                if (pressed || hovered) WelcomeSurfaceElevated.copy(alpha = 0.94f) else WelcomeSurfaceDark.copy(alpha = 0.86f)
            WelcomeButtonStyle.GUEST_DARK_VIOLET_BORDER ->
                if (pressed || hovered) WelcomeSurfaceElevated.copy(alpha = 0.92f) else WelcomeSurfaceDark.copy(alpha = 0.80f)
        },
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 150),
        label = "welcome_btn_bg"
    )

    val shadowElevation = when {
        style == WelcomeButtonStyle.PRIMARY_VIOLET && pressed -> 4.dp
        style == WelcomeButtonStyle.PRIMARY_VIOLET -> 10.dp
        style == WelcomeButtonStyle.GUEST_DARK_VIOLET_BORDER && !pressed -> 6.dp
        else -> 2.dp
    }

    val iconTint = when (style) {
        WelcomeButtonStyle.PRIMARY_VIOLET -> Color.White
        WelcomeButtonStyle.SECONDARY_DARK_SOFT_BORDER -> WelcomeBorderSoft
        WelcomeButtonStyle.GUEST_DARK_VIOLET_BORDER -> WelcomeVioletGlow
    }

    val rippleColor = if (style == WelcomeButtonStyle.PRIMARY_VIOLET) Color.White else WelcomeVioletGlow

    val visualModifier = when (style) {
        WelcomeButtonStyle.PRIMARY_VIOLET -> Modifier.welcomePrimaryButtonAuraAndFill(
            cornerRadius = cornerDp,
            shiftState = ambient.btnPrimaryShift,
            pulseState = ambient.btnPrimaryPulse,
            pressed = pressed,
            hovered = hovered
        )
        WelcomeButtonStyle.SECONDARY_DARK_SOFT_BORDER -> Modifier
            .welcomeOrbitingBorder(
                cornerRadius = cornerDp,
                progressState = ambient.btnCreateBorder,
                baseAlpha = if (pressed || hovered) 0.78f else 0.48f
            )
            .drawWithCache {
                val r = cornerDp.toPx()
                val corner = CornerRadius(r, r)
                val sheen = Brush.verticalGradient(
                    colors = listOf(WelcomeVioletGlow.copy(alpha = 0.08f), Color.Transparent),
                    startY = 0f,
                    endY = size.height * 0.55f
                )
                onDrawBehind {
                    drawRoundRect(color = darkFillColor, cornerRadius = corner)
                    drawRoundRect(
                        brush = sheen,
                        cornerRadius = corner,
                        alpha = 0.45f + 0.45f * ambient.btnGuestGlow.value
                    )
                }
            }
        WelcomeButtonStyle.GUEST_DARK_VIOLET_BORDER -> Modifier.drawWithCache {
            val r = cornerDp.toPx()
            val corner = CornerRadius(r, r)
            val auraPadX = 11.dp.toPx()
            val auraPadY = 8.dp.toPx()
            val auraRadius = (size.width * 0.60f).coerceAtLeast(1f)
            val auraBrush = Brush.radialGradient(
                colors = listOf(
                    WelcomeElectricBlue.copy(alpha = 0.34f),
                    WelcomeElectricVioletBright.copy(alpha = 0.28f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.5f, size.height * 0.5f),
                radius = auraRadius
            )
            val depthSheen = Brush.verticalGradient(
                colors = listOf(WelcomeIndigoAccent.copy(alpha = 0.16f), Color.Transparent),
                startY = 0f,
                endY = size.height * 0.65f
            )
            val borderBrush = Brush.horizontalGradient(
                colors = listOf(
                    WelcomeElectricBlue.copy(alpha = 0.92f),
                    WelcomeElectricVioletBright,
                    WelcomeVioletGlow
                )
            )
            val borderStroke = Stroke(width = if (pressed || hovered) 2.dp.toPx() else 1.5.dp.toPx())
            onDrawBehind {
                val glow = ambient.btnGuestGlow.value
                if (!pressed) {
                    drawRoundRect(
                        brush = auraBrush,
                        topLeft = Offset(-auraPadX, -auraPadY),
                        size = Size(size.width + auraPadX * 2f, size.height + auraPadY * 2f),
                        cornerRadius = CornerRadius(r + auraPadY, r + auraPadY),
                        alpha = (0.28f + 0.36f * glow) * if (hovered) 1.15f else 1f
                    )
                }
                drawRoundRect(color = darkFillColor, cornerRadius = corner)
                drawRoundRect(brush = depthSheen, cornerRadius = corner, alpha = 0.55f + 0.35f * glow)
                drawRoundRect(
                    brush = borderBrush,
                    cornerRadius = corner,
                    alpha = 0.76f + 0.22f * glow,
                    style = borderStroke
                )
            }
        }
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                clip = false,
                ambientColor = WelcomeElectricVioletBright,
                spotColor = if (style == WelcomeButtonStyle.GUEST_DARK_VIOLET_BORDER) WelcomeElectricBlue else WelcomeElectricVioletBright
            )
            .then(visualModifier)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = rippleColor),
                role = Role.Button,
                onClick = onClick
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            val iconModifier = if (style == WelcomeButtonStyle.GUEST_DARK_VIOLET_BORDER) {
                Modifier
                    .size(21.dp)
                    .drawWithCache {
                        val haloR = size.maxDimension * 0.95f
                        val halo = Brush.radialGradient(
                            colors = listOf(WelcomeVioletGlow.copy(alpha = 0.42f), Color.Transparent),
                            center = Offset(size.width * 0.5f, size.height * 0.5f),
                            radius = haloR
                        )
                        onDrawBehind {
                            drawCircle(
                                brush = halo,
                                radius = haloR,
                                center = center,
                                alpha = 0.15f + 0.55f * ambient.btnGuestGlow.value
                            )
                        }
                    }
                    .graphicsLayer { alpha = 0.84f + 0.16f * ambient.btnGuestGlow.value }
            } else {
                Modifier.size(21.dp)
            }
            Icon(
                imageVector = icon,
                contentDescription = iconContentDescription,
                tint = iconTint,
                modifier = iconModifier
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    letterSpacing = 0.4.sp
                ),
                color = WelcomeTextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun EnsureLightSystemBarIcons(enabled: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode || !enabled) return

    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        val controller = if (window != null) WindowCompat.getInsetsController(window, view) else null
        val previousLightStatus = controller?.isAppearanceLightStatusBars
        val previousLightNav = controller?.isAppearanceLightNavigationBars
        try {
            controller?.isAppearanceLightStatusBars = false
            controller?.isAppearanceLightNavigationBars = false
        } catch (_: Exception) {
            // Safe fallback in restricted test hosts
        }
        onDispose {
            try {
                if (previousLightStatus != null) controller.isAppearanceLightStatusBars = previousLightStatus
                if (previousLightNav != null) controller.isAppearanceLightNavigationBars = previousLightNav
            } catch (_: Exception) {
                // Safe fallback in restricted test hosts
            }
        }
    }
}

@Composable
fun GuestAuthRequiredDialog(
    reason: GuestRestrictedReason,
    onDismiss: () -> Unit,
    onSignInClick: () -> Unit,
    onCreateAccountClick: () -> Unit
) {
    val isEnrollment = reason == GuestRestrictedReason.ENROLLMENT
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("guest_auth_dialog"),
        containerColor = WelcomeSurfaceElevated,
        titleContentColor = WelcomeTextPrimary,
        textContentColor = WelcomeTextSecondary,
        shape = RoundedCornerShape(22.dp),
        icon = {
            Surface(
                color = WelcomeElectricViolet.copy(alpha = 0.22f),
                shape = CircleShape,
                border = BorderStroke(1.dp, WelcomeVioletGlow.copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = stringResource(R.string.guest_dialog_icon_cd),
                    tint = WelcomeVioletGlow,
                    modifier = Modifier.padding(12.dp).size(24.dp)
                )
            }
        },
        title = {
            Text(
                text = stringResource(
                    if (isEnrollment) R.string.guest_dialog_title_enrollment
                    else R.string.guest_dialog_title_portal
                ),
                style = MaterialTheme.typography.headlineMedium,
                color = WelcomeTextPrimary,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(
                        if (isEnrollment) R.string.guest_dialog_body_enrollment
                        else R.string.guest_dialog_body_portal
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = WelcomeTextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                val primaryLabel = stringResource(
                    if (isEnrollment) R.string.guest_dialog_action_invite else R.string.guest_dialog_action_login
                )
                val primaryTag = if (isEnrollment) "guest_dialog_invite_button" else "guest_dialog_login_button"
                val primaryClick = if (isEnrollment) onCreateAccountClick else onSignInClick
                val secondaryLabel = stringResource(
                    if (isEnrollment) R.string.guest_dialog_action_login else R.string.guest_dialog_action_invite
                )
                val secondaryTag = if (isEnrollment) "guest_dialog_login_button" else "guest_dialog_invite_button"
                val secondaryClick = if (isEnrollment) onSignInClick else onCreateAccountClick

                Button(
                    onClick = primaryClick,
                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(primaryTag)
                ) {
                    Text(text = primaryLabel, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = secondaryClick,
                    border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = WelcomeTextPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(secondaryTag)
                ) {
                    Text(text = secondaryLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = WelcomeVioletGlow),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("guest_dialog_continue_button")
            ) {
                Text(
                    text = stringResource(R.string.guest_dialog_action_continue_guest),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    )
}
