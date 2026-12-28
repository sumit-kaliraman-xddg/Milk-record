package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class MilkExtendedColors(
    val morningAccent: Color,
    val morningContainer: Color,
    val eveningAccent: Color,
    val eveningContainer: Color,
    val inputWell: Color,
    val inputWellBorder: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val onHero: Color,
    val cardBorder: Color,
    val syncPillBg: Color,
    val syncPillText: Color,
)

private val DarkExtendedColors = MilkExtendedColors(
    morningAccent = MorningAmberDark,
    morningContainer = MorningAmberBgDark,
    eveningAccent = EveningIndigoDark,
    eveningContainer = EveningIndigoBgDark,
    inputWell = InputWellDark,
    inputWellBorder = InputWellBorderDark,
    heroStart = Color(0xFF5BE7B9),
    heroEnd = Color(0xFF2EC498),
    onHero = Color(0xFF042219),
    cardBorder = Color(0xFF1D352C),
    syncPillBg = Color(0xFF10382B),
    syncPillText = Color(0xFF62EBBF),
)

private val LightExtendedColors = MilkExtendedColors(
    morningAccent = MorningAmberLight,
    morningContainer = MorningAmberBgLight,
    eveningAccent = EveningIndigoLight,
    eveningContainer = EveningIndigoBgLight,
    inputWell = InputWellLight,
    inputWellBorder = InputWellBorderLight,
    heroStart = Color(0xFF0F8261),
    heroEnd = Color(0xFF085B43),
    onHero = Color(0xFFFFFFFF),
    cardBorder = Color(0xFFD5E5DF),
    syncPillBg = Color(0xFFD5F5E9),
    syncPillText = Color(0xFF085D44),
)

val LocalMilkColors = staticCompositionLocalOf { DarkExtendedColors }

private val MilkDarkColorScheme = darkColorScheme(
    primary = EmeraldMint,
    onPrimary = EmeraldOnPrimary,
    primaryContainer = EmeraldPrimaryContainer,
    onPrimaryContainer = EmeraldOnPrimaryContainer,
    secondary = EmeraldMintDeep,
    onSecondary = EmeraldOnPrimary,
    secondaryContainer = Color(0xFF14382C),
    onSecondaryContainer = Color(0xFFC2FBE8),
    tertiary = MorningAmberDark,
    onTertiary = Color(0xFF2E1A00),
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceContainerHigh,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
)

private val MilkLightColorScheme = lightColorScheme(
    primary = ForestEmerald,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = ForestEmeraldLight,
    onSecondary = LightOnPrimary,
    secondaryContainer = Color(0xFFDEF7EE),
    onSecondaryContainer = Color(0xFF053526),
    tertiary = MorningAmberLight,
    onTertiary = Color(0xFFFFFFFF),
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceContainerHigh,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurfaceContainer,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
)

val MilkShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM,
}

@Composable
fun MilkRecordTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDarkTheme) MilkDarkColorScheme else MilkLightColorScheme
    val extendedColors = if (useDarkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalMilkColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = MilkShapes,
            content = content
        )
    }
}
