package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportOutline
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeIndigoDeep
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.ui.theme.WelcomeVioletGlow

/**
 * Cohesive institutional dark sports UI building blocks shared across Sports Athletic Lambayeque
 * portals and expansion modules. All interactive controls respect 48.dp touch targets.
 */
fun salDarkBackgroundScrimColors(): List<Color> = listOf(
    WelcomeAbyss.copy(alpha = 0.24f),
    WelcomeMidnightNavy.copy(alpha = 0.14f),
    WelcomeIndigoDeep.copy(alpha = 0.18f),
    WelcomeAbyss.copy(alpha = 0.30f)
)

fun salDarkBackgroundBrush(): Brush = Brush.verticalGradient(
    colors = salDarkBackgroundScrimColors()
)

@Composable
fun salDarkFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = WelcomeTextPrimary,
    unfocusedTextColor = WelcomeTextPrimary,
    disabledTextColor = WelcomeTextMuted,
    focusedContainerColor = WelcomeSurfaceDark,
    unfocusedContainerColor = WelcomeSurfaceDark,
    disabledContainerColor = WelcomeSurfaceDark.copy(alpha = 0.6f),
    focusedBorderColor = WelcomeVioletGlow,
    unfocusedBorderColor = SportOutline,
    focusedLabelColor = WelcomeVioletGlow,
    unfocusedLabelColor = WelcomeTextSecondary,
    cursorColor = WelcomeVioletGlow,
    focusedPlaceholderColor = WelcomeTextMuted,
    unfocusedPlaceholderColor = WelcomeTextMuted
)

@Composable
fun salDarkChipColors(): SelectableChipColors = FilterChipDefaults.filterChipColors(
    containerColor = WelcomeSurfaceElevated,
    labelColor = WelcomeTextSecondary,
    iconColor = WelcomeTextSecondary,
    selectedContainerColor = WelcomeElectricViolet,
    selectedLabelColor = Color.White,
    selectedLeadingIconColor = Color.White
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalDarkTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    backTag: String = "sal_dark_back_button",
    actions: @Composable RowScope.() -> Unit = {}
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = title,
                        color = WelcomeTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            color = WelcomeTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            navigationIcon = {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag(backTag)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Volver",
                            tint = WelcomeTextPrimary
                        )
                    }
                }
            },
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = WelcomeAbyss.copy(alpha = 0.94f),
                titleContentColor = WelcomeTextPrimary
            )
        )
        CinematicDivider()
    }
}

@Composable
fun SalDarkCard(
    modifier: Modifier = Modifier,
    accentColor: Color = SportOutline,
    containerColor: Color = WelcomeSurfaceDark.copy(alpha = 0.92f),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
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
fun SalStatusPill(
    text: String,
    accent: Color = GoldAccent,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = 0.18f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = WelcomeTextPrimary,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = text,
                color = WelcomeTextPrimary,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SalMetricTile(
    label: String,
    value: String,
    accent: Color = GoldAccent,
    modifier: Modifier = Modifier,
    helper: String? = null
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = WelcomeSurfaceElevated.copy(alpha = 0.92f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 24.dp, height = 3.dp)
                    .background(accent, RoundedCornerShape(2.dp))
            )
            Text(
                text = value,
                color = WelcomeTextPrimary,
                style = MaterialTheme.typography.titleLarge.merge(TabularNumericStyle),
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                color = WelcomeTextSecondary,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!helper.isNullOrBlank()) {
                Text(
                    text = helper,
                    color = WelcomeTextMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun SalEmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    SalDarkCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = GoldAccent,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                color = WelcomeTextPrimary,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                color = WelcomeTextMuted,
                style = MaterialTheme.typography.bodySmall
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                SalSecondaryButton(text = actionLabel, onClick = onAction)
            }
        }
    }
}

@Composable
fun SalInfoBanner(
    icon: ImageVector,
    title: String,
    body: String,
    accent: Color = WelcomeElectricBlue,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = WelcomeTextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = body,
                    color = WelcomeTextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
