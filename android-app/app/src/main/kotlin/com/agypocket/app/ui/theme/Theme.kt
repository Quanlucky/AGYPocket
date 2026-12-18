package com.agypocket.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily

val LocalAppFontFamily = staticCompositionLocalOf<FontFamily> { FontFamily.Default }
val LocalAppFontScale = staticCompositionLocalOf { 1.0f }

private val CrispLightColorScheme = lightColorScheme(
    primary = LightAppPalette.primaryBlue,
    onPrimary = Color.White,
    primaryContainer = LightAppPalette.primaryBlueSoft,
    onPrimaryContainer = LightAppPalette.primaryBlue,
    secondary = LightAppPalette.successGreen,
    onSecondary = Color.White,
    secondaryContainer = LightAppPalette.successGreenSoft,
    onSecondaryContainer = LightAppPalette.successGreen,
    background = LightAppPalette.bgLight,
    onBackground = LightAppPalette.textPrimary,
    surface = LightAppPalette.surfaceWhite,
    onSurface = LightAppPalette.textPrimary,
    surfaceVariant = LightAppPalette.surfaceMuted,
    onSurfaceVariant = LightAppPalette.textSecondary,
    outline = LightAppPalette.borderHairline,
    outlineVariant = LightAppPalette.borderHairline,
    error = LightAppPalette.errorRed,
    onError = Color.White,
    errorContainer = LightAppPalette.errorRedSoft,
    onErrorContainer = LightAppPalette.errorRed
)

private val CrispDarkColorScheme = darkColorScheme(
    primary = DarkAppPalette.primaryBlue,
    onPrimary = Color(0xFF0B1120),
    primaryContainer = DarkAppPalette.primaryBlueSoft,
    onPrimaryContainer = DarkAppPalette.primaryBlue,
    secondary = DarkAppPalette.successGreen,
    onSecondary = Color(0xFF0B1120),
    secondaryContainer = DarkAppPalette.successGreenSoft,
    onSecondaryContainer = DarkAppPalette.successGreen,
    background = DarkAppPalette.bgLight,
    onBackground = DarkAppPalette.textPrimary,
    surface = DarkAppPalette.surfaceWhite,
    onSurface = DarkAppPalette.textPrimary,
    surfaceVariant = DarkAppPalette.surfaceMuted,
    onSurfaceVariant = DarkAppPalette.textSecondary,
    outline = DarkAppPalette.borderHairline,
    outlineVariant = DarkAppPalette.borderHairline,
    error = DarkAppPalette.errorRed,
    onError = Color(0xFF0B1120),
    errorContainer = DarkAppPalette.errorRedSoft,
    onErrorContainer = DarkAppPalette.errorRed
)

private fun buildAppTypography(ff: FontFamily): Typography {
    val base = Typography()
    fun TextStyle.withFont() = copy(fontFamily = ff)
    return Typography(
        displayLarge = base.displayLarge.withFont(),
        displayMedium = base.displayMedium.withFont(),
        displaySmall = base.displaySmall.withFont(),
        headlineLarge = base.headlineLarge.withFont(),
        headlineMedium = base.headlineMedium.withFont(),
        headlineSmall = base.headlineSmall.withFont(),
        titleLarge = base.titleLarge.withFont(),
        titleMedium = base.titleMedium.withFont(),
        titleSmall = base.titleSmall.withFont(),
        bodyLarge = base.bodyLarge.withFont(),
        bodyMedium = base.bodyMedium.withFont(),
        bodySmall = base.bodySmall.withFont(),
        labelLarge = base.labelLarge.withFont(),
        labelMedium = base.labelMedium.withFont(),
        labelSmall = base.labelSmall.withFont()
    )
}

@Composable
fun resolveIsDarkTheme(mode: String): Boolean = when (mode) {
    "dark" -> true
    "light" -> false
    else -> isSystemInDarkTheme()
}

@Composable
fun AGYPocketTheme(
    darkMode: String = "system",
    fontFamilyKey: String = "default",
    fontScale: Float = 1.0f,
    content: @Composable () -> Unit
) {
    val isDark = resolveIsDarkTheme(darkMode)
    val palette = if (isDark) DarkAppPalette else LightAppPalette
    val colorScheme = if (isDark) CrispDarkColorScheme else CrispLightColorScheme
    val fontFamily = remember(fontFamilyKey) { FontManager.resolveFontFamily(fontFamilyKey) }
    val typography = remember(fontFamily) { buildAppTypography(fontFamily) }
    val clampedScale = fontScale.coerceIn(0.85f, 1.25f)

    CompositionLocalProvider(
        LocalAppPalette provides palette,
        LocalAppFontFamily provides fontFamily,
        LocalAppFontScale provides clampedScale
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography
        ) {
            CompositionLocalProvider(
                LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = fontFamily)
            ) {
                content()
            }
        }
    }
}
