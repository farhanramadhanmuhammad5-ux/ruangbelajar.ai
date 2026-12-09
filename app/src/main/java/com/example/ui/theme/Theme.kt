package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class ScholarSemanticColors(
    val highlightWash: Color,
    val verifiedBadge: Color,
    val recordingActive: Color,
    val warningAmber: Color,
)

val LocalScholarColors = staticCompositionLocalOf {
    ScholarSemanticColors(
        highlightWash = HighlightWashLight,
        verifiedBadge = SageTertiary,
        recordingActive = TerracottaSecondary,
        warningAmber = TerracottaSecondary
    )
}

private val LightColorScheme = lightColorScheme(
    primary = IndigoInkPrimary,
    onPrimary = Color.White,
    primaryContainer = IndigoInkContainer,
    onPrimaryContainer = OnIndigoInkContainer,
    secondary = TerracottaSecondary,
    onSecondary = Color.White,
    secondaryContainer = TerracottaContainer,
    onSecondaryContainer = OnTerracottaContainer,
    tertiary = SageTertiary,
    onTertiary = Color.White,
    tertiaryContainer = SageContainer,
    onTertiaryContainer = OnSageContainer,
    background = WarmPaperBg,
    onBackground = DeepSlateText,
    surface = IvorySurface,
    onSurface = DeepSlateText,
    surfaceVariant = WarmParchmentSurface,
    onSurfaceVariant = MutedSlateText,
    surfaceContainerLowest = IvorySurface,
    surfaceContainerLow = WarmPaperBg,
    surfaceContainer = WarmParchmentSurface,
    surfaceContainerHigh = WarmSandContainer,
    surfaceContainerHighest = WarmSandHigh,
    outline = PaperOutline,
    outlineVariant = PaperOutlineVariant,
    error = CrimsonError,
    onError = Color.White,
    errorContainer = CrimsonContainer,
    onErrorContainer = OnCrimsonContainer
)

private val DarkColorScheme = darkColorScheme(
    primary = SoftPeriwinklePrimary,
    onPrimary = Color(0xFF0A1638),
    primaryContainer = DarkIndigoContainer,
    onPrimaryContainer = OnDarkIndigoContainer,
    secondary = WarmAmberSecondary,
    onSecondary = Color(0xFF2D1902),
    secondaryContainer = DarkAmberContainer,
    onSecondaryContainer = OnDarkAmberContainer,
    tertiary = MintSageTertiary,
    onTertiary = Color(0xFF072920),
    tertiaryContainer = DarkSageContainer,
    onTertiaryContainer = OnDarkSageContainer,
    background = DarkScholarBg,
    onBackground = DarkOnSurface,
    surface = DarkScholarSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkScholarSurfaceHigh,
    onSurfaceVariant = DarkOnSurfaceMuted,
    surfaceContainerLowest = DarkScholarBg,
    surfaceContainerLow = DarkScholarSurface,
    surfaceContainer = DarkScholarSurfaceHigh,
    surfaceContainerHigh = DarkScholarSurfaceHighest,
    surfaceContainerHighest = Color(0xFF363F57),
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = SoftCoralError,
    onError = Color(0xFF3E0A0A),
    errorContainer = DarkErrorContainer,
    onErrorContainer = OnDarkErrorContainer
)

val RuangKuliahShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Composable
fun RuangKuliahTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val scholarColors = if (darkTheme) {
        ScholarSemanticColors(
            highlightWash = HighlightWashDark,
            verifiedBadge = MintSageTertiary,
            recordingActive = WarmAmberSecondary,
            warningAmber = WarmAmberSecondary
        )
    } else {
        ScholarSemanticColors(
            highlightWash = HighlightWashLight,
            verifiedBadge = SageTertiary,
            recordingActive = TerracottaSecondary,
            warningAmber = TerracottaSecondary
        )
    }

    CompositionLocalProvider(LocalScholarColors provides scholarColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = RuangKuliahTypography,
            shapes = RuangKuliahShapes,
            content = content
        )
    }
}
