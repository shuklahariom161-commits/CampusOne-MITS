package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val CampusDarkColorScheme = darkColorScheme(
    primary = CampusBlueDark,
    onPrimary = CampusNavyDeep,
    primaryContainer = CampusNavyContainerDark,
    onPrimaryContainer = CampusBlueSoft,
    secondary = CampusCyan,
    onSecondary = CampusNavyDeep,
    secondaryContainer = Color(0xFF0E3A4D),
    onSecondaryContainer = Color(0xFFA5F3FC),
    tertiary = CampusViolet,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF2D1B54),
    onTertiaryContainer = Color(0xFFE9D5FF),
    background = CampusNavyDeep,
    onBackground = CampusTextPrimaryDark,
    surface = CampusNavySurfaceDark,
    onSurface = CampusTextPrimaryDark,
    surfaceVariant = CampusNavyContainerDark,
    onSurfaceVariant = CampusTextSecondaryDark,
    outline = CampusOutlineDark,
    error = CampusDanger,
    onError = Color.White
)

private val CampusLightColorScheme = lightColorScheme(
    primary = CampusNavy,
    onPrimary = Color.White,
    primaryContainer = CampusBlueSoft,
    onPrimaryContainer = CampusNavy,
    secondary = CampusBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F7FA),
    onSecondaryContainer = Color(0xFF064E63),
    tertiary = CampusViolet,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF3E8FF),
    onTertiaryContainer = Color(0xFF4C1D95),
    background = CampusLightBg,
    onBackground = CampusTextPrimaryLight,
    surface = CampusLightSurface,
    onSurface = CampusTextPrimaryLight,
    surfaceVariant = CampusLightSurfaceVariant,
    onSurfaceVariant = CampusTextSecondaryLight,
    outline = CampusOutlineLight,
    error = CampusDanger,
    onError = Color.White
)

val CampusShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CampusOneTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) CampusDarkColorScheme else CampusLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = CampusTypography,
        shapes = CampusShapes,
        content = content
    )
}
