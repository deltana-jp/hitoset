package jp.co.deltana.hitoset.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Sky blue in both modes. The roles the app's components draw with are set, so no default purple shows through,
// e.g. on the snackbar's undo (inverse colors). Error keeps Material's red, to stand apart from ordinary actions.
private val LightColors = lightColorScheme(
    primary = Color(0xFF1F6293), onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE5FF), onPrimaryContainer = Color(0xFF001D33),
    secondary = Color(0xFF52606F), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E4F7), onSecondaryContainer = Color(0xFF0F1D2A),
    tertiary = Color(0xFF00677F), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFB7EAFF), onTertiaryContainer = Color(0xFF001F28),
    background = Color(0xFFF7F9FF), onBackground = Color(0xFF181C20),
    surface = Color(0xFFF7F9FF), onSurface = Color(0xFF181C20),
    surfaceVariant = Color(0xFFDEE3EB), onSurfaceVariant = Color(0xFF42474E),
    outline = Color(0xFF72777F), outlineVariant = Color(0xFFC2C7CF),
    surfaceDim = Color(0xFFD7DAE0), surfaceBright = Color(0xFFF7F9FF),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF1F4FA),
    surfaceContainer = Color(0xFFEAF0F8), surfaceContainerHigh = Color(0xFFE5EAF2),
    surfaceContainerHighest = Color(0xFFE0E9F4),
    inverseSurface = Color(0xFF2D3135), inverseOnSurface = Color(0xFFEEF1F7),
    inversePrimary = Color(0xFF9CCBFB), surfaceTint = Color(0xFF1F6293)
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFF9CCBFB), onPrimary = Color(0xFF003354),
    primaryContainer = Color(0xFF004A77), onPrimaryContainer = Color(0xFFCFE5FF),
    secondary = Color(0xFFB9C8DA), onSecondary = Color(0xFF243240),
    secondaryContainer = Color(0xFF3A4857), onSecondaryContainer = Color(0xFFD5E4F7),
    tertiary = Color(0xFF7FD0EE), onTertiary = Color(0xFF003544),
    tertiaryContainer = Color(0xFF004E60), onTertiaryContainer = Color(0xFFB7EAFF),
    background = Color(0xFF101418), onBackground = Color(0xFFE0E2E8),
    surface = Color(0xFF101418), onSurface = Color(0xFFE0E2E8),
    surfaceVariant = Color(0xFF42474E), onSurfaceVariant = Color(0xFFC2C7CF),
    outline = Color(0xFF8C9199), outlineVariant = Color(0xFF42474E),
    surfaceDim = Color(0xFF101418), surfaceBright = Color(0xFF36393E),
    surfaceContainerLowest = Color(0xFF0B0E12), surfaceContainerLow = Color(0xFF181C20),
    surfaceContainer = Color(0xFF1C2024), surfaceContainerHigh = Color(0xFF262A2F),
    surfaceContainerHighest = Color(0xFF31353A),
    inverseSurface = Color(0xFFE0E2E8), inverseOnSurface = Color(0xFF2D3135),
    inversePrimary = Color(0xFF1F6293), surfaceTint = Color(0xFF9CCBFB)
)

@Composable
fun WorkoutTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
}
