package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.SportsVolleyball
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.TrainingBlock
import com.example.model.TrainingBlockType
import com.example.model.TrainingPlan
import com.example.model.TrainingPlanStatus
import com.example.model.TrainingPlannerCatalog
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldWarm
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusFinishedBg
import com.example.ui.theme.StatusFinishedFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeIndigoDeep
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.ui.theme.WelcomeVioletGlow
import com.example.util.TrainingPlannerEngine

@DrawableRes
fun drillArtworkDrawableRes(imageKey: String): Int? = when (imageKey.trim().lowercase()) {
    TrainingPlannerCatalog.ARTWORK_WARMUP -> R.drawable.img_drill_warmup_1797528661756
    TrainingPlannerCatalog.ARTWORK_BASKETBALL -> R.drawable.img_drill_basketball_1797528661037
    TrainingPlannerCatalog.ARTWORK_VOLLEYBALL -> R.drawable.img_drill_volleyball_1797528661813
    TrainingPlannerCatalog.ARTWORK_FUTSAL -> R.drawable.img_drill_futsal_1797528662508
    else -> null
}

fun blockTypeAccent(type: TrainingBlockType): Color = when (type) {
    TrainingBlockType.WARMUP -> GoldWarm
    TrainingBlockType.DRILL -> WelcomeElectricCyan
    TrainingBlockType.REST -> WelcomeVioletGlow
}

private fun tacticalIconFor(imageKey: String, blockType: TrainingBlockType): ImageVector =
    when (imageKey.trim().lowercase()) {
        TrainingPlannerCatalog.ARTWORK_WARMUP -> Icons.Default.SelfImprovement
        TrainingPlannerCatalog.ARTWORK_BASKETBALL -> Icons.Default.SportsBasketball
        TrainingPlannerCatalog.ARTWORK_VOLLEYBALL -> Icons.Default.SportsVolleyball
        TrainingPlannerCatalog.ARTWORK_FUTSAL -> Icons.Default.SportsSoccer
        TrainingPlannerCatalog.ARTWORK_SHOOTING -> Icons.Default.TrackChanges
        TrainingPlannerCatalog.ARTWORK_DEFENSE -> Icons.Default.Shield
        TrainingPlannerCatalog.ARTWORK_AGILITY -> Icons.Default.Bolt
        TrainingPlannerCatalog.ARTWORK_REST -> Icons.Default.LocalDrink
        else -> when (blockType) {
            TrainingBlockType.WARMUP -> Icons.Default.SelfImprovement
            TrainingBlockType.DRILL -> Icons.Default.FitnessCenter
            TrainingBlockType.REST -> Icons.Default.LocalDrink
        }
    }

@Composable
fun DrillArtworkThumbnail(
    imageKey: String,
    imageUrl: String,
    blockType: TrainingBlockType,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    val accent = blockTypeAccent(blockType)
    val cleanKey = imageKey.trim().lowercase()
    val localRes = drillArtworkDrawableRes(cleanKey)
    val hasValidUrl = TrainingPlannerEngine.isValidHttpsImageUrl(imageUrl)

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(WelcomeMidnightNavy, WelcomeIndigoDeep)
                )
            )
            .border(1.dp, accent.copy(alpha = 0.45f), shape),
        contentAlignment = Alignment.Center
    ) {
        if (localRes != null) {
            Image(
                painter = painterResource(id = localRes),
                contentDescription = if (hasValidUrl) null else contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = Stroke(width = 1.5f)
                drawLine(
                    color = accent.copy(alpha = 0.22f),
                    start = Offset(0f, size.height * 0.5f),
                    end = Offset(size.width, size.height * 0.5f),
                    strokeWidth = 1.5f
                )
                drawCircle(
                    color = accent.copy(alpha = 0.26f),
                    radius = size.minDimension * 0.34f,
                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                    style = stroke
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f))
                    .border(1.dp, accent.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tacticalIconFor(cleanKey, blockType),
                    contentDescription = if (hasValidUrl) null else contentDescription,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (hasValidUrl) {
            AsyncImage(
                model = imageUrl.trim(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun AiNonMedicalDisclaimerBanner(
    modifier: Modifier = Modifier,
    text: String = stringResource(R.string.training_planner_non_medical_disclaimer)
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("training_planner_non_medical_banner"),
        shape = RoundedCornerShape(12.dp),
        color = WelcomeSurfaceElevated,
        border = BorderStroke(1.dp, GoldWarm.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.HealthAndSafety,
                contentDescription = null,
                tint = GoldAccent,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = WelcomeTextSecondary
            )
        }
    }
}

@Composable
fun TrainingPlanStatusBadge(
    plan: TrainingPlan,
    darkSurface: Boolean = true,
    modifier: Modifier = Modifier
) {
    val label: String
    val bg: Color
    val fg: Color
    when {
        plan.isTemplate || plan.parsedStatus == TrainingPlanStatus.TEMPLATE -> {
            label = "Plantilla"
            bg = if (darkSurface) WelcomeElectricViolet.copy(alpha = 0.28f) else StatusScheduledBg
            fg = if (darkSurface) WelcomeVioletGlow else StatusScheduledFg
        }
        plan.isPendingTeacherApproval -> {
            label = "IA · Revisar"
            bg = if (darkSurface) GoldWarm.copy(alpha = 0.24f) else StatusModifiedBg
            fg = if (darkSurface) GoldAccent else StatusModifiedFg
        }
        plan.parsedStatus == TrainingPlanStatus.ACTIVE -> {
            label = "Activo"
            bg = if (darkSurface) WelcomeElectricBlue.copy(alpha = 0.28f) else StatusInProgressBg
            fg = if (darkSurface) WelcomeElectricCyan else StatusInProgressFg
        }
        plan.parsedStatus == TrainingPlanStatus.DRAFT -> {
            label = "Borrador"
            bg = if (darkSurface) WelcomeBorderSoft.copy(alpha = 0.14f) else StatusFinishedBg
            fg = if (darkSurface) WelcomeTextSecondary else StatusFinishedFg
        }
        plan.parsedStatus == TrainingPlanStatus.COMPLETED -> {
            label = "Completado"
            bg = StatusInProgressBg.copy(alpha = if (darkSurface) 0.18f else 1f)
            fg = if (darkSurface) WelcomeElectricCyan else StatusInProgressFg
        }
        plan.parsedStatus == TrainingPlanStatus.CANCELLED -> {
            label = "Cancelado"
            bg = if (darkSurface) SportRed.copy(alpha = 0.22f) else StatusCancelledBg
            fg = if (darkSurface) StatusCancelledBg else StatusCancelledFg
        }
        else -> {
            label = "Archivado"
            bg = if (darkSurface) WelcomeBorderSoft.copy(alpha = 0.10f) else StatusFinishedBg
            fg = if (darkSurface) WelcomeTextMuted else StatusFinishedFg
        }
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = if (darkSurface) BorderStroke(1.dp, fg.copy(alpha = 0.4f)) else null
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/**
 * Plain Column (safe inside LazyColumn) listing ordered training blocks for teacher review or
 * student read-only consumption.
 */
@Composable
fun TrainingPlanBlocksReadOnlyList(
    blocks: List<TrainingBlock>,
    modifier: Modifier = Modifier,
    darkSurface: Boolean = true
) {
    val ordered = blocks.sortedBy { it.order }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (ordered.isEmpty()) {
            Text(
                text = stringResource(R.string.training_planner_no_blocks_summary),
                style = MaterialTheme.typography.bodySmall,
                color = if (darkSurface) WelcomeTextMuted else MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@Column
        }
        ordered.forEachIndexed { idx, block ->
            val type = block.parsedType
            val accent = blockTypeAccent(type)
            val cardBg = if (darkSurface) WelcomeSurfaceDark else MaterialTheme.colorScheme.surfaceVariant
            val titleColor = if (darkSurface) WelcomeTextPrimary else MaterialTheme.colorScheme.onSurface
            val bodyColor = if (darkSurface) WelcomeTextSecondary else MaterialTheme.colorScheme.onSurfaceVariant
            val hasVisual = block.imageKey.isNotBlank() || TrainingPlannerEngine.isValidHttpsImageUrl(block.imageUrl)

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = cardBg,
                border = BorderStroke(1.dp, accent.copy(alpha = if (darkSurface) 0.35f else 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    if (hasVisual) {
                        DrillArtworkThumbnail(
                            imageKey = block.imageKey,
                            imageUrl = block.imageUrl,
                            blockType = type,
                            contentDescription = block.name.ifBlank { type.spanishLabel },
                            modifier = Modifier.size(width = 76.dp, height = 58.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (darkSurface) accent else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}. ${type.spanishLabel} · ${block.parsedDifficulty.spanishLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (darkSurface) accent else WelcomeElectricVioletBright,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${block.durationMinutes} min",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = titleColor
                            )
                        }
                        Text(
                            text = block.name.ifBlank { type.spanishLabel },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = titleColor
                        )
                        if (block.objective.isNotBlank()) {
                            Text(
                                text = "Objetivo: ${block.objective}",
                                style = MaterialTheme.typography.bodySmall,
                                color = bodyColor
                            )
                        }
                        if (block.description.isNotBlank()) {
                            Text(
                                text = block.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = bodyColor
                            )
                        }
                        if (block.material.isNotBlank()) {
                            Text(
                                text = "Material: ${block.material}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (darkSurface) WelcomeTextMuted else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (block.instructions.isNotBlank()) {
                            Text(
                                text = "Indicaciones: ${block.instructions}",
                                style = MaterialTheme.typography.bodySmall,
                                color = bodyColor
                            )
                        }
                    }
                }
            }
        }
    }
}
