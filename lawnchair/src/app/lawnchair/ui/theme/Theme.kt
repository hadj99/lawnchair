/*
 * Copyright 2021, Lawnchair
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package app.lawnchair.ui.theme

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import app.lawnchair.features.SunMoonTheme
import app.lawnchair.preferences.observeAsState
import app.lawnchair.preferences.preferenceManager
import app.lawnchair.preferences2.asState
import app.lawnchair.preferences2.preferenceManager2
import app.lawnchair.theme.PictureTheme
import app.lawnchair.theme.ThemeProvider
import app.lawnchair.theme.toComposeColorScheme
import app.lawnchair.ui.preferences.components.ThemeChoice
import app.lawnchair.wallpaper.WallpaperManagerCompat
import com.android.launcher3.Utilities

@Composable
fun LawnchairTheme(
    darkTheme: Boolean = isSelectedThemeDark,
    content: @Composable () -> Unit,
) {
    val colorScheme = getColorScheme(darkTheme = darkTheme)
    val androidStyleTweaks by preferenceManager2().androidStyleTweaks.asState()
    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
        shapes = if (androidStyleTweaks) ShapesAndroid16 else Shapes,
        motionScheme = MotionScheme.expressive(),
    )
}

@Composable
fun ComponentActivity.EdgeToEdge() {
    val darkTheme = isSelectedThemeDark
    val scrimColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f).toArgb()
    val contentColor = MaterialTheme.colorScheme.onSurface.toArgb()

    LaunchedEffect(darkTheme) {
        val statusBarStyle = SystemBarStyle.auto(
            Color.TRANSPARENT,
            Color.TRANSPARENT,
            detectDarkMode = { darkTheme },
        )

        val navigationBarStyle = if (!darkTheme) {
            SystemBarStyle.light(scrimColor, contentColor)
        } else {
            SystemBarStyle.dark(scrimColor)
        }

        enableEdgeToEdge(
            statusBarStyle = statusBarStyle,
            navigationBarStyle = navigationBarStyle,
        )
    }
}

@Composable
fun getColorScheme(darkTheme: Boolean): ColorScheme {
    if (LocalInspectionMode.current) return getPreviewColorScheme(darkTheme)

    val context = LocalContext.current
    val preferenceManager2 = preferenceManager2()
    val accentColor by preferenceManager2.accentColor.asState()
    val colorStyle by preferenceManager2.colorStyle.asState()
    val pictureTheme by preferenceManager2.pictureTheme.asState()
    val sunMoonEnabled by preferenceManager2.sunMoonAutoThemeEnabled.asState()
    val sunMoonDayTheme by preferenceManager2.sunMoonDayTheme.asState()
    val sunMoonNightTheme by preferenceManager2.sunMoonNightTheme.asState()
    // Sun & Moon (#7): resolve the day/night picture theme against the sun.
    val effectivePictureTheme = remember(
        pictureTheme,
        sunMoonEnabled,
        sunMoonDayTheme,
        sunMoonNightTheme,
    ) {
        SunMoonTheme.resolve(context, pictureTheme, sunMoonEnabled, sunMoonDayTheme, sunMoonNightTheme)
    }

    val colorScheme = remember(accentColor, colorStyle.style, effectivePictureTheme) {
        ThemeProvider.INSTANCE.get(context).colorScheme
    }
    val monetColorScheme = colorScheme.toComposeColorScheme(isDark = darkTheme)

    // A selected picture theme replaces the whole scheme with its own palette;
    // the three picture themes are never blended with each other or with Monet.
    return if (effectivePictureTheme != PictureTheme.NONE) {
        effectivePictureTheme.composeColorScheme(darkTheme = darkTheme)
    } else {
        monetColorScheme
    }
}

private fun getPreviewColorScheme(darkTheme: Boolean) = if (darkTheme) {
    darkColorScheme()
} else {
    expressiveLightColorScheme()
}

val isSelectedThemeDark: Boolean
    @Composable get() {
        if (LocalInspectionMode.current) return isAutoThemeDark

        val themeChoice by preferenceManager().launcherTheme.observeAsState()
        val pictureTheme by preferenceManager2().pictureTheme.asState()
        val sunMoonEnabled by preferenceManager2().sunMoonAutoThemeEnabled.asState()
        val sunMoonDayTheme by preferenceManager2().sunMoonDayTheme.asState()
        val sunMoonNightTheme by preferenceManager2().sunMoonNightTheme.asState()
        val context = LocalContext.current
        val effectivePictureTheme = remember(
            pictureTheme,
            sunMoonEnabled,
            sunMoonDayTheme,
            sunMoonNightTheme,
        ) {
            SunMoonTheme.resolve(
                context,
                pictureTheme,
                sunMoonEnabled,
                sunMoonDayTheme,
                sunMoonNightTheme,
            )
        }
        if (effectivePictureTheme.forceDark) return true
        return when (themeChoice) {
            ThemeChoice.LIGHT -> false
            ThemeChoice.DARK -> true
            else -> isAutoThemeDark
        }
    }

val isAutoThemeDark: Boolean @Composable get() =
    if (LocalInspectionMode.current || Utilities.ATLEAST_P) {
        isSystemInDarkTheme()
    } else {
        wallpaperSupportsDarkTheme
    }

val wallpaperSupportsDarkTheme: Boolean
    @Composable get() {
        val wallpaperManager = WallpaperManagerCompat.INSTANCE.get(LocalContext.current)
        var supportsDarkTheme by remember { mutableStateOf(wallpaperManager.supportsDarkTheme) }

        DisposableEffect(wallpaperManager) {
            val listener = object : WallpaperManagerCompat.OnColorsChangedListener {
                override fun onColorsChanged() {
                    supportsDarkTheme = wallpaperManager.supportsDarkTheme
                }
            }
            wallpaperManager.addOnChangeListener(listener)
            onDispose { wallpaperManager.removeOnChangeListener(listener) }
        }
        return supportsDarkTheme
    }
