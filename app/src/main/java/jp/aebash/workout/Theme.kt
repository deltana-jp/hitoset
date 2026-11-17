package jp.aebash.workout

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF365E35), onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EE80), onPrimaryContainer = Color(0xFF172B18),
    background = Color(0xFFF7F8F2), surface = Color(0xFFF7F8F2),
    surfaceVariant = Color(0xFFE9EDE1), onSurface = Color(0xFF182B28)
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFFABD09F), onPrimary = Color(0xFF173812),
    primaryContainer = Color(0xFF2E5027), onPrimaryContainer = Color(0xFFD6EE80),
    secondary = Color(0xFFBBCBB2), onSecondary = Color(0xFF273422),
    secondaryContainer = Color(0xFF3D4B37), onSecondaryContainer = Color(0xFFD7E8CD),
    tertiary = Color(0xFFA0CFCA), onTertiary = Color(0xFF003734),
    tertiaryContainer = Color(0xFF1F4E4A), onTertiaryContainer = Color(0xFFBCECE6),
    background = Color(0xFF11150F), onBackground = Color(0xFFE1E4D9),
    surface = Color(0xFF11150F), onSurface = Color(0xFFE1E4D9),
    surfaceVariant = Color(0xFF42493D), onSurfaceVariant = Color(0xFFC2C9B9),
    outline = Color(0xFF8C9485), outlineVariant = Color(0xFF42493D),
    surfaceDim = Color(0xFF11150F), surfaceBright = Color(0xFF373B33),
    surfaceContainerLowest = Color(0xFF0C100A), surfaceContainerLow = Color(0xFF191D16),
    surfaceContainer = Color(0xFF1D211A), surfaceContainerHigh = Color(0xFF272C24),
    surfaceContainerHighest = Color(0xFF32362E)
)

@Composable fun HitoTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
}
