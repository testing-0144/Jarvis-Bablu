package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class BabluExtendedColors(
    val surfaceRaised: Color,
    val divider: Color,
    val goldAccent: Color,
    val success: Color,
    val warning: Color,
    val primaryPressed: Color
)

val LocalBabluColors = staticCompositionLocalOf {
    BabluExtendedColors(
        surfaceRaised = DarkSurfaceRaised,
        divider = DarkDivider,
        goldAccent = DarkAccentGold,
        success = DarkSuccess,
        warning = DarkWarning,
        primaryPressed = DarkPrimaryPressed
    )
}

private val BabluDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = Color(0xFF03151B),
    primaryContainer = DarkPrimaryPressed,
    onPrimaryContainer = DarkTextPrimary,
    secondary = DarkAccentGold,
    onSecondary = Color(0xFF1F1600),
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceRaised,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkDivider,
    error = DarkError,
    onError = Color(0xFF2B0606)
)

private val BabluLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFFAFE),
    onPrimaryContainer = LightTextPrimary,
    secondary = LightAccentGold,
    onSecondary = Color.White,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceRaised,
    onSurfaceVariant = LightTextSecondary,
    outline = LightDivider,
    error = LightError,
    onError = Color.White
)

private val BabluShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp)
)

@Composable
fun BabluTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) BabluDarkColorScheme else BabluLightColorScheme
    val extended = if (darkTheme) {
        BabluExtendedColors(
            surfaceRaised = DarkSurfaceRaised,
            divider = DarkDivider,
            goldAccent = DarkAccentGold,
            success = DarkSuccess,
            warning = DarkWarning,
            primaryPressed = DarkPrimaryPressed
        )
    } else {
        BabluExtendedColors(
            surfaceRaised = LightSurfaceRaised,
            divider = LightDivider,
            goldAccent = LightAccentGold,
            success = LightSuccess,
            warning = LightWarning,
            primaryPressed = LightPrimary
        )
    }

    CompositionLocalProvider(LocalBabluColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = BabluTypography,
            shapes = BabluShapes,
            content = content
        )
    }
}
