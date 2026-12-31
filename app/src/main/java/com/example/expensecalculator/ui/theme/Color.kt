package com.example.expensecalculator.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.example.expensecalculator.util.tr

/**
 * Color palettes the user can pick in More → Appearance.
 *
 * They are tuned to be easy on the eyes: mid-saturation accents, warm off-white
 * backgrounds instead of pure white, soft slate instead of pure black in dark mode,
 * and text that is never 100% black or white.
 */
enum class AppPalette(
    private val english: String,
    val primary: Color,
    val primaryDark: Color,
    val secondary: Color,
    val secondaryDark: Color,
    val tertiary: Color,
    /** Gradient for the balance card and login header, light theme. */
    val gradient: List<Color>,
    /** Slightly deeper, calmer gradient for dark theme. */
    val gradientDark: List<Color>,
) {
    OCEAN(
        "Ocean",
        primary = Color(0xFF0E7C86), primaryDark = Color(0xFF6FD3D8),
        secondary = Color(0xFF3B82F6), secondaryDark = Color(0xFF93C5FD),
        tertiary = Color(0xFFF2766B),
        gradient = listOf(Color(0xFF0F766E), Color(0xFF0E7490), Color(0xFF4F7CEC)),
        gradientDark = listOf(Color(0xFF115E59), Color(0xFF155E75), Color(0xFF3B5BB5)),
    ),
    SUNSET(
        "Sunset",
        primary = Color(0xFFD9604C), primaryDark = Color(0xFFFFA594),
        secondary = Color(0xFFE59A3B), secondaryDark = Color(0xFFFFCB80),
        tertiary = Color(0xFF8B5CF6),
        gradient = listOf(Color(0xFFE76F51), Color(0xFFF08A5D), Color(0xFFF4A261)),
        gradientDark = listOf(Color(0xFFB04A3A), Color(0xFFC0643F), Color(0xFFC07D3E)),
    ),
    LAVENDER(
        "Lavender",
        primary = Color(0xFF6E5FD3), primaryDark = Color(0xFFB9AEFF),
        secondary = Color(0xFFD36BA6), secondaryDark = Color(0xFFF5A8D2),
        tertiary = Color(0xFF14B8A6),
        gradient = listOf(Color(0xFF6E5FD3), Color(0xFF9272D8), Color(0xFFD47FB4)),
        gradientDark = listOf(Color(0xFF4C3FA6), Color(0xFF6A4FAE), Color(0xFF9C5584)),
    ),
    FOREST(
        "Forest",
        primary = Color(0xFF2E8B57), primaryDark = Color(0xFF86D9A8),
        secondary = Color(0xFF7BA23F), secondaryDark = Color(0xFFC2E08A),
        tertiary = Color(0xFFE07A5F),
        gradient = listOf(Color(0xFF1F7A54), Color(0xFF2E9A68), Color(0xFF7FB95A)),
        gradientDark = listOf(Color(0xFF175C40), Color(0xFF22704D), Color(0xFF5A8540)),
    ),
    MIDNIGHT(
        "Midnight",
        primary = Color(0xFF5458D8), primaryDark = Color(0xFFA8ABFF),
        secondary = Color(0xFF8B5CF6), secondaryDark = Color(0xFFC4B5FD),
        tertiary = Color(0xFFF472B6),
        gradient = listOf(Color(0xFF3F3DB8), Color(0xFF5B5BD6), Color(0xFF8B5CF6)),
        gradientDark = listOf(Color(0xFF2E2C8A), Color(0xFF4342A6), Color(0xFF6A46B8)),
    );

    val label: String get() = tr(english)

    companion object {
        fun from(name: String?) = entries.firstOrNull { it.name == name } ?: OCEAN
    }
}

// Neutrals — warm, low-glare.
val LightBackground = Color(0xFFF6F5F1)
val LightSurface = Color(0xFFFFFEFB)
val LightOnSurface = Color(0xFF1E2430)
val LightOnSurfaceVariant = Color(0xFF5E6472)
val DarkBackground = Color(0xFF121419)
val DarkSurface = Color(0xFF1A1D24)
val DarkSurfaceHigh = Color(0xFF242833)
val DarkOnSurface = Color(0xFFE4E6EC)
val DarkOnSurfaceVariant = Color(0xFFA3A9B6)

// Money colors: softened so lists of numbers don't shout.
val IncomeGreen = Color(0xFF1E9E6A)
val IncomeGreenDark = Color(0xFF63D5A4)
val ExpenseRed = Color(0xFFDB5A5F)
val ExpenseRedDark = Color(0xFFFF8F87)
val WarningAmber = Color(0xFFE5A03A)

/** Blend a little of the accent into a neutral, so backgrounds feel themed without glare. */
fun tint(neutral: Color, accent: Color, amount: Float) = lerp(neutral, accent, amount)
