package com.example.expensecalculator.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.expensecalculator.util.Lang
import com.example.expensecalculator.util.Language

data class MoneyColors(val income: Color, val expense: Color, val warning: Color)

val LocalMoneyColors = staticCompositionLocalOf { MoneyColors(IncomeGreen, ExpenseRed, WarningAmber) }

/** Gradient for hero areas (balance card, login header); follows the chosen palette. */
val LocalHeroGradient = staticCompositionLocalOf { AppPalette.OCEAN.gradient }

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private fun lightScheme(p: AppPalette): ColorScheme = lightColorScheme(
    primary = p.primary,
    onPrimary = Color.White,
    primaryContainer = tint(LightSurface, p.primary, 0.16f),
    onPrimaryContainer = tint(LightOnSurface, p.primary, 0.55f),
    secondary = p.secondary,
    onSecondary = Color.White,
    secondaryContainer = tint(LightSurface, p.secondary, 0.16f),
    onSecondaryContainer = tint(LightOnSurface, p.secondary, 0.5f),
    tertiary = p.tertiary,
    tertiaryContainer = tint(LightSurface, p.tertiary, 0.16f),
    background = tint(LightBackground, p.primary, 0.025f),
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = tint(Color(0xFFEDECE7), p.primary, 0.05f),
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = LightSurface,
    surfaceContainer = tint(Color(0xFFF1F0EC), p.primary, 0.03f),
    surfaceContainerHigh = tint(Color(0xFFEAE9E4), p.primary, 0.04f),
    surfaceContainerHighest = tint(Color(0xFFE4E3DE), p.primary, 0.05f),
    outline = Color(0xFFB9BCC5),
    outlineVariant = Color(0xFFE3E2DD),
)

private fun darkScheme(p: AppPalette): ColorScheme = darkColorScheme(
    primary = p.primaryDark,
    onPrimary = tint(DarkBackground, p.primary, 0.35f),
    primaryContainer = tint(DarkSurface, p.primary, 0.32f),
    onPrimaryContainer = tint(DarkOnSurface, p.primaryDark, 0.4f),
    secondary = p.secondaryDark,
    secondaryContainer = tint(DarkSurface, p.secondary, 0.3f),
    onSecondaryContainer = DarkOnSurface,
    tertiary = p.tertiary,
    background = tint(DarkBackground, p.primary, 0.03f),
    onBackground = DarkOnSurface,
    surface = tint(DarkSurface, p.primary, 0.03f),
    onSurface = DarkOnSurface,
    surfaceVariant = tint(DarkSurfaceHigh, p.primary, 0.05f),
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = tint(DarkSurface, p.primary, 0.03f),
    surfaceContainer = tint(DarkSurface, p.primary, 0.04f),
    surfaceContainerHigh = tint(DarkSurfaceHigh, p.primary, 0.05f),
    surfaceContainerHighest = tint(Color(0xFF2C303C), p.primary, 0.06f),
    outline = Color(0xFF5B6170),
    outlineVariant = Color(0xFF2E323E),
)

/** Smoothly fades the main colors when the user switches palette or light/dark. */
@Composable
private fun ColorScheme.animated(): ColorScheme {
    @Composable fun a(c: Color) = animateColorAsState(c, tween(450), label = "color").value
    return copy(
        primary = a(primary), onPrimary = a(onPrimary),
        primaryContainer = a(primaryContainer), onPrimaryContainer = a(onPrimaryContainer),
        secondary = a(secondary), secondaryContainer = a(secondaryContainer),
        background = a(background), surface = a(surface), surfaceVariant = a(surfaceVariant),
        surfaceContainer = a(surfaceContainer), surfaceContainerHigh = a(surfaceContainerHigh),
        surfaceContainerLow = a(surfaceContainerLow),
        onSurface = a(onSurface), onSurfaceVariant = a(onSurfaceVariant), onBackground = a(onBackground),
        outlineVariant = a(outlineVariant),
    )
}

@Composable
fun ExpenseCalculatorTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    palette: AppPalette = AppPalette.OCEAN,
    content: @Composable () -> Unit
) {
    val base = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> darkScheme(palette)
        else -> lightScheme(palette)
    }
    val colorScheme = base.animated()
    val money = if (darkTheme) MoneyColors(IncomeGreenDark, ExpenseRedDark, WarningAmber)
    else MoneyColors(IncomeGreen, ExpenseRed, WarningAmber)
    val gradient = (if (darkTheme) palette.gradientDark else palette.gradient)
        .map { animateColorAsState(it, tween(450), label = "gradient").value }

    CompositionLocalProvider(LocalMoneyColors provides money, LocalHeroGradient provides gradient) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = remember(Language.current) { appTypography(tight = Language.current == Lang.EN || Language.current == Lang.ES) },
            shapes = AppShapes,
            content = content
        )
    }
}
