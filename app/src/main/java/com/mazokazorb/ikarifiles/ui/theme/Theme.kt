package com.mazokazorb.ikarifiles.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.model.AppThemeMode

// IkariFiles cohesive brand palette (zero third-party brand naming)
val IkariTeal = Color(0xFF00D4AA)
val IkariTealDark = Color(0xFF008F72)
val IkariTealSoft = Color(0xFF153835)
val IkariCyan = Color(0xFF38BDF8)     // Video, TV Cast, Downloads
val IkariMint = Color(0xFF10B981)     // Audio, Music, Clean/Success
val IkariAmber = Color(0xFFF59E0B)    // Images, Favorites, Warnings
val IkariViolet = Color(0xFFA78BFA)   // Documents, Books, Archives
val IkariRose = Color(0xFFF43F5E)     // Danger, Delete, Vault
val DangerRed = IkariRose
val WarnAmber = IkariAmber

private val DarkScheme = darkColorScheme(
    primary = IkariTeal,
    onPrimary = Color(0xFF04201A),
    primaryContainer = Color(0xFF0E332D),
    onPrimaryContainer = Color(0xFF9DF7E2),
    secondary = IkariCyan,
    onSecondary = Color(0xFF031C2B),
    secondaryContainer = Color(0xFF102A3A),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = IkariMint,
    onTertiary = Color(0xFF022117),
    tertiaryContainer = Color(0xFF0D2E23),
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = Color(0xFF0B1115),
    onBackground = Color(0xFFEBF2F5),
    surface = Color(0xFF121A20),
    onSurface = Color(0xFFEBF2F5),
    surfaceVariant = Color(0xFF1B262E),
    onSurfaceVariant = Color(0xFF99AEBA),
    outline = Color(0xFF2B3B45),
    outlineVariant = Color(0xFF1F2D35),
    error = IkariRose,
    onError = Color.White
)

private val OledScheme = darkColorScheme(
    primary = IkariTeal,
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF0A241F),
    onPrimaryContainer = Color(0xFF9DF7E2),
    secondary = IkariCyan,
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF0A1D29),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = IkariMint,
    onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFF072119),
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF3F7F9),
    surface = Color(0xFF080B0D),
    onSurface = Color(0xFFF3F7F9),
    surfaceVariant = Color(0xFF12181C),
    onSurfaceVariant = Color(0xFF94A6B0),
    outline = Color(0xFF222E36),
    outlineVariant = Color(0xFF151E24),
    error = IkariRose,
    onError = Color.White
)

private val LightScheme = lightColorScheme(
    primary = IkariTealDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD0F5EC),
    onPrimaryContainer = Color(0xFF002E23),
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCF2FC),
    onSecondaryContainer = Color(0xFF073047),
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF022C20),
    background = Color(0xFFF3F6F8),
    onBackground = Color(0xFF0F191F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F191F),
    surfaceVariant = Color(0xFFE5ECEF),
    onSurfaceVariant = Color(0xFF4A5F6B),
    outline = Color(0xFFC5D2D9),
    outlineVariant = Color(0xFFDCE4E8),
    error = Color(0xFFE11D48),
    onError = Color.White
)

private val IkariTypography = Typography(
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun IkariFilesTheme(
    mode: AppThemeMode,
    content: @Composable () -> Unit
) {
    val scheme = when (mode) {
        AppThemeMode.DARK -> DarkScheme
        AppThemeMode.OLED -> OledScheme
        AppThemeMode.LIGHT -> LightScheme
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = IkariTypography,
        content = content
    )
}


// Unified IkariFiles Design System Tokens
val IkariRadiusSmall = androidx.compose.ui.unit.Dp(8f)
val IkariRadiusMedium = androidx.compose.ui.unit.Dp(12f)
val IkariRadiusLarge = androidx.compose.ui.unit.Dp(16f)
