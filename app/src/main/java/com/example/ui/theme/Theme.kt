package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = NavyPrimary,
    onPrimary = Color.White,
    primaryContainer = NavyContainer,
    onPrimaryContainer = GoldAccent,
    secondary = GoldAccent,
    onSecondary = NavyDeep,
    secondaryContainer = GoldContainer,
    onSecondaryContainer = NavyDeep,
    tertiary = BasketballOrange,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightOutline,
    error = Color(0xFFB91C1C),
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = GoldAccent,
    onPrimary = WelcomeAbyss,
    primaryContainer = WelcomeElectricViolet,
    onPrimaryContainer = Color.White,
    secondary = WelcomeElectricCyan,
    onSecondary = WelcomeAbyss,
    secondaryContainer = WelcomeSurfaceElevated,
    onSecondaryContainer = WelcomeTextPrimary,
    tertiary = WelcomeVioletGlow,
    onTertiary = WelcomeAbyss,
    tertiaryContainer = WelcomeIndigoDeep,
    onTertiaryContainer = WelcomeBorderSoft,
    background = WelcomeAbyss,
    onBackground = WelcomeTextPrimary,
    surface = WelcomeMidnightNavy,
    onSurface = WelcomeTextPrimary,
    surfaceVariant = WelcomeSurfaceDark,
    onSurfaceVariant = WelcomeTextSecondary,
    surfaceContainerLowest = WelcomeAbyss,
    surfaceContainerLow = WelcomeMidnightNavy,
    surfaceContainer = WelcomeSurfaceDark,
    surfaceContainerHigh = WelcomeSurfaceElevated,
    surfaceContainerHighest = SportSurfaceHighlight,
    outline = SportOutline,
    outlineVariant = SportSurfaceHighlight,
    error = Color(0xFFF87171),
    onError = WelcomeAbyss,
    errorContainer = StatusErrorBg,
    onErrorContainer = StatusErrorFg
)

private val SportsShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SportsAthleticTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colorScheme,
        typography = SportsTypography,
        shapes = SportsShapes,
        content = content
    )
}
