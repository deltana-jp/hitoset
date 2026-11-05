package jp.aebash.workout

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable fun HitoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = lightColorScheme(
        primary = Color(0xFF365E35), onPrimary = Color.White,
        primaryContainer = Color(0xFFD6EE80), onPrimaryContainer = Color(0xFF172B18),
        background = Color(0xFFF7F8F2), surface = Color(0xFFF7F8F2),
        surfaceVariant = Color(0xFFE9EDE1), onSurface = Color(0xFF182B28)
    ), content = content)
}
