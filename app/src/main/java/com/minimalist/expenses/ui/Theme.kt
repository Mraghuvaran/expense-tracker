package com.minimalist.expenses.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.minimalist.expenses.R

val AppFontFamily = FontFamily(
    Font(R.font.inter_light, FontWeight.Thin),
    Font(R.font.inter_light, FontWeight.ExtraLight),
    Font(R.font.inter_light, FontWeight.Light),
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium)
)

// Riso Editorial / Numerals Font: Fraunces serif for tabular financial figures and display
val DisplayFontFamily = FontFamily(
    Font(R.font.fraunces_medium, FontWeight.Medium),
    Font(R.font.fraunces_semibold, FontWeight.SemiBold)
)

// Riso Print Chunky Structural Typography Scale:
// 1. Chunky structural type with bold weights
// 2. Micro-labels are 800-weight at 0.14em tracking
// 3. Tabular numbers across displays and figures
private val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = DisplayFontFamily, fontSize = 54.sp, lineHeight = 60.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.03).sp, fontFeatureSettings = "tnum"),
    displayMedium = TextStyle(fontFamily = DisplayFontFamily, fontSize = 42.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).sp, fontFeatureSettings = "tnum"),
    displaySmall = TextStyle(fontFamily = DisplayFontFamily, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).sp, fontFeatureSettings = "tnum"),
    headlineLarge = TextStyle(fontFamily = AppFontFamily, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.02).sp),
    headlineMedium = TextStyle(fontFamily = AppFontFamily, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.01).sp),
    headlineSmall = TextStyle(fontFamily = AppFontFamily, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.sp),
    titleLarge = TextStyle(fontFamily = AppFontFamily, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontFamily = AppFontFamily, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.05.sp),
    titleSmall = TextStyle(fontFamily = AppFontFamily, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontFamily = AppFontFamily, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontFamily = AppFontFamily, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.2.sp),
    bodySmall = TextStyle(fontFamily = AppFontFamily, fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.3.sp),
    labelLarge = TextStyle(fontFamily = AppFontFamily, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.14.sp),
    labelMedium = TextStyle(fontFamily = AppFontFamily, fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.14.sp),
    labelSmall = TextStyle(fontFamily = AppFontFamily, fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.14.sp)
)

// --- Riso Light Substrate (Warm Newsprint Paper + Flat Spot Inks) ---
private val RisoLightColorScheme = lightColorScheme(
    background = RisoPaper,                      // Warm unbleached newsprint
    surface = RisoPaper,
    onBackground = RisoInk,                      // Deep carbon black ink
    onSurface = RisoInk,
    primary = RisoYellow,                        // Fluorescent Acid Yellow
    onPrimary = RisoInk,
    primaryContainer = Color(0xFFFFE885),
    onPrimaryContainer = RisoInk,
    secondary = RisoIncome,                      // Semantic Print Emerald
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCF2DF),
    onSecondaryContainer = Color(0xFF004D2A),
    tertiary = RisoBlue,                         // Fluorescent Cobalt Blue
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD8E2FF),
    onTertiaryContainer = Color(0xFF0C247A),
    surfaceVariant = Color(0xFFE5DFC2),
    surfaceContainerLowest = Color(0xFFFFFFFF),  // Pure card stock
    surfaceContainerLow = Color(0xFFEBE6DC),
    surfaceContainer = RisoCard,                 // Clean card stock
    surfaceContainerHigh = Color(0xFFE2DDD3),    // Elevated block
    surfaceContainerHighest = Color(0xFFD6CFC3), // Input / Search container
    outline = RisoInk,                           // 2px solid ink boundary
    outlineVariant = Color(0xFFCCC5B8),
    onSurfaceVariant = RisoInkSoft,              // Midtone stone ink
    error = RisoExpense,                         // Semantic Print Expense Red
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD4),
    onErrorContainer = Color(0xFF410002)
)

// --- Riso Dark Substrate (Darkroom Charcoal + Flat Fluorescent Inks) ---
private val RisoDarkColorScheme = darkColorScheme(
    background = RisoDarkPaper,                  // Deep darkroom paper (#0F0E0C)
    surface = RisoDarkPaper,
    onBackground = RisoPaper,                    // Bright unbleached paper ink
    onSurface = RisoPaper,
    primary = RisoYellow,                        // Fluorescent Acid Yellow
    onPrimary = RisoInk,
    primaryContainer = Color(0xFF4D3C00),
    onPrimaryContainer = Color(0xFFFFE599),
    secondary = RisoGreen,                       // Fluorescent Emerald Green
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF00391D),
    onSecondaryContainer = Color(0xFF6CF5A8),
    tertiary = RisoBlue,                         // Fluorescent Cobalt Blue
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF142B80),
    onTertiaryContainer = Color(0xFFB8C8FF),
    surfaceVariant = Color(0xFF2C2823),
    surfaceContainerLowest = Color(0xFF080706),
    surfaceContainerLow = Color(0xFF141210),
    surfaceContainer = RisoDarkCard,             // Inverted print card (#1A1815)
    surfaceContainerHigh = Color(0xFF23201C),
    surfaceContainerHighest = Color(0xFF2F2B25),
    outline = Color(0xFF7D7568),                 // Crisp darkroom stone ink (legible 2px borders)
    outlineVariant = Color(0xFF3A352E),
    onSurfaceVariant = Color(0xFFBEB6A9),        // Lifted for WCAG AA >= 4.5 on High cards
    error = RisoExpense,                         // Fluorescent Expense Red
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF5C150B),
    onErrorContainer = Color(0xFFFFDAD4)
)

@Composable
fun ExpenseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) RisoDarkColorScheme else RisoLightColorScheme,
        typography = AppTypography
    ) {
        content()
    }
}
