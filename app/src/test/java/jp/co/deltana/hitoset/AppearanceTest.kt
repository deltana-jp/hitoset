package jp.co.deltana.hitoset

import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import android.util.TypedValue
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import jp.co.deltana.hitoset.ui.WorkoutTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ja")
class AppearanceTest {
    @get:Rule val compose = createComposeRule()

    @Test
    @Config(qualifiers = "ja-night")
    fun followsSystemNightMode() {
        lateinit var colors: ColorScheme
        compose.setContent {
            WorkoutTheme {
                colors = MaterialTheme.colorScheme
                Text("夜")
            }
        }
        compose.runOnIdle {
            assertEquals(Color(0xFF101418), colors.surface)
            assertTrue(
                ColorUtils.calculateContrast(colors.onSurface.toArgb(), colors.surface.toArgb()) >=
                    4.5
            )
            assertTrue(
                ColorUtils.calculateContrast(colors.onPrimary.toArgb(), colors.primary.toArgb()) >=
                    4.5
            )
            assertTrue(
                ColorUtils.calculateContrast(
                    colors.onSurfaceVariant.toArgb(),
                    colors.surfaceContainerHighest.toArgb()
                ) >= 4.5
            )
        }
    }

    @Test fun switchingThemeUpdatesSurfaceAndTextTogether() {
        val dark = mutableStateOf(false)
        lateinit var colors: ColorScheme
        compose.setContent {
            WorkoutTheme(darkTheme = dark.value) {
                colors = MaterialTheme.colorScheme
                Text("テーマ")
            }
        }
        compose.runOnIdle {
            assertEquals(Color(0xFFF7F9FF), colors.surface)
            dark.value = true
        }
        compose.runOnIdle {
            assertEquals(Color(0xFF101418), colors.surface)
            dark.value = false
        }
        compose.runOnIdle { assertEquals(Color(0xFFF7F9FF), colors.surface) }
    }

    // The snackbar draws on the inverse colors: its undo is the other mode's sky blue, readable on its surface.
    @Test fun snackbarUndoIsSkyBlueAndReadableInBothModes() {
        val dark = mutableStateOf(false)
        lateinit var colors: ColorScheme
        compose.setContent {
            WorkoutTheme(darkTheme = dark.value) {
                colors = MaterialTheme.colorScheme
                Text("通知")
            }
        }
        fun check(otherPrimary: Color) {
            assertEquals(otherPrimary, colors.inversePrimary)
            assertTrue(
                ColorUtils.calculateContrast(
                    colors.inversePrimary.toArgb(),
                    colors.inverseSurface.toArgb()
                ) >= 4.5
            )
            assertTrue(
                ColorUtils.calculateContrast(
                    colors.inverseOnSurface.toArgb(),
                    colors.inverseSurface.toArgb()
                ) >= 4.5
            )
        }
        compose.runOnIdle {
            check(Color(0xFF9CCBFB))
            dark.value = true
        }
        compose.runOnIdle { check(Color(0xFF1F6293)) }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class LauncherIconTest {
    @Test fun launcherResolvesToAdaptiveIconWithBothLayers() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(R.mipmap.ic_launcher, context.applicationInfo.icon)
        // Robolectric's package-manager shadow returns a generic default icon unless one is registered.
        // Inflate the resource actually declared in the manifest with the Android drawable inflater.
        val icon = context.getDrawable(context.applicationInfo.icon)
        assertTrue(icon is AdaptiveIconDrawable)
        icon as AdaptiveIconDrawable
        assertNotNull(icon.background)
        assertNotNull(icon.foreground)
        if (Build.VERSION.SDK_INT >= 33) assertNotNull(icon.monochrome)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlatformThemeTest {
    private fun nativeThemeIsLight(night: Boolean): Boolean {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val configuration = Configuration(base.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                (if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        }
        val context = base.createConfigurationContext(configuration)
        context.setTheme(R.style.AppTheme)
        val value = TypedValue()
        assertTrue(context.theme.resolveAttribute(android.R.attr.isLightTheme, value, true))
        return value.data != 0
    }

    @Test fun platformThemeIsLightInDayMode() {
        assertTrue(nativeThemeIsLight(false))
    }

    @Test fun platformThemeIsDarkInNightMode() {
        assertFalse(nativeThemeIsLight(true))
    }
}
