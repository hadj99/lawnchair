package app.lawnchair.ui.preferences.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import app.lawnchair.preferences.PreferenceAdapter
import app.lawnchair.preferences.getAdapter
import app.lawnchair.preferences.preferenceManager
import app.lawnchair.theme.PictureTheme
import app.lawnchair.ui.preferences.components.controls.ListPreference
import app.lawnchair.ui.preferences.components.controls.ListPreferenceEntry
import com.android.launcher3.R
import com.android.launcher3.Utilities

object ThemeChoice {
    const val LIGHT = "light"
    const val DARK = "dark"
    const val SYSTEM = "system"
}

val themeEntries = sequenceOf(
    ListPreferenceEntry(ThemeChoice.LIGHT) { stringResource(id = R.string.theme_light) },
    ListPreferenceEntry(ThemeChoice.DARK) { stringResource(id = R.string.theme_dark) },
    ListPreferenceEntry(ThemeChoice.SYSTEM) {
        stringResource(id = if (Utilities.ATLEAST_P) R.string.theme_system_default else R.string.theme_follow_wallpaper)
    },
)
    .filter {
        when (it.value) {
            ThemeChoice.SYSTEM -> Utilities.ATLEAST_O_MR1
            else -> true
        }
    }.toList()

@Composable
fun ThemePreference() {
    ListPreference(
        adapter = preferenceManager().launcherTheme.getAdapter(),
        entries = themeEntries,
        label = stringResource(id = R.string.theme_label),
    )
}

/**
 * Picker for the three separate picture-inspired themes. The selected theme
 * replaces the whole color scheme; themes are never mixed together.
 */
@Composable
fun PictureThemePreference(adapter: PreferenceAdapter<PictureTheme>) {
    val entries = remember {
        PictureTheme.pickerEntries().map { theme ->
            ListPreferenceEntry(
                value = theme,
                label = { stringResource(id = theme.nameResourceId) },
            )
        }
    }
    ListPreference(
        adapter = adapter,
        entries = entries,
        label = stringResource(id = R.string.picture_theme_label),
    )
}
