/*
 * Copyright 2026, Lawnchair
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

package app.lawnchair.theme

import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.android.launcher3.R
import com.android.systemui.monet.Style

/**
 * Complete home-screen themes inspired by three reference pictures. Each theme is
 * fully separate from the others: picking one replaces the whole color scheme
 * with that picture's palette instead of blending anything together.
 *
 * - [GRAPHITE_MONO]: near-black/white dot-matrix look (monochrome cards, grey
 *   type, one small red accent dot).
 * - [DEERFLOW]: warm-black AIoT dashboard look (cream type on charcoal cards,
 *   orange-red signal accents).
 * - [SLATE_DASHBOARD]: muted dashboard look (slate-blue panels, beige paper
 *   cards, soft off-white text).
 */
enum class PictureTheme(
    val preferenceId: String,
    @StringRes val nameResourceId: Int,
    /** Seed color fed into the Monet/View theming path while this theme is active. */
    val seedColor: Int,
    val monetStyle: Style,
    /** Dark-only picture themes force the dark color scheme. */
    val forceDark: Boolean,
) {
    NONE(
        preferenceId = "none",
        nameResourceId = R.string.picture_theme_none,
        seedColor = 0,
        monetStyle = Style.TONAL_SPOT,
        forceDark = false,
    ),
    GRAPHITE_MONO(
        preferenceId = "graphite_mono",
        nameResourceId = R.string.picture_theme_graphite,
        seedColor = 0xFF8E8E93.toInt(),
        monetStyle = Style.MONOCHROMATIC,
        forceDark = true,
    ),
    DEERFLOW(
        preferenceId = "deerflow",
        nameResourceId = R.string.picture_theme_deerflow,
        seedColor = 0xFFFF5A2A.toInt(),
        monetStyle = Style.EXPRESSIVE,
        forceDark = true,
    ),
    SLATE_DASHBOARD(
        preferenceId = "slate_dashboard",
        nameResourceId = R.string.picture_theme_slate,
        seedColor = 0xFF506384.toInt(),
        monetStyle = Style.TONAL_SPOT,
        forceDark = false,
    ),

    // 16.0.4 homescreen designs: inspired by the reference pictures' layout,
    // sizing and ideas only -- all palettes below are original.
    DOT_GRID(
        preferenceId = "dot_grid",
        nameResourceId = R.string.picture_theme_dotgrid,
        seedColor = 0xFF8EF0C8.toInt(),
        monetStyle = Style.TONAL_SPOT,
        forceDark = true,
    ),
    TERMINAL_DASHBOARD(
        preferenceId = "terminal_dashboard",
        nameResourceId = R.string.picture_theme_terminal,
        seedColor = 0xFFFFB03A.toInt(),
        monetStyle = Style.EXPRESSIVE,
        forceDark = true,
    ),
    MODULAR_BOARD(
        preferenceId = "modular_board",
        nameResourceId = R.string.picture_theme_modular,
        seedColor = 0xFFC99BD9.toInt(),
        monetStyle = Style.TONAL_SPOT,
        forceDark = true,
    ),
    ;

    fun composeColorScheme(darkTheme: Boolean): ColorScheme = when (this) {
        GRAPHITE_MONO -> if (darkTheme) graphiteDarkScheme else graphiteLightScheme
        DEERFLOW -> if (darkTheme) deerflowDarkScheme else deerflowLightScheme
        SLATE_DASHBOARD -> if (darkTheme) slateDarkScheme else slateLightScheme
        DOT_GRID -> dotGridDarkScheme
        TERMINAL_DASHBOARD -> terminalDarkScheme
        MODULAR_BOARD -> modularDarkScheme
        NONE -> if (darkTheme) darkColorScheme() else lightColorScheme()
    }

    companion object {
        fun fromString(value: String?): PictureTheme = entries.firstOrNull { it.preferenceId == value } ?: NONE

        /** Themes shown in the picker (everything except [NONE], which gets its own entry). */
        fun pickerEntries() = listOf(
            NONE,
            GRAPHITE_MONO,
            DEERFLOW,
            SLATE_DASHBOARD,
            DOT_GRID,
            TERMINAL_DASHBOARD,
            MODULAR_BOARD,
        )
    }
}

// ---------------------------------------------------------------------------
// Graphite Mono — monochrome dot-matrix picture: black cards, white card for
// battery, grey type, tiny red status dot. No saturated color anywhere else.
// ---------------------------------------------------------------------------

private val graphiteDarkScheme = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF101012),
    primaryContainer = Color(0xFF2A2A2E),
    onPrimaryContainer = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFF303035),
    secondary = Color(0xFFC9C9CE),
    onSecondary = Color(0xFF17171A),
    secondaryContainer = Color(0xFF333338),
    onSecondaryContainer = Color(0xFFF2F2F4),
    tertiary = Color(0xFFFF453A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF5A1712),
    onTertiaryContainer = Color(0xFFFFD9D4),
    background = Color(0xFF0A0A0C),
    onBackground = Color(0xFFF4F4F6),
    surface = Color(0xFF141417),
    onSurface = Color(0xFFF4F4F6),
    surfaceVariant = Color(0xFF26262B),
    onSurfaceVariant = Color(0xFFB9B9C0),
    outline = Color(0xFF6E6E76),
    outlineVariant = Color(0xFF34343B),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF1F1F24),
    surfaceDim = Color(0xFF0A0A0C),
    surfaceContainerHighest = Color(0xFF2B2B31),
    surfaceContainerHigh = Color(0xFF222228),
    surfaceContainer = Color(0xFF1B1B20),
    surfaceContainerLow = Color(0xFF121216),
    surfaceContainerLowest = Color(0xFF060608),
    surfaceTint = Color(0xFFFFFFFF),
)

private val graphiteLightScheme = lightColorScheme(
    primary = Color(0xFF1A1A1E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD9D9DE),
    onPrimaryContainer = Color(0xFF101012),
    inversePrimary = Color(0xFFC9C9CE),
    secondary = Color(0xFF55555C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3E3E8),
    onSecondaryContainer = Color(0xFF17171A),
    tertiary = Color(0xFFFF453A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD9D4),
    onTertiaryContainer = Color(0xFF5A1712),
    background = Color(0xFFF2F2F4),
    onBackground = Color(0xFF141417),
    surface = Color(0xFFF2F2F4),
    onSurface = Color(0xFF141417),
    surfaceVariant = Color(0xFFE3E3E8),
    onSurfaceVariant = Color(0xFF55555C),
    outline = Color(0xFF8E8E96),
    outlineVariant = Color(0xFFC6C6CC),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFAFAFC),
    surfaceDim = Color(0xFFD9D9DE),
    surfaceContainerHighest = Color(0xFFE3E3E8),
    surfaceContainerHigh = Color(0xFFECECF0),
    surfaceContainer = Color(0xFFF2F2F4),
    surfaceContainerLow = Color(0xFFFAFAFC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceTint = Color(0xFF1A1A1E),
)

// ---------------------------------------------------------------------------
// DeerFlow — warm AIoT dashboard picture: charcoal cards on a warm dark
// backdrop, cream dotted type, orange-red accents, peach/cream highlights.
// ---------------------------------------------------------------------------

private val deerflowDarkScheme = darkColorScheme(
    primary = Color(0xFFFF6A38),
    onPrimary = Color(0xFF2A0E02),
    primaryContainer = Color(0xFF7A2E12),
    onPrimaryContainer = Color(0xFFFFE3D3),
    inversePrimary = Color(0xFFCF4E1E),
    secondary = Color(0xFFF0C59A),
    onSecondary = Color(0xFF281608),
    secondaryContainer = Color(0xFF54402A),
    onSecondaryContainer = Color(0xFFFFEEDD),
    tertiary = Color(0xFFFFD9C4),
    onTertiary = Color(0xFF3A1A0C),
    tertiaryContainer = Color(0xFF5C4632),
    onTertiaryContainer = Color(0xFFFFEEDD),
    background = Color(0xFF100F0E),
    onBackground = Color(0xFFF3E9DF),
    surface = Color(0xFF1A1917),
    onSurface = Color(0xFFF3E9DF),
    surfaceVariant = Color(0xFF2C2824),
    onSurfaceVariant = Color(0xFFC9BBA9),
    outline = Color(0xFF7A6F60),
    outlineVariant = Color(0xFF3A352F),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2A2723),
    surfaceDim = Color(0xFF100F0E),
    surfaceContainerHighest = Color(0xFF332E29),
    surfaceContainerHigh = Color(0xFF282420),
    surfaceContainer = Color(0xFF201D1A),
    surfaceContainerLow = Color(0xFF171512),
    surfaceContainerLowest = Color(0xFF0C0B0A),
    surfaceTint = Color(0xFFFF6A38),
)

private val deerflowLightScheme = lightColorScheme(
    primary = Color(0xFFD64E14),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBC8),
    onPrimaryContainer = Color(0xFF3A1503),
    inversePrimary = Color(0xFFFFB08A),
    secondary = Color(0xFF8A6A45),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF5E4CC),
    onSecondaryContainer = Color(0xFF33200F),
    tertiary = Color(0xFF9A5A30),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF5DBC0),
    onTertiaryContainer = Color(0xFF38200E),
    background = Color(0xFFFBEEE3),
    onBackground = Color(0xFF241A14),
    surface = Color(0xFFFBEEE3),
    onSurface = Color(0xFF241A14),
    surfaceVariant = Color(0xFFF0DFCE),
    onSurfaceVariant = Color(0xFF65564A),
    outline = Color(0xFF97826E),
    outlineVariant = Color(0xFFDAC8B4),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFF7F0),
    surfaceDim = Color(0xFFE8D5BF),
    surfaceContainerHighest = Color(0xFFF0DFCE),
    surfaceContainerHigh = Color(0xFFF5E9DA),
    surfaceContainer = Color(0xFFFBEEE3),
    surfaceContainerLow = Color(0xFFFFF7F0),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceTint = Color(0xFFD64E14),
)

// ---------------------------------------------------------------------------
// Slate Dashboard — muted slate-blue dashboard picture: near-black blue-grey
// panels, slate-blue feature cards (#506384), warm beige strips (#E8E2D4).
// ---------------------------------------------------------------------------

private val slateDarkScheme = darkColorScheme(
    primary = Color(0xFF9DB4D8),
    onPrimary = Color(0xFF14213B),
    primaryContainer = Color(0xFF3E5578),
    onPrimaryContainer = Color(0xFFE3ECFA),
    inversePrimary = Color(0xFF506384),
    secondary = Color(0xFFD8CFC0),
    onSecondary = Color(0xFF2A2519),
    secondaryContainer = Color(0xFF4A4436),
    onSecondaryContainer = Color(0xFFF1EAD9),
    tertiary = Color(0xFF506384),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF2E3D57),
    onTertiaryContainer = Color(0xFFCFDEF5),
    background = Color(0xFF14161A),
    onBackground = Color(0xFFEDEAE2),
    surface = Color(0xFF1C1F24),
    onSurface = Color(0xFFEDEAE2),
    surfaceVariant = Color(0xFF2A2F36),
    onSurfaceVariant = Color(0xFFB8BCC2),
    outline = Color(0xFF79808C),
    outlineVariant = Color(0xFF363C44),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF262B32),
    surfaceDim = Color(0xFF14161A),
    surfaceContainerHighest = Color(0xFF2E343C),
    surfaceContainerHigh = Color(0xFF252A31),
    surfaceContainer = Color(0xFF1E2228),
    surfaceContainerLow = Color(0xFF181B20),
    surfaceContainerLowest = Color(0xFF0E1013),
    surfaceTint = Color(0xFF9DB4D8),
)

private val slateLightScheme = lightColorScheme(
    primary = Color(0xFF506384),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC9D4E6),
    onPrimaryContainer = Color(0xFF1C2A44),
    inversePrimary = Color(0xFF9DB4D8),
    secondary = Color(0xFF8A7F68),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8E2D4),
    onSecondaryContainer = Color(0xFF332C1E),
    tertiary = Color(0xFF3A485D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC4CDDC),
    onTertiaryContainer = Color(0xFF1F2A3D),
    background = Color(0xFFECE7DC),
    onBackground = Color(0xFF1F2329),
    surface = Color(0xFFF4F0E6),
    onSurface = Color(0xFF1F2329),
    surfaceVariant = Color(0xFFDCD5C6),
    onSurfaceVariant = Color(0xFF55524A),
    outline = Color(0xFF8B877B),
    outlineVariant = Color(0xFFC6C0B0),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFAF6EC),
    surfaceDim = Color(0xFFD8D2C2),
    surfaceContainerHighest = Color(0xFFE7E0CF),
    surfaceContainerHigh = Color(0xFFEEE8DA),
    surfaceContainer = Color(0xFFF5F1E8),
    surfaceContainerLow = Color(0xFFFAF6EC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceTint = Color(0xFF506384),
)

// ---------------------------------------------------------------------------
// Dot Grid design (16.0.4) -- layout inspired by the dot-matrix homescreen
// picture (big clock, stacked cards, pill dock) with an original palette:
// deep plum ink, mint accent, warm-white type, soft coral status dot.
// ---------------------------------------------------------------------------

private val dotGridDarkScheme = darkColorScheme(
    primary = Color(0xFF8EF0C8),
    onPrimary = Color(0xFF0B2E22),
    primaryContainer = Color(0xFF1E4A3A),
    onPrimaryContainer = Color(0xFFC8FFE9),
    inversePrimary = Color(0xFF0E7A5F),
    secondary = Color(0xFFB9AEE0),
    onSecondary = Color(0xFF241B33),
    secondaryContainer = Color(0xFF3A2F56),
    onSecondaryContainer = Color(0xFFE9E4FF),
    tertiary = Color(0xFFFF6B6B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF6E2A33),
    onTertiaryContainer = Color(0xFFFFDCDC),
    background = Color(0xFF151019),
    onBackground = Color(0xFFF4F0FA),
    surface = Color(0xFF1D1626),
    onSurface = Color(0xFFF4F0FA),
    surfaceVariant = Color(0xFF2C2338),
    onSurfaceVariant = Color(0xFFAFA3C8),
    outline = Color(0xFF7A6E96),
    outlineVariant = Color(0xFF3A3049),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2A2140),
    surfaceDim = Color(0xFF151019),
    surfaceContainerHighest = Color(0xFF332845),
    surfaceContainerHigh = Color(0xFF291F38),
    surfaceContainer = Color(0xFF20182E),
    surfaceContainerLow = Color(0xFF1A1424),
    surfaceContainerLowest = Color(0xFF0E0A13),
    surfaceTint = Color(0xFF8EF0C8),
)

// ---------------------------------------------------------------------------
// Terminal Dashboard design (16.0.4) -- layout inspired by the numbered
// dashboard-grid picture (status cards, rings, tiny labels) with an original
// palette: deep green-black terminal, amber signals, sage secondary type.
// ---------------------------------------------------------------------------

private val terminalDarkScheme = darkColorScheme(
    primary = Color(0xFFFFB03A),
    onPrimary = Color(0xFF33200A),
    primaryContainer = Color(0xFF6E4A17),
    onPrimaryContainer = Color(0xFFFFECD2),
    inversePrimary = Color(0xFFC97E1B),
    secondary = Color(0xFFA8C3A0),
    onSecondary = Color(0xFF16240F),
    secondaryContainer = Color(0xFF2E4429),
    onSecondaryContainer = Color(0xFFDFF2D9),
    tertiary = Color(0xFF6EE7A0),
    onTertiary = Color(0xFF0B2E1C),
    tertiaryContainer = Color(0xFF1E4A33),
    onTertiaryContainer = Color(0xFFCFFFE3),
    background = Color(0xFF0B120E),
    onBackground = Color(0xFFEDF7EE),
    surface = Color(0xFF101B14),
    onSurface = Color(0xFFEDF7EE),
    surfaceVariant = Color(0xFF1E2E23),
    onSurfaceVariant = Color(0xFF93B096),
    outline = Color(0xFF67806A),
    outlineVariant = Color(0xFF2A3B2E),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF1A2B1E),
    surfaceDim = Color(0xFF0B120E),
    surfaceContainerHighest = Color(0xFF24382A),
    surfaceContainerHigh = Color(0xFF1B2A20),
    surfaceContainer = Color(0xFF15211A),
    surfaceContainerLow = Color(0xFF0F1811),
    surfaceContainerLowest = Color(0xFF060A07),
    surfaceTint = Color(0xFFFFB03A),
)

// ---------------------------------------------------------------------------
// Modular Board design (16.0.4) -- layout inspired by the modular dashboard
// picture (mixed-size tiles, big numerals, feature panel, beige strip) with
// an original palette: plum board, violet feature panel, sand accents.
// ---------------------------------------------------------------------------

private val modularDarkScheme = darkColorScheme(
    primary = Color(0xFFD9C29B),
    onPrimary = Color(0xFF2E2412),
    primaryContainer = Color(0xFF5C4B2C),
    onPrimaryContainer = Color(0xFFFFF1D9),
    inversePrimary = Color(0xFFA98A5C),
    secondary = Color(0xFFC99BD9),
    onSecondary = Color(0xFF2A1733),
    secondaryContainer = Color(0xFF503A63),
    onSecondaryContainer = Color(0xFFF3E4FF),
    tertiary = Color(0xFF8EF0C8),
    onTertiary = Color(0xFF0B2E22),
    tertiaryContainer = Color(0xFF1E4A3A),
    onTertiaryContainer = Color(0xFFC8FFE9),
    background = Color(0xFF171218),
    onBackground = Color(0xFFF7EEF5),
    surface = Color(0xFF221826),
    onSurface = Color(0xFFF7EEF5),
    surfaceVariant = Color(0xFF332238),
    onSurfaceVariant = Color(0xFFBE9FB8),
    outline = Color(0xFF8A718C),
    outlineVariant = Color(0xFF42304A),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2E2036),
    surfaceDim = Color(0xFF171218),
    surfaceContainerHighest = Color(0xFF3B2949),
    surfaceContainerHigh = Color(0xFF302036),
    surfaceContainer = Color(0xFF271A2E),
    surfaceContainerLow = Color(0xFF1E1424),
    surfaceContainerLowest = Color(0xFF100B14),
    surfaceTint = Color(0xFFD9C29B),
)
