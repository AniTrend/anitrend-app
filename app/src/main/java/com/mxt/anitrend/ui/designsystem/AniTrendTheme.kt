package com.mxt.anitrend.ui.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Paired artwork-overlay tokens remain legible independently of the image and app mode. */
internal object ArtworkColors {
    val foreground = Color.White
    val scrim = Color(0xCC000000)
}

private val lightColors = lightColorScheme(
    primary = Color(0xFF0A5CAA),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF001B3E),
    inversePrimary = Color(0xFFAAC7FF),
    secondary = Color(0xFF555F71),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD9E3F8),
    onSecondaryContainer = Color(0xFF121C2B),
    tertiary = Color(0xFF835345),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDBCE),
    onTertiaryContainer = Color(0xFF331107),
    background = Color(0xFFF9F8FC),
    onBackground = Color(0xFF1B1B1F),
    surface = Color(0xFFF9F8FC),
    onSurface = Color(0xFF1B1B1F),
    surfaceVariant = Color(0xFFE4E1E6),
    onSurfaceVariant = Color(0xFF49454F),
    surfaceTint = Color(0xFF0A5CAA),
    inverseSurface = Color(0xFF313033),
    inverseOnSurface = Color(0xFFF4EFF4),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF79747E),
    outlineVariant = Color(0xFFCAC4D0),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFF9F8FC),
    surfaceDim = Color(0xFFD9D8DD),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F2F6),
    surfaceContainer = Color(0xFFEDECF1),
    surfaceContainerHigh = Color(0xFFE8E6EB),
    surfaceContainerHighest = Color(0xFFE2E1E6),
)

private val darkColors = darkColorScheme(
    primary = Color(0xFFAAC7FF),
    onPrimary = Color(0xFF002F65),
    primaryContainer = Color(0xFF00458E),
    onPrimaryContainer = Color(0xFFD6E4FF),
    inversePrimary = Color(0xFF0A5CAA),
    secondary = Color(0xFFBDC7DC),
    onSecondary = Color(0xFF273141),
    secondaryContainer = Color(0xFF3D4758),
    onSecondaryContainer = Color(0xFFD9E3F8),
    tertiary = Color(0xFFF4B9A7),
    onTertiary = Color(0xFF4E281C),
    tertiaryContainer = Color(0xFF673C2F),
    onTertiaryContainer = Color(0xFFFFDBCE),
    background = Color(0xFF131318),
    onBackground = Color(0xFFE4E1E6),
    surface = Color(0xFF131318),
    onSurface = Color(0xFFE4E1E6),
    surfaceVariant = Color(0xFF49454F),
    onSurfaceVariant = Color(0xFFCAC4D0),
    surfaceTint = Color(0xFFAAC7FF),
    inverseSurface = Color(0xFFE4E1E6),
    inverseOnSurface = Color(0xFF313033),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF938F99),
    outlineVariant = Color(0xFF49454F),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF39393E),
    surfaceDim = Color(0xFF131318),
    surfaceContainerLowest = Color(0xFF0E0E13),
    surfaceContainerLow = Color(0xFF1B1B1F),
    surfaceContainer = Color(0xFF1F1F23),
    surfaceContainerHigh = Color(0xFF2A2A2F),
    surfaceContainerHighest = Color(0xFF353539),
)

private val blackColors = darkColors.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceBright = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color.Black,
    surfaceContainer = Color.Black,
    surfaceContainerHigh = Color.Black,
    surfaceContainerHighest = Color.Black,
)

private val aniTrendTypography = Typography()
private val aniTrendShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Native Compose tokens. XML equivalents are retained only for the native host shell. */
@Composable
internal fun AniTrendTheme(theme: String = "light", content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = when (theme) {
            "dark" -> darkColors
            "black" -> blackColors
            else -> lightColors
        },
        typography = aniTrendTypography,
        shapes = aniTrendShapes,
        content = content,
    )
}
