package com.agypocket.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class AppPalette(
    val isDark: Boolean,
    val bgLight: Color,
    val surfaceWhite: Color,
    val surfaceMuted: Color,
    val primaryBlue: Color,
    val primaryBlueSoft: Color,
    val primaryBlueBorder: Color,
    val successGreen: Color,
    val successGreenSoft: Color,
    val warningAmber: Color,
    val warningAmberSoft: Color,
    val errorRed: Color,
    val errorRedSoft: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val borderHairline: Color,
    val codeBgLight: Color,
    val codeTextLight: Color,
    val diffAddBg: Color,
    val diffAddText: Color,
    val diffDelBg: Color,
    val diffDelText: Color,
    val drawerBg: Color,
    val userBubbleBg: Color,
    val userBubbleBorder: Color,
    val claudePillBg: Color,
    val claudePillText: Color,
    val tableRowAltBg: Color
)

val LightAppPalette = AppPalette(
    isDark = false,
    bgLight = Color(0xFFF5F7FB),
    surfaceWhite = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFEEF2F8),
    primaryBlue = Color(0xFF2563EB),
    primaryBlueSoft = Color(0xFFEFF6FF),
    primaryBlueBorder = Color(0xFFBFDBFE),
    successGreen = Color(0xFF059669),
    successGreenSoft = Color(0xFFECFDF5),
    warningAmber = Color(0xFFD97706),
    warningAmberSoft = Color(0xFFFFFBEB),
    errorRed = Color(0xFFDC2626),
    errorRedSoft = Color(0xFFFEF2F2),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF64748B),
    textTertiary = Color(0xFF94A3B8),
    borderHairline = Color(0xFFE2E8F0),
    codeBgLight = Color(0xFFF1F5F9),
    codeTextLight = Color(0xFF1E293B),
    diffAddBg = Color(0xFFDCFCE7),
    diffAddText = Color(0xFF166534),
    diffDelBg = Color(0xFFFEE2E2),
    diffDelText = Color(0xFF991B1B),
    drawerBg = Color(0xFFFAFBFD),
    userBubbleBg = Color(0xFFEAF1FB),
    userBubbleBorder = Color(0xFFFFFFFF),
    claudePillBg = Color(0xFFFFF3EE),
    claudePillText = Color(0xFFB45309),
    tableRowAltBg = Color(0xFFF8FAFC)
)

val DarkAppPalette = AppPalette(
    isDark = true,
    bgLight = Color(0xFF0B1120),
    surfaceWhite = Color(0xFF131C2E),
    surfaceMuted = Color(0xFF1C2842),
    primaryBlue = Color(0xFF60A5FA),
    primaryBlueSoft = Color(0xFF172554),
    primaryBlueBorder = Color(0xFF1E3A8A),
    successGreen = Color(0xFF34D399),
    successGreenSoft = Color(0xFF064E3B),
    warningAmber = Color(0xFFFBBF24),
    warningAmberSoft = Color(0xFF451A03),
    errorRed = Color(0xFFF87171),
    errorRedSoft = Color(0xFF450A0A),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF94A3B8),
    textTertiary = Color(0xFF64748B),
    borderHairline = Color(0xFF243450),
    codeBgLight = Color(0xFF0E1626),
    codeTextLight = Color(0xFFE2E8F0),
    diffAddBg = Color(0xFF064E3B),
    diffAddText = Color(0xFF6EE7B7),
    diffDelBg = Color(0xFF4C0519),
    diffDelText = Color(0xFFFCA5A5),
    drawerBg = Color(0xFF0F172A),
    userBubbleBg = Color(0xFF1B335D),
    userBubbleBorder = Color(0xFF2A4A82),
    claudePillBg = Color(0xFF2B1B14),
    claudePillText = Color(0xFFF3A787),
    tableRowAltBg = Color(0xFF152036)
)

val LocalAppPalette = staticCompositionLocalOf { LightAppPalette }

// Always-crisp solid button blue (keeps white foreground legible in both Light & Dark modes)
val SolidBlueButton = Color(0xFF2563EB)

// Theme-aware dynamic palette tokens (automatically switch between Light & Dark Liquid Glass!)
val BgLight: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.bgLight
val SurfaceWhite: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.surfaceWhite
val SurfaceMuted: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.surfaceMuted
val PrimaryBlue: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.primaryBlue
val PrimaryBlueSoft: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.primaryBlueSoft
val PrimaryBlueBorder: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.primaryBlueBorder
val SuccessGreen: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.successGreen
val SuccessGreenSoft: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.successGreenSoft
val WarningAmber: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.warningAmber
val WarningAmberSoft: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.warningAmberSoft
val ErrorRed: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.errorRed
val ErrorRedSoft: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.errorRedSoft
val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.textPrimary
val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.textSecondary
val TextTertiary: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.textTertiary
val BorderHairline: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.borderHairline
val CodeBgLight: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.codeBgLight
val CodeTextLight: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.codeTextLight
val DiffAddBg: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.diffAddBg
val DiffAddText: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.diffAddText
val DiffDelBg: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.diffDelBg
val DiffDelText: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.diffDelText
