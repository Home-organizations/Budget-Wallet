package com.example.ui.theme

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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@Immutable
data class AsserWalletExtendedColors(
    val isDark: Boolean,
    val surplus: Color,
    val surplusBackground: Color,
    val deficit: Color,
    val deficitBackground: Color,
    val gold: Color,
    val goldContainer: Color,
    val onGoldContainer: Color,
    val cardBorder: Color,
    val elevatedCard: Color,
    val inputBackground: Color,
    val subtleText: Color
)

private val DarkExtendedColors = AsserWalletExtendedColors(
    isDark = true,
    surplus = SurplusGreenDark,
    surplusBackground = SurplusBgDark,
    deficit = DeficitCoralDark,
    deficitBackground = DeficitBgDark,
    gold = GoldAccentDark,
    goldContainer = GoldContainerDark,
    onGoldContainer = GoldOnContainerDark,
    cardBorder = NavyBorderDark,
    elevatedCard = NavySurfaceElevatedDark,
    inputBackground = NavySurfaceVariantDark,
    subtleText = TextTertiaryDark
)

private val LightExtendedColors = AsserWalletExtendedColors(
    isDark = false,
    surplus = SurplusGreenLight,
    surplusBackground = SurplusBgLight,
    deficit = DeficitCoralLight,
    deficitBackground = DeficitBgLight,
    gold = GoldAccentLight,
    goldContainer = GoldContainerLight,
    onGoldContainer = GoldOnContainerLight,
    cardBorder = LightBorder,
    elevatedCard = LightSurfaceElevated,
    inputBackground = LightSurfaceVariant,
    subtleText = TextTertiaryLight
)

val LocalAsserColors = staticCompositionLocalOf { DarkExtendedColors }

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldPrimaryDark,
    onPrimary = EmeraldOnPrimaryDark,
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = EmeraldOnContainerDark,
    secondary = GoldAccentDark,
    onSecondary = Color(0xFF281C00),
    secondaryContainer = GoldContainerDark,
    onSecondaryContainer = GoldOnContainerDark,
    tertiary = Color(0xFF38BDF8),
    onTertiary = Color(0xFF002133),
    background = NavyCanvasDark,
    onBackground = TextPrimaryDark,
    surface = NavySurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = NavySurfaceVariantDark,
    onSurfaceVariant = TextSecondaryDark,
    outline = NavyBorderDark,
    outlineVariant = Color(0xFF1C354C),
    error = DeficitCoralDark,
    onError = Color(0xFF3A000A),
    errorContainer = DeficitBgDark,
    onErrorContainer = Color(0xFFFFDAD6)
)

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimaryLight,
    onPrimary = EmeraldOnPrimaryLight,
    primaryContainer = EmeraldContainerLight,
    onPrimaryContainer = EmeraldOnContainerLight,
    secondary = GoldAccentLight,
    onSecondary = Color.White,
    secondaryContainer = GoldContainerLight,
    onSecondaryContainer = GoldOnContainerLight,
    tertiary = Color(0xFF0284C7),
    onTertiary = Color.White,
    background = LightCanvas,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = LightBorder,
    outlineVariant = Color(0xFFDCE6EE),
    error = DeficitCoralLight,
    onError = Color.White,
    errorContainer = DeficitBgLight,
    onErrorContainer = Color(0xFF7F1D1D)
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AsserWalletTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalAsserColors provides extendedColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}

object AsserTheme {
    val colors: AsserWalletExtendedColors
        @Composable get() = LocalAsserColors.current
}
