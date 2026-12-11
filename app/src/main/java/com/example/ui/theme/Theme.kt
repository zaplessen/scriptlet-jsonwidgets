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
import androidx.compose.ui.unit.dp

@Immutable
data class ScriptletExtendedColors(
    val borderSubtle: Color,
    val codeBackground: Color,
    val codeGutter: Color,
    val consoleDrawerBg: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color
)

val LocalScriptletColors = staticCompositionLocalOf {
    ScriptletExtendedColors(
        borderSubtle = StudioLightBorder,
        codeBackground = Color(0xFFFFFFFF),
        codeGutter = Color(0xFFF1F5F9),
        consoleDrawerBg = Color(0xFFF8FAFC),
        success = EmeraldLight,
        successContainer = EmeraldContainerLight,
        warning = AmberLight,
        warningContainer = AmberContainerLight
    )
}

private val ScriptletLightColorScheme = lightColorScheme(
    primary = CyanPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = CyanContainerLight,
    onPrimaryContainer = Color(0xFF111111),
    secondary = EmeraldLight,
    onSecondary = Color.White,
    secondaryContainer = EmeraldContainerLight,
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = AmberLight,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = Color(0xFF78350F),
    error = RoseLight,
    onError = Color.White,
    errorContainer = RoseContainerLight,
    onErrorContainer = Color(0xFF881337),
    background = StudioLightBg,
    onBackground = TextPrimaryLight,
    surface = StudioLightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = StudioLightSurfaceElevated,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = StudioLightSurface,
    surfaceContainer = StudioLightSurfaceElevated,
    surfaceContainerHigh = Color(0xFFEAEAEB),
    outline = StudioLightBorder,
    outlineVariant = Color(0xFFDCDCDC)
)

private val ScriptletDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = Color(0xFF041E2B),
    primaryContainer = ElectricCyanContainer,
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = EmeraldMint,
    onSecondary = Color(0xFF022C22),
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = AmberSpark,
    onTertiary = Color(0xFF291800),
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = Color(0xFFFDE68A),
    error = RoseError,
    onError = Color(0xFF3B0615),
    errorContainer = RoseContainer,
    onErrorContainer = Color(0xFFFFE4E6),
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = Color(0xFF070B14),
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1E293B)
)

private val ScriptletShapes = Shapes(
    small = SmoothRoundedCornerShape(12.dp, DEFAULT_CORNER_SMOOTHING),
    medium = SmoothRoundedCornerShape(22.dp, DEFAULT_CORNER_SMOOTHING),
    large = SmoothRoundedCornerShape(28.dp, DEFAULT_CORNER_SMOOTHING)
)

@Composable
fun ScriptletTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ScriptletDarkColorScheme else ScriptletLightColorScheme
    val extendedColors = if (darkTheme) {
        ScriptletExtendedColors(
            borderSubtle = ObsidianBorder,
            codeBackground = Color(0xFF070B14),
            codeGutter = Color(0xFF0E1525),
            consoleDrawerBg = Color(0xFF050811),
            success = EmeraldMint,
            successContainer = EmeraldContainer,
            warning = AmberSpark,
            warningContainer = AmberContainer
        )
    } else {
        ScriptletExtendedColors(
            borderSubtle = StudioLightBorder,
            codeBackground = Color(0xFFFFFFFF),
            codeGutter = Color(0xFFF1F5F9),
            consoleDrawerBg = Color(0xFFF8FAFC),
            success = EmeraldLight,
            successContainer = EmeraldContainerLight,
            warning = AmberLight,
            warningContainer = AmberContainerLight
        )
    }

    CompositionLocalProvider(LocalScriptletColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ScriptletTypography,
            shapes = ScriptletShapes,
            content = content
        )
    }
}
