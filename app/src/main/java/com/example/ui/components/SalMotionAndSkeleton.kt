package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.publicsite.PublicMotionSpec
import com.example.ui.publicsite.StaggeredEntrance
import com.example.ui.publicsite.rememberAnimatedCounter
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportSurface
import com.example.ui.theme.SportSurfaceElevated
import com.example.ui.theme.SportSurfaceHighlight
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import kotlin.math.roundToInt

/**
 * Tracks whether the host lifecycle is currently at least STARTED so backgrounded screens do not
 * keep infinite shimmer animations running.
 */
@Composable
fun rememberIsLifecycleResumed(): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    var active by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            active = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return active
}

@Composable
fun SalSkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    reducedMotion: Boolean = rememberPrefersReducedMotion()
) {
    val isActive = rememberIsLifecycleResumed()
    val animate = !reducedMotion && isActive
    if (animate) {
        val transition = rememberInfiniteTransition(label = "sal_skeleton_shimmer")
        val shift by transition.animateFloat(
            initialValue = 0f,
            targetValue = 900f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "sal_skeleton_shift"
        )
        val brush = Brush.linearGradient(
            colors = listOf(
                SportSurfaceElevated,
                SportSurfaceHighlight,
                SportSurfaceElevated
            ),
            start = Offset(shift - 320f, 0f),
            end = Offset(shift, 120f)
        )
        Box(
            modifier = modifier
                .clip(shape)
                .background(brush)
        )
    } else {
        Box(
            modifier = modifier
                .clip(shape)
                .background(SportSurfaceElevated)
        )
    }
}

@Composable
fun SalSkeletonCard(
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberPrefersReducedMotion()
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SportSurface),
        border = BorderStroke(1.dp, SportOutline.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    SalSkeletonBox(
                        modifier = Modifier.size(36.dp),
                        shape = CircleShape,
                        reducedMotion = reducedMotion
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SalSkeletonBox(
                            modifier = Modifier.fillMaxWidth(0.65f).height(14.dp),
                            reducedMotion = reducedMotion
                        )
                        SalSkeletonBox(
                            modifier = Modifier.fillMaxWidth(0.42f).height(10.dp),
                            reducedMotion = reducedMotion
                        )
                    }
                }
                SalSkeletonBox(
                    modifier = Modifier.width(68.dp).height(22.dp),
                    shape = RoundedCornerShape(999.dp),
                    reducedMotion = reducedMotion
                )
            }
            SalSkeletonBox(
                modifier = Modifier.fillMaxWidth(0.92f).height(12.dp),
                reducedMotion = reducedMotion
            )
            SalSkeletonBox(
                modifier = Modifier.fillMaxWidth(0.55f).height(12.dp),
                reducedMotion = reducedMotion
            )
        }
    }
}

@Composable
fun SalSkeletonList(
    count: Int = 3,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberPrefersReducedMotion()
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sal_skeleton_list"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(count.coerceIn(1, 8)) {
            SalSkeletonCard(reducedMotion = reducedMotion)
        }
    }
}

@Composable
fun SalAnimatedAppear(
    index: Int = 0,
    reducedMotion: Boolean = rememberPrefersReducedMotion(),
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (reducedMotion) {
        Box(modifier = modifier) { content() }
        return
    }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    StaggeredEntrance(
        visible = visible,
        delayMs = (index * 45).coerceAtMost(240),
        durationMs = 240,
        reducedMotion = false,
        offsetY = 12.dp,
        modifier = modifier,
        content = content
    )
}

/**
 * Displays a real integer KPI with smooth easing and tabular numerals. Never fabricates values.
 */
@Composable
fun SalAnimatedCounterText(
    targetValue: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.headlineMedium,
    color: Color = WelcomeTextPrimary,
    fontWeight: FontWeight = FontWeight.ExtraBold,
    prefix: String = "",
    suffix: String = "",
    reducedMotion: Boolean = rememberPrefersReducedMotion()
) {
    var active by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(targetValue) { active = true }
    val shown = rememberAnimatedCounter(
        targetValue = targetValue,
        active = active,
        reducedMotion = reducedMotion
    )
    Text(
        text = "$prefix$shown$suffix",
        style = style.merge(TabularNumericStyle),
        color = color,
        fontWeight = fontWeight,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

@Composable
fun SalExpandableSection(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    badgeText: String? = null,
    initiallyExpanded: Boolean = false,
    testTag: String = "sal_expandable_section",
    reducedMotion: Boolean = rememberPrefersReducedMotion(),
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(title, initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else PublicMotionSpec.resolveDuration(200, false),
            easing = FastOutSlowInEasing
        ),
        label = "expand_chevron"
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SportSurface),
        border = BorderStroke(
            width = 1.dp,
            color = if (expanded) GoldAccent.copy(alpha = 0.45f) else SportOutline
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        stateDescription = if (expanded) "Expandido" else "Contraído"
                    }
                    .testTag(testTag)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (icon != null) {
                    Surface(
                        color = GoldAccent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = GoldAccent,
                            modifier = Modifier.padding(8.dp).size(18.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = WelcomeTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = WelcomeTextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!badgeText.isNullOrBlank()) {
                    SalStatusPill(text = badgeText, accent = GoldAccent)
                }
                Icon(
                    imageVector = Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Contraer sección" else "Expandir sección",
                    tint = WelcomeTextSecondary,
                    modifier = Modifier.size(22.dp).rotate(rotation)
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = if (reducedMotion) fadeIn(tween(0)) else fadeIn(tween(180)) + expandVertically(tween(220)),
                exit = if (reducedMotion) fadeOut(tween(0)) else fadeOut(tween(140)) + shrinkVertically(tween(180))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = SportOutline.copy(alpha = 0.55f))
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = content
                    )
                }
            }
        }
    }
}

enum class SalLoadingContext(
    val title: String,
    val subtitle: String,
    val icon: ImageVector
) {
    SIGN_IN(
        title = "Iniciando sesión",
        subtitle = "Validando tus credenciales institucionales de forma segura.",
        icon = Icons.Default.LockOpen
    ),
    PROFILE(
        title = "Cargando perfil",
        subtitle = "Verificando tu cuenta, rol autorizado y permisos activos.",
        icon = Icons.Default.AccountCircle
    ),
    PANEL_SWITCH(
        title = "Cambiando de panel",
        subtitle = "Preparando los módulos autorizados para tu rol.",
        icon = Icons.Default.SwapHoriz
    ),
    GROUPS(
        title = "Cargando grupos",
        subtitle = "Consultando horarios, sedes y nóminas actualizadas.",
        icon = Icons.Default.Groups
    ),
    VIDEO_UPLOAD(
        title = "Subiendo vídeo",
        subtitle = "Mantén la pantalla activa y conexión estable hasta confirmar el envío.",
        icon = Icons.Default.CloudUpload
    ),
    AI_ANALYSIS(
        title = "Procesando análisis con IA",
        subtitle = "Generando propuesta deportiva revisable con información no personal.",
        icon = Icons.Default.AutoAwesome
    ),
    ATTENDANCE(
        title = "Registrando asistencia",
        subtitle = "Guardando la marcación de la sesión en la base de datos.",
        icon = Icons.Default.FactCheck
    ),
    STATISTICS(
        title = "Calculando estadísticas",
        subtitle = "Reuniendo métricas reales de sesiones y evaluaciones aprobadas.",
        icon = Icons.Default.Analytics
    ),
    PAYMENT(
        title = "Verificando pago",
        subtitle = "Consultando el estado del comprobante y su registro oficial.",
        icon = Icons.Default.Payments
    ),
    SYNC(
        title = "Sincronizando datos",
        subtitle = "Actualizando la información institucional con el servidor.",
        icon = Icons.Default.Sync
    )
}

/**
 * Contextual loading feedback. Shows a determinate bar and exact percentage ONLY when the caller
 * supplies a real [progress] value in 0f..1f; otherwise displays an honest indeterminate indicator.
 */
@Composable
fun SalContextualLoadingView(
    context: SalLoadingContext,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    showSkeleton: Boolean = true,
    customSubtitle: String? = null,
    reducedMotion: Boolean = rememberPrefersReducedMotion()
) {
    val clampedProgress = progress?.coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .testTag("sal_loading_${context.name.lowercase()}"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SportSurface),
            border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(GoldAccent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (clampedProgress == null) {
                            CircularProgressIndicator(
                                color = GoldAccent,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                        Icon(
                            imageVector = context.icon,
                            contentDescription = null,
                            tint = GoldAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = context.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = WelcomeTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = customSubtitle?.takeIf { it.isNotBlank() } ?: context.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = WelcomeTextSecondary
                        )
                    }
                    if (clampedProgress != null) {
                        val pct = (clampedProgress * 100f).roundToInt()
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.titleSmall.merge(TabularNumericStyle),
                            color = GoldAccent,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.testTag("sal_loading_progress_pct")
                        )
                    }
                }
                if (clampedProgress != null) {
                    LinearProgressIndicator(
                        progress = { clampedProgress },
                        color = GoldAccent,
                        trackColor = SportSurfaceHighlight,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                } else {
                    LinearProgressIndicator(
                        color = GoldAccent,
                        trackColor = SportSurfaceHighlight,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                    Text(
                        text = "En proceso...",
                        style = MaterialTheme.typography.labelSmall,
                        color = WelcomeTextMuted
                    )
                }
            }
        }
        if (showSkeleton) {
            SalSkeletonList(count = 2, reducedMotion = reducedMotion)
        }
    }
}

/**
 * Centers content on wide tablets and landscape windows so cards never stretch excessively.
 */
@Composable
fun SalAdaptiveContainer(
    modifier: Modifier = Modifier,
    maxWidth: Dp = 960.dp,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = maxWidth),
            content = content
        )
    }
}
