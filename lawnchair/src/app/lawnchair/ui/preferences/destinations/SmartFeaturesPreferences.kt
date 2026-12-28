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

package app.lawnchair.ui.preferences.destinations

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lawnchair.LawnchairApp
import app.lawnchair.features.AppPairsManager
import app.lawnchair.features.ClipboardHistory
import app.lawnchair.features.ContextualProfiles
import app.lawnchair.features.FocusModeManager
import app.lawnchair.features.LivingFoldersManager
import app.lawnchair.features.SmartDecksManager
import app.lawnchair.features.UsageCore
import app.lawnchair.features.WallpaperRotationManager
import app.lawnchair.features.WidgetStacksManager
import app.lawnchair.preferences.getAdapter
import app.lawnchair.preferences2.preferenceManager2
import app.lawnchair.theme.PictureTheme
import app.lawnchair.ui.preferences.LocalIsExpandedScreen
import app.lawnchair.ui.preferences.LocalPreferenceInteractor
import app.lawnchair.ui.preferences.components.GestureHandlerPreference
import app.lawnchair.ui.preferences.components.controls.ClickablePreference
import app.lawnchair.ui.preferences.components.controls.ListPreference
import app.lawnchair.ui.preferences.components.controls.ListPreferenceEntry
import app.lawnchair.ui.preferences.components.controls.SliderPreference
import app.lawnchair.ui.preferences.components.controls.SwitchPreference
import app.lawnchair.ui.preferences.components.controls.TextPreference
import app.lawnchair.ui.preferences.components.layout.PreferenceGroup
import app.lawnchair.ui.preferences.components.layout.PreferenceLayout
import com.android.launcher3.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings for the Smart Features wave: contextual profiles, stacks, decks,
 * native smartspace, predictions, app pairs, sun/moon themes, action/clipboard
 * search, Gesture Lab, icon mixing, locked/living folders, wallpaper rotation,
 * focus, one-handed mode and usage badges.
 */
@Composable
fun SmartFeaturesPreferences(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs2 = preferenceManager2()
    val iconPacks by LocalPreferenceInteractor.current.iconPacks.collectAsStateWithLifecycle()

    val contextualProfilesEnabled = prefs2.contextualProfilesEnabled.getAdapter()
    val contextualProfileMode = prefs2.contextualProfileMode.getAdapter()
    val profileMorningPage = prefs2.profileMorningPage.getAdapter()
    val profileWorkPage = prefs2.profileWorkPage.getAdapter()
    val profileNightPage = prefs2.profileNightPage.getAdapter()
    val profileWeekendPage = prefs2.profileWeekendPage.getAdapter()

    val widgetStacksEnabled = prefs2.widgetStacksEnabled.getAdapter()
    val widgetStackAutoRotate = prefs2.widgetStackAutoRotate.getAdapter()

    val smartDeckSortMode = prefs2.smartDeckSortMode.getAdapter()
    val smartDecksWeeklyRefresh = prefs2.smartDecksWeeklyRefresh.getAdapter()
    val smartDecksShowNewFolder = prefs2.smartDecksShowNewFolder.getAdapter()

    val smartspaceNativeWeather = prefs2.smartspaceNativeWeather.getAdapter()
    val smartspaceNativeCalendar = prefs2.smartspaceNativeCalendar.getAdapter()
    val smartspaceNativeBattery = prefs2.smartspaceNativeBattery.getAdapter()

    val predictedAppsRowEnabled = prefs2.predictedAppsRowEnabled.getAdapter()
    val predictedAppsRowCount = prefs2.predictedAppsRowCount.getAdapter()
    val predictedAppsRowContextual = prefs2.predictedAppsRowContextual.getAdapter()

    val dockAppPairsEnabled = prefs2.dockAppPairsEnabled.getAdapter()
    val sunMoonAutoThemeEnabled = prefs2.sunMoonAutoThemeEnabled.getAdapter()
    val sunMoonDayTheme = prefs2.sunMoonDayTheme.getAdapter()
    val sunMoonNightTheme = prefs2.sunMoonNightTheme.getAdapter()

    val actionSearchEnabled = prefs2.actionSearchEnabled.getAdapter()
    val clipboardSearchEnabled = prefs2.clipboardSearchEnabled.getAdapter()

    val shakeGestureEnabled = prefs2.shakeGestureEnabled.getAdapter()
    val shakeGestureHandler = prefs2.shakeGestureHandler.getAdapter()
    val edgeGesturesEnabled = prefs2.edgeGesturesEnabled.getAdapter()
    val edgeLeftGestureHandler = prefs2.edgeLeftGestureHandler.getAdapter()
    val edgeRightGestureHandler = prefs2.edgeRightGestureHandler.getAdapter()

    val iconMixerEnabled = prefs2.iconMixerEnabled.getAdapter()
    val iconMixerDefaultPack = prefs2.iconMixerDefaultPack.getAdapter()
    val iconMixerTintEnabled = prefs2.iconMixerTintEnabled.getAdapter()
    val iconMixerTintColor = prefs2.iconMixerTintColor.getAdapter()

    val lockedFoldersEnabled = prefs2.lockedFoldersEnabled.getAdapter()
    val livingFoldersEnabled = prefs2.livingFoldersEnabled.getAdapter()

    val dailyWallpaperEnabled = prefs2.dailyWallpaperEnabled.getAdapter()
    val dailyWallpaperIntervalHours = prefs2.dailyWallpaperIntervalHours.getAdapter()
    val dailyWallpaperAutoBlur = prefs2.dailyWallpaperAutoBlur.getAdapter()
    val dailyWallpaperPerProfile = prefs2.dailyWallpaperPerProfile.getAdapter()

    val focusModeEnabled = prefs2.focusModeEnabled.getAdapter()
    val focusDistractorPackages = prefs2.focusDistractorPackages.getAdapter()
    val focusDailyBudgetMinutes = prefs2.focusDailyBudgetMinutes.getAdapter()
    val focusHideDistractors = prefs2.focusHideDistractors.getAdapter()

    val oneHandedEnabled = prefs2.oneHandedEnabled.getAdapter()
    val oneHandedScale = prefs2.oneHandedScale.getAdapter()
    val oneHandedSide = prefs2.oneHandedSide.getAdapter()

    val usageBadgesEnabled = prefs2.usageBadgesEnabled.getAdapter()
    val usageBadgesWeeklyDigest = prefs2.usageBadgesWeeklyDigest.getAdapter()

    val focusSummary = FocusModeManager.summary(context)
    val focusSummaryText = if (focusSummary.total == 0) {
        stringResource(id = R.string.focus_summary_none)
    } else {
        stringResource(
            id = R.string.focus_summary_format,
            focusSummary.overBudget,
            focusSummary.total,
            focusSummary.worstPackage ?: "-",
            UsageCore.formatMinutes(focusSummary.worstMinutes),
        )
    }

    val tintPresets = listOf(
        0,
        0xFFFF453A.toInt(),
        0xFFFF6A38.toInt(),
        0xFF8E8E93.toInt(),
        0xFF506384.toInt(),
        0xFF34C759.toInt(),
        0xFF0A84FF.toInt(),
        0xFFFFD60A.toInt(),
    )

    PreferenceLayout(
        label = stringResource(id = R.string.smart_features_label),
        backArrowVisible = !LocalIsExpandedScreen.current,
        modifier = modifier,
    ) {
        PreferenceGroup(
            heading = stringResource(id = R.string.contextual_profiles),
            description = stringResource(id = R.string.contextual_profiles_description),
        ) {
            SwitchPreference(
                adapter = contextualProfilesEnabled,
                label = stringResource(id = R.string.contextual_profiles),
                description = stringResource(id = R.string.contextual_profiles_description),
            )
            ListPreference(
                adapter = contextualProfileMode,
                entries = listOf(
                    ListPreferenceEntry("auto") { stringResource(id = R.string.profile_mode_auto) },
                    ListPreferenceEntry("morning") { stringResource(id = R.string.profile_morning) },
                    ListPreferenceEntry("work") { stringResource(id = R.string.profile_work) },
                    ListPreferenceEntry("night") { stringResource(id = R.string.profile_night) },
                    ListPreferenceEntry("weekend") { stringResource(id = R.string.profile_weekend) },
                ),
                label = stringResource(id = R.string.profile_mode_label),
                enabled = contextualProfilesEnabled.state.value,
            )
            SliderPreference(
                label = stringResource(id = R.string.profile_morning_page),
                adapter = profileMorningPage,
                step = 1,
                valueRange = 0..9,
                enabled = contextualProfilesEnabled.state.value,
            )
            SliderPreference(
                label = stringResource(id = R.string.profile_work_page),
                adapter = profileWorkPage,
                step = 1,
                valueRange = 0..9,
                enabled = contextualProfilesEnabled.state.value,
            )
            SliderPreference(
                label = stringResource(id = R.string.profile_night_page),
                adapter = profileNightPage,
                step = 1,
                valueRange = 0..9,
                enabled = contextualProfilesEnabled.state.value,
            )
            SliderPreference(
                label = stringResource(id = R.string.profile_weekend_page),
                adapter = profileWeekendPage,
                step = 1,
                valueRange = 0..9,
                enabled = contextualProfilesEnabled.state.value,
            )
            if (contextualProfilesEnabled.state.value) {
                ClickablePreference(
                    label = stringResource(id = R.string.apply_profile_now),
                    subtitle = stringResource(id = ContextualProfiles.resolve(context).labelRes),
                ) {
                    LawnchairApp.launcher?.let { launcher ->
                        ContextualProfiles.apply(context, launcher)
                    }
                }
            }
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.widget_stacks),
            description = stringResource(id = R.string.widget_stacks_description),
        ) {
            SwitchPreference(
                adapter = widgetStacksEnabled,
                label = stringResource(id = R.string.widget_stacks),
                description = stringResource(id = R.string.widget_stacks_description),
            )
            SwitchPreference(
                adapter = widgetStackAutoRotate,
                label = stringResource(id = R.string.widget_stack_auto_rotate),
                enabled = widgetStacksEnabled.state.value,
            )
            if (widgetStacksEnabled.state.value) {
                ClickablePreference(
                    label = stringResource(id = R.string.build_widget_stack),
                    subtitle = stringResource(id = R.string.build_widget_stack_description),
                ) {
                    val launcher = LawnchairApp.launcher
                    if (launcher == null) {
                        Toast.makeText(context, R.string.lawnchair_action_failed, Toast.LENGTH_SHORT).show()
                    } else {
                        WidgetStacksManager.registerStackOnFirstWidget(launcher)
                    }
                }
            }
        }

        PreferenceGroup(heading = stringResource(id = R.string.smart_decks_label)) {
            ListPreference(
                adapter = smartDeckSortMode,
                entries = listOf(
                    ListPreferenceEntry("category") { stringResource(id = R.string.smart_deck_sort_category) },
                    ListPreferenceEntry("usage") { stringResource(id = R.string.smart_deck_sort_usage) },
                    ListPreferenceEntry("install_date") {
                        stringResource(id = R.string.smart_deck_sort_install_date)
                    },
                    ListPreferenceEntry("name") { stringResource(id = R.string.smart_deck_sort_name) },
                ),
                label = stringResource(id = R.string.smart_deck_sort_label),
            )
            SwitchPreference(
                adapter = smartDecksWeeklyRefresh,
                label = stringResource(id = R.string.smart_decks_weekly_refresh),
            )
            SwitchPreference(
                adapter = smartDecksShowNewFolder,
                label = stringResource(id = R.string.smart_decks_show_new_folder),
            )
            ClickablePreference(
                label = stringResource(id = R.string.refresh_smart_deck),
            ) {
                val launcher = LawnchairApp.launcher
                if (launcher != null) {
                    SmartDecksManager.applyNow(launcher)
                } else {
                    SmartDecksManager.applySmartDecks(context)
                    Toast.makeText(context, R.string.smart_decks_applied, Toast.LENGTH_SHORT).show()
                }
            }
        }

        PreferenceGroup(heading = stringResource(id = R.string.smartspace_native_label)) {
            SwitchPreference(
                adapter = smartspaceNativeWeather,
                label = stringResource(id = R.string.smartspace_native_weather),
            )
            SwitchPreference(
                adapter = smartspaceNativeCalendar,
                label = stringResource(id = R.string.smartspace_native_calendar),
            )
            SwitchPreference(
                adapter = smartspaceNativeBattery,
                label = stringResource(id = R.string.smartspace_native_battery),
            )
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.predicted_apps_row),
            description = stringResource(id = R.string.predicted_apps_row_description),
        ) {
            SwitchPreference(
                adapter = predictedAppsRowEnabled,
                label = stringResource(id = R.string.predicted_apps_row),
                description = stringResource(id = R.string.predicted_apps_row_description),
            )
            SliderPreference(
                label = stringResource(id = R.string.predicted_apps_row_count),
                adapter = predictedAppsRowCount,
                step = 1,
                valueRange = 1..8,
                enabled = predictedAppsRowEnabled.state.value,
            )
            SwitchPreference(
                adapter = predictedAppsRowContextual,
                label = stringResource(id = R.string.predicted_apps_row_contextual),
                enabled = predictedAppsRowEnabled.state.value,
            )
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.dock_app_pairs),
            description = stringResource(id = R.string.dock_app_pairs_description),
        ) {
            SwitchPreference(
                adapter = dockAppPairsEnabled,
                label = stringResource(id = R.string.dock_app_pairs),
                description = stringResource(id = R.string.dock_app_pairs_description),
            )
            if (dockAppPairsEnabled.state.value) {
                ClickablePreference(
                    label = stringResource(id = R.string.create_dock_app_pair),
                ) {
                    AppPairsManager.createTopPairInDock(context)
                }
            }
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.sun_moon_auto_theme),
            description = stringResource(id = R.string.sun_moon_auto_theme_description),
        ) {
            SwitchPreference(
                adapter = sunMoonAutoThemeEnabled,
                label = stringResource(id = R.string.sun_moon_auto_theme),
                description = stringResource(id = R.string.sun_moon_auto_theme_description),
            )
            val pictureThemeEntries = PictureTheme.pickerEntries().map { theme ->
                ListPreferenceEntry(theme.preferenceId) {
                    stringResource(id = theme.nameResourceId)
                }
            }
            ListPreference(
                adapter = sunMoonDayTheme,
                entries = pictureThemeEntries,
                label = stringResource(id = R.string.sun_moon_day_theme),
                enabled = sunMoonAutoThemeEnabled.state.value,
            )
            ListPreference(
                adapter = sunMoonNightTheme,
                entries = pictureThemeEntries,
                label = stringResource(id = R.string.sun_moon_night_theme),
                enabled = sunMoonAutoThemeEnabled.state.value,
            )
        }

        PreferenceGroup(heading = stringResource(id = R.string.action_search)) {
            SwitchPreference(
                adapter = actionSearchEnabled,
                label = stringResource(id = R.string.action_search),
                description = stringResource(id = R.string.action_search_description),
            )
            SwitchPreference(
                adapter = clipboardSearchEnabled,
                label = stringResource(id = R.string.clipboard_search),
                description = stringResource(id = R.string.clipboard_search_description),
            )
            if (clipboardSearchEnabled.state.value) {
                ClickablePreference(
                    label = stringResource(id = R.string.clipboard_pin_current),
                ) {
                    scope.launch(Dispatchers.IO) {
                        val pinned = ClipboardHistory.pinCurrent(context)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                context,
                                if (pinned) R.string.clipboard_pinned_toast else R.string.lawnchair_action_failed,
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
                ClickablePreference(
                    label = stringResource(id = R.string.clipboard_clear_history),
                ) {
                    ClipboardHistory.clear(context)
                }
            }
        }

        PreferenceGroup(heading = stringResource(id = R.string.gesture_lab_label)) {
            SwitchPreference(
                adapter = shakeGestureEnabled,
                label = stringResource(id = R.string.shake_gesture),
                description = stringResource(id = R.string.shake_gesture_description),
            )
            if (shakeGestureEnabled.state.value) {
                GestureHandlerPreference(
                    adapter = shakeGestureHandler,
                    label = stringResource(id = R.string.shake_gesture),
                )
            }
            SwitchPreference(
                adapter = edgeGesturesEnabled,
                label = stringResource(id = R.string.edge_gestures),
                description = stringResource(id = R.string.edge_gestures_description),
            )
            if (edgeGesturesEnabled.state.value) {
                GestureHandlerPreference(
                    adapter = edgeLeftGestureHandler,
                    label = stringResource(id = R.string.edge_left_gesture),
                )
                GestureHandlerPreference(
                    adapter = edgeRightGestureHandler,
                    label = stringResource(id = R.string.edge_right_gesture),
                )
            }
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.icon_pack_mixer),
            description = stringResource(id = R.string.icon_pack_mixer_description),
        ) {
            SwitchPreference(
                adapter = iconMixerEnabled,
                label = stringResource(id = R.string.icon_pack_mixer),
                description = stringResource(id = R.string.icon_pack_mixer_description),
            )
            ListPreference(
                adapter = iconMixerDefaultPack,
                entries = buildList {
                    add(ListPreferenceEntry("") { stringResource(id = R.string.system_icons) })
                    iconPacks.forEach { pack ->
                        add(ListPreferenceEntry(pack.packageName) { pack.name })
                    }
                },
                label = stringResource(id = R.string.icon_mixer_default_pack),
                enabled = iconMixerEnabled.state.value,
            )
            SwitchPreference(
                adapter = iconMixerTintEnabled,
                label = stringResource(id = R.string.icon_mixer_tint),
                enabled = iconMixerEnabled.state.value,
            )
            if (iconMixerEnabled.state.value && iconMixerTintEnabled.state.value) {
                val currentTint = iconMixerTintColor.state.value
                ClickablePreference(
                    label = stringResource(id = R.string.icon_mixer_tint_color),
                    subtitle = if (currentTint == 0) {
                        stringResource(id = R.string.icon_mixer_tint_none)
                    } else {
                        "#%08X".format(currentTint)
                    },
                ) {
                    val currentIndex = tintPresets.indexOf(currentTint).coerceAtLeast(-1)
                    iconMixerTintColor.onChange(tintPresets[(currentIndex + 1) % tintPresets.size])
                }
            }
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.locked_folders_label),
            description = stringResource(id = R.string.locked_folders_description),
        ) {
            SwitchPreference(
                adapter = lockedFoldersEnabled,
                label = stringResource(id = R.string.locked_folders_label),
                description = stringResource(id = R.string.locked_folders_description),
            )
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.living_folders_label),
            description = stringResource(id = R.string.living_folders_description),
        ) {
            SwitchPreference(
                adapter = livingFoldersEnabled,
                label = stringResource(id = R.string.living_folders_label),
                description = stringResource(id = R.string.living_folders_description),
            )
            if (livingFoldersEnabled.state.value) {
                ClickablePreference(
                    label = stringResource(id = R.string.refresh_living_folders),
                ) {
                    LivingFoldersManager.refreshNow(context)
                }
            }
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.daily_wallpaper_engine),
            description = stringResource(id = R.string.daily_wallpaper_description),
        ) {
            SwitchPreference(
                adapter = dailyWallpaperEnabled,
                label = stringResource(id = R.string.daily_wallpaper_engine),
                description = stringResource(id = R.string.daily_wallpaper_description),
            )
            SliderPreference(
                label = stringResource(id = R.string.daily_wallpaper_interval),
                adapter = dailyWallpaperIntervalHours,
                step = 1,
                valueRange = 1..168,
                showUnit = "h",
                enabled = dailyWallpaperEnabled.state.value,
            )
            SwitchPreference(
                adapter = dailyWallpaperAutoBlur,
                label = stringResource(id = R.string.daily_wallpaper_auto_blur),
                enabled = dailyWallpaperEnabled.state.value,
            )
            SwitchPreference(
                adapter = dailyWallpaperPerProfile,
                label = stringResource(id = R.string.daily_wallpaper_per_profile),
                enabled = dailyWallpaperEnabled.state.value,
            )
            if (dailyWallpaperEnabled.state.value) {
                ClickablePreference(
                    label = stringResource(id = R.string.rotate_wallpaper_now),
                ) {
                    scope.launch(Dispatchers.IO) {
                        val rotated = WallpaperRotationManager.rotateNow(context)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                context,
                                if (rotated) R.string.rotate_wallpaper_now else R.string.lawnchair_action_failed,
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
            }
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.focus_mode_label),
            description = stringResource(id = R.string.focus_mode_description),
        ) {
            SwitchPreference(
                adapter = focusModeEnabled,
                label = stringResource(id = R.string.focus_mode_label),
                description = focusSummaryText,
            )
            TextPreference(
                adapter = focusDistractorPackages,
                label = stringResource(id = R.string.focus_distractor_packages),
                enabled = focusModeEnabled.state.value,
            )
            SliderPreference(
                label = stringResource(id = R.string.focus_daily_budget),
                adapter = focusDailyBudgetMinutes,
                step = 5,
                valueRange = 5..240,
                showUnit = "m",
                enabled = focusModeEnabled.state.value,
            )
            SwitchPreference(
                adapter = focusHideDistractors,
                label = stringResource(id = R.string.focus_hide_distractors),
                enabled = focusModeEnabled.state.value,
            )
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.one_handed_mode),
            description = stringResource(id = R.string.one_handed_mode_description),
        ) {
            SwitchPreference(
                adapter = oneHandedEnabled,
                label = stringResource(id = R.string.one_handed_mode),
                description = stringResource(id = R.string.one_handed_mode_description),
            )
            SliderPreference(
                label = stringResource(id = R.string.one_handed_scale),
                adapter = oneHandedScale,
                step = 0.05f,
                valueRange = 0.65f..1f,
                enabled = oneHandedEnabled.state.value,
            )
            ListPreference(
                adapter = oneHandedSide,
                entries = listOf(
                    ListPreferenceEntry("right") { stringResource(id = R.string.one_handed_side_right) },
                    ListPreferenceEntry("left") { stringResource(id = R.string.one_handed_side_left) },
                ),
                label = stringResource(id = R.string.one_handed_side),
                enabled = oneHandedEnabled.state.value,
            )
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.usage_badges),
            description = stringResource(id = R.string.usage_badges_description),
        ) {
            SwitchPreference(
                adapter = usageBadgesEnabled,
                label = stringResource(id = R.string.usage_badges),
                description = stringResource(id = R.string.usage_badges_description),
            )
            SwitchPreference(
                adapter = usageBadgesWeeklyDigest,
                label = stringResource(id = R.string.usage_badges_weekly_digest),
                enabled = usageBadgesEnabled.state.value,
            )
        }
    }
}
