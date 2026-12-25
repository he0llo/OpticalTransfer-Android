package he.opticaltransfer.llo.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Optical Precision MD3 Palette — Cyan-Teal primary, Slate secondary, Telemetry Amber tertiary
val OpticalDarkColorScheme = darkColorScheme(
    primary = Color(0xFF58D5E8),
    onPrimary = Color(0xFF00363E),
    primaryContainer = Color(0xFF004F5A),
    onPrimaryContainer = Color(0xFFA6EEFA),
    secondary = Color(0xFFB2CBD0),
    onSecondary = Color(0xFF1D3438),
    secondaryContainer = Color(0xFF334B4F),
    onSecondaryContainer = Color(0xFFCEE7EC),
    tertiary = Color(0xFFF6BD52),
    onTertiary = Color(0xFF422C00),
    tertiaryContainer = Color(0xFF5F4100),
    onTertiaryContainer = Color(0xFFFFDF9E),
    background = Color(0xFF0B0F14),
    onBackground = Color(0xFFE1E6EC),
    surface = Color(0xFF0E1319),
    onSurface = Color(0xFFE1E6EC),
    surfaceVariant = Color(0xFF1E2631),
    onSurfaceVariant = Color(0xFF9AA7B8),
    surfaceContainerLowest = Color(0xFF080C10),
    surfaceContainerLow = Color(0xFF131922),
    surfaceContainer = Color(0xFF18202B),
    surfaceContainerHigh = Color(0xFF212A38),
    surfaceContainerHighest = Color(0xFF2B3647),
    outline = Color(0xFF5A687A),
    outlineVariant = Color(0xFF2B3646),
    error = Color(0xFFFF897D),
    onError = Color(0xFF5F1412),
    errorContainer = Color(0xFF7D2A24),
    onErrorContainer = Color(0xFFFFDAD6),
)

val OpticalLightColorScheme = lightColorScheme(
    primary = Color(0xFF006876),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA6EEFA),
    onPrimaryContainer = Color(0xFF001F25),
    secondary = Color(0xFF4A6267),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCEE7EC),
    onSecondaryContainer = Color(0xFF051F23),
    tertiary = Color(0xFF7D5700),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDF9E),
    onTertiaryContainer = Color(0xFF271900),
    background = Color(0xFFF5F8FA),
    onBackground = Color(0xFF151C22),
    surface = Color(0xFFF5F8FA),
    onSurface = Color(0xFF151C22),
    surfaceVariant = Color(0xFFDCE5EB),
    onSurfaceVariant = Color(0xFF4A5866),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEEF3F6),
    surfaceContainer = Color(0xFFE8EFF3),
    surfaceContainerHigh = Color(0xFFE1E9EE),
    surfaceContainerHighest = Color(0xFFDAE3E9),
    outline = Color(0xFF6E7D8C),
    outlineVariant = Color(0xFFC5D0DA),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

@Immutable
data class OpticalExtendedColors(
    val verified: Color,
    val verifiedContainer: Color,
    val onVerifiedContainer: Color,
    val telemetryAmber: Color,
    val bracketPalette: List<Color>,
)

val DarkOpticalColors = OpticalExtendedColors(
    verified = Color(0xFF34D399),
    verifiedContainer = Color(0xFF064E3B),
    onVerifiedContainer = Color(0xFFA7F3D0),
    telemetryAmber = Color(0xFFF6BD52),
    bracketPalette = listOf(
        Color(0xFF42E8FF), // cyan
        Color(0xFF54FF7E), // green
        Color(0xFFFFD94A), // amber
        Color(0xFFFF6AD5), // pink
        Color(0xFFC08BFF), // violet
        Color(0xFFFF9A4D), // orange
        Color(0xFF8DFF4A), // lime
        Color(0xFFFF5F5F), // coral
        Color(0xFFFFFFFF), // white
    ),
)

val LightOpticalColors = OpticalExtendedColors(
    verified = Color(0xFF0D7A52),
    verifiedContainer = Color(0xFFC7F9E5),
    onVerifiedContainer = Color(0xFF002114),
    telemetryAmber = Color(0xFF9A6A00),
    bracketPalette = DarkOpticalColors.bracketPalette,
)

val LocalOpticalColors = staticCompositionLocalOf { DarkOpticalColors }
