/*
 * Copyright 2022, Lawnchair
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

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import app.lawnchair.features.UsageCore
import app.lawnchair.preferences.PreferenceAdapter
import app.lawnchair.preferences.getAdapter
import app.lawnchair.preferences2.preferenceManager2
import app.lawnchair.smartspace.SmartspaceViewContainer
import app.lawnchair.smartspace.model.LawnchairSmartspace
import app.lawnchair.smartspace.model.SmartspaceCalendar
import app.lawnchair.smartspace.model.SmartspaceMode
import app.lawnchair.smartspace.model.SmartspaceTimeFormat
import app.lawnchair.smartspace.model.Smartspacer
import app.lawnchair.smartspace.provider.SmartspaceProvider
import app.lawnchair.ui.preferences.LocalIsExpandedScreen
import app.lawnchair.ui.preferences.components.controls.ClickablePreference
import app.lawnchair.ui.preferences.components.controls.ListPreference
import app.lawnchair.ui.preferences.components.controls.ListPreferenceEntry
import app.lawnchair.ui.preferences.components.controls.MainSwitchPreference
import app.lawnchair.ui.preferences.components.controls.SliderPreference
import app.lawnchair.ui.preferences.components.controls.SwitchPreference
import app.lawnchair.ui.preferences.components.controls.TextPreference
import app.lawnchair.ui.preferences.components.layout.ExpandAndShrink
import app.lawnchair.ui.preferences.components.layout.PreferenceGroup
import app.lawnchair.ui.preferences.components.layout.PreferenceLayout
import app.lawnchair.ui.theme.isSelectedThemeDark
import app.lawnchair.ui.theme.preferenceGroupColor
import com.android.launcher3.R
import com.kieronquinn.app.smartspacer.sdk.SmartspacerConstants

@Composable
fun SmartspacePreferences(
    fromWidget: Boolean,
    modifier: Modifier = Modifier,
) {
    val preferenceManager2 = preferenceManager2()
    val smartspaceProvider = SmartspaceProvider.INSTANCE.get(LocalContext.current)
    val smartspaceAdapter = preferenceManager2.enableSmartspace.getAdapter()
    val smartspaceModeAdapter = preferenceManager2.smartspaceMode.getAdapter()
    val selectedMode = smartspaceModeAdapter.state.value
    val modeIsLawnchair = selectedMode == LawnchairSmartspace

    PreferenceLayout(
        label = stringResource(id = R.string.smartspace_widget),
        backArrowVisible = !LocalIsExpandedScreen.current && !fromWidget,
        modifier = modifier,
    ) {
        if (fromWidget) {
            SmartspacePreview()
            LawnchairSmartspaceSettings(smartspaceProvider)
        } else {
            MainSwitchPreference(
                adapter = smartspaceAdapter,
                label = stringResource(R.string.smartspace_widget_toggle_label),
                description = stringResource(id = R.string.smartspace_widget_toggle_description).takeIf { modeIsLawnchair },
            ) {
                if (modeIsLawnchair) {
                    SmartspacePreview()
                }
                PreferenceGroup {
                    SmartspaceProviderPreference(
                        adapter = smartspaceModeAdapter,
                    )
                }

                Crossfade(
                    targetState = selectedMode,
                    label = "Smartspace setting transition",
                ) { targetState ->
                    when (targetState) {
                        LawnchairSmartspace -> {
                            LawnchairSmartspaceSettings(smartspaceProvider)
                        }

                        Smartspacer -> {
                            SmartspacerSettings()
                        }

                        else -> {}
                    }
                }
            }
        }
    }
}

@Composable
private fun LawnchairSmartspaceSettings(
    smartspaceProvider: SmartspaceProvider,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
    ) {
        PreferenceGroup(
            heading = stringResource(id = R.string.what_to_show),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            smartspaceProvider.dataSources
                .asSequence()
                .filter { it.isAvailable }
                .forEach {
                    key(it.providerName) {
                        SwitchPreference(
                            adapter = it.enabledPref.getAdapter(),
                            label = stringResource(id = it.providerName),
                        )
                    }
                }
        }
        SmartspaceDateAndTimePreferences()
        SmartspaceGlanceOptionsPreferences()
    }
}

@Composable
fun SmartspaceProviderPreference(
    adapter: PreferenceAdapter<SmartspaceMode>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    val entries = remember {
        SmartspaceMode.values().map { mode ->
            ListPreferenceEntry(
                value = mode,
                label = { stringResource(id = mode.nameResourceId) },
                enabled = mode.isAvailable(context = context),
            )
        }.toList()
    }

    ListPreference(
        adapter = adapter,
        entries = entries,
        label = stringResource(id = R.string.smartspace_mode_label),
        modifier = modifier,
    )
}

@Composable
fun SmartspacePreview(
    modifier: Modifier = Modifier,
) {
    val themeRes = if (isSelectedThemeDark) R.style.AppTheme_Dark else R.style.AppTheme_DarkText
    val context = LocalContext.current
    val themedContext = remember(themeRes) { ContextThemeWrapper(context, themeRes) }

    PreferenceGroup(
        heading = stringResource(id = R.string.preview_label),
        modifier = modifier,
    ) {
        Surface(
            color = preferenceGroupColor(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            CompositionLocalProvider(LocalContext provides themedContext) {
                AndroidView(
                    factory = {
                        val view = SmartspaceViewContainer(it, previewMode = true)
                        val height = it.resources
                            .getDimensionPixelSize(R.dimen.enhanced_smartspace_height)
                        view.layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, height)
                        view
                    },
                    modifier = Modifier.padding(
                        start = 8.dp,
                        end = 8.dp,
                        top = 8.dp,
                        bottom = 8.dp,
                    ),
                )
            }
        }
        LaunchedEffect(key1 = null) {
            SmartspaceProvider.INSTANCE.get(context).startSetup(context as Activity)
        }
    }
}

@Composable
fun SmartspaceDateAndTimePreferences(
    modifier: Modifier = Modifier,
) {
    val preferenceManager2 = preferenceManager2()

    val calendarAdapter = preferenceManager2.smartspaceCalendar.getAdapter()
    val showDateAdapter = preferenceManager2.smartspaceShowDate.getAdapter()
    val showTimeAdapter = preferenceManager2.smartspaceShowTime.getAdapter()

    val calendarHasMinimumContent = !showDateAdapter.state.value || !showTimeAdapter.state.value
    val calendar = calendarAdapter.state.value

    PreferenceGroup(
        heading = stringResource(id = R.string.smartspace_date_and_time),
        modifier = modifier.padding(top = 8.dp),
    ) {
        val supportCustomizationFormat = calendar.formatCustomizationSupport
        ExpandAndShrink(visible = supportCustomizationFormat) {
            SwitchPreference(
                adapter = showDateAdapter,
                label = stringResource(id = R.string.smartspace_date),
                enabled = if (showDateAdapter.state.value) !calendarHasMinimumContent else true,
            )
        }
        ExpandAndShrink(visible = supportCustomizationFormat && showDateAdapter.state.value) {
            SmartspaceCalendarPreference()
        }
        ExpandAndShrink(visible = supportCustomizationFormat) {
            SwitchPreference(
                adapter = showTimeAdapter,
                label = stringResource(id = R.string.smartspace_time),
                enabled = if (showTimeAdapter.state.value) !calendarHasMinimumContent else true,
            )
        }
        ExpandAndShrink(visible = supportCustomizationFormat && showTimeAdapter.state.value) {
            SmartspaceTimeFormatPreference()
        }
        ExpandAndShrink(visible = supportCustomizationFormat) {
            SwitchPreference(
                adapter = preferenceManager2.smartspaceShowSeconds.getAdapter(),
                label = stringResource(id = R.string.smartspace_show_seconds),
            )
        }
        ExpandAndShrink(visible = supportCustomizationFormat && showDateAdapter.state.value) {
            SmartspaceDateStylePreference()
        }
    }
}

@Composable
fun SmartspaceDateStylePreference(
    modifier: Modifier = Modifier,
) {
    val prefs = preferenceManager2()
    val hint = stringResource(id = R.string.smartspace_custom_date_pattern_hint)
    val entries = remember {
        listOf(
            ListPreferenceEntry("system") { stringResource(id = R.string.smartspace_date_style_system) },
            ListPreferenceEntry("full") { stringResource(id = R.string.smartspace_date_style_full) },
            ListPreferenceEntry("compact") { stringResource(id = R.string.smartspace_date_style_compact) },
            ListPreferenceEntry("weekday") { stringResource(id = R.string.smartspace_date_style_weekday) },
            ListPreferenceEntry("custom") { stringResource(id = R.string.smartspace_date_style_custom) },
        )
    }

    Column(modifier) {
        ListPreference(
            adapter = prefs.smartspaceDateStyle.getAdapter(),
            entries = entries,
            label = stringResource(id = R.string.smartspace_date_style),
        )
        TextPreference(
            adapter = prefs.smartspaceCustomDatePattern.getAdapter(),
            label = stringResource(id = R.string.smartspace_custom_date_pattern),
            description = { hint },
        )
    }
}

@Composable
fun SmartspaceTimeFormatPreference(
    modifier: Modifier = Modifier,
) {
    val entries = remember {
        SmartspaceTimeFormat.values().map { format ->
            ListPreferenceEntry(format) { stringResource(id = format.nameResourceId) }
        }
    }

    val adapter = preferenceManager2().smartspaceTimeFormat.getAdapter()

    ListPreference(
        adapter = adapter,
        entries = entries,
        label = stringResource(id = R.string.smartspace_time_format),
        modifier = modifier,
    )
}

@Composable
fun SmartspaceCalendarPreference(
    modifier: Modifier = Modifier,
) {
    val entries = remember {
        SmartspaceCalendar.values().map { calendar ->
            ListPreferenceEntry(calendar) { stringResource(id = calendar.nameResourceId) }
        }
    }

    val adapter = preferenceManager2().smartspaceCalendar.getAdapter()

    ListPreference(
        adapter = adapter,
        entries = entries,
        label = stringResource(id = R.string.smartspace_calendar),
        modifier = modifier,
    )
}

@Composable
fun SmartspacerSettings(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs2 = preferenceManager2()

    Column(modifier) {
        PreferenceGroup(
            heading = stringResource(id = R.string.smartspacer_settings),
        ) {
            SliderPreference(
                label = stringResource(R.string.maximum_number_of_targets),
                adapter = prefs2.smartspacerMaxCount.getAdapter(),
                valueRange = 5..15,
                step = 1,
            )
            ClickablePreference(label = stringResource(R.string.open_smartspacer_settings)) {
                val intent = context.packageManager.getLaunchIntentForPackage(
                    SmartspacerConstants.SMARTSPACER_PACKAGE_NAME,
                )
                context.startActivity(intent)
            }
        }
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}"),
    )
    context.startActivity(intent)
}

@Composable
private fun SmartspaceGlanceOptionsPreferences(
    modifier: Modifier = Modifier,
) {
    val prefs = preferenceManager2()
    val context = LocalContext.current

    val calendarGranted = remember {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
    }
    val usageGranted = remember { UsageCore.hasUsageAccess(context) }
    val stepsGranted = remember {
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED
    }

    val weatherDetailEntries = remember {
        listOf(
            ListPreferenceEntry("compact") { stringResource(id = R.string.smartspace_weather_detail_compact) },
            ListPreferenceEntry("detailed") { stringResource(id = R.string.smartspace_weather_detail_detailed) },
        )
    }
    val weatherTapEntries = remember {
        listOf(
            ListPreferenceEntry("browser") { stringResource(id = R.string.smartspace_weather_tap_browser) },
            ListPreferenceEntry("app") { stringResource(id = R.string.smartspace_weather_tap_app) },
        )
    }
    val rotateEntries = remember {
        listOf(
            ListPreferenceEntry("0") { stringResource(id = R.string.smartspace_auto_rotate_off) },
            ListPreferenceEntry("10") { stringResource(id = R.string.smartspace_auto_rotate_seconds, 10) },
            ListPreferenceEntry("20") { stringResource(id = R.string.smartspace_auto_rotate_seconds, 20) },
            ListPreferenceEntry("30") { stringResource(id = R.string.smartspace_auto_rotate_seconds, 30) },
            ListPreferenceEntry("60") { stringResource(id = R.string.smartspace_auto_rotate_seconds, 60) },
        )
    }
    val alignmentEntries = remember {
        listOf(
            ListPreferenceEntry("start") { stringResource(id = R.string.smartspace_alignment_start) },
            ListPreferenceEntry("center") { stringResource(id = R.string.smartspace_alignment_center) },
        )
    }

    Column(modifier) {
        PreferenceGroup(
            heading = stringResource(id = R.string.smartspace_native_heading),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            ClickablePreference(
                label = stringResource(id = R.string.smartspace_native_calendar),
                subtitle = stringResource(
                    id = if (calendarGranted) {
                        R.string.smartspace_permission_granted
                    } else {
                        R.string.smartspace_permission_missing
                    },
                ),
            ) { openAppSettings(context) }
            ClickablePreference(
                label = stringResource(id = R.string.smartspace_usage_access_status),
                subtitle = stringResource(
                    id = if (usageGranted) {
                        R.string.smartspace_permission_granted
                    } else {
                        R.string.smartspace_permission_missing
                    },
                ),
            ) { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            ClickablePreference(
                label = stringResource(id = R.string.smartspace_native_steps),
                subtitle = stringResource(
                    id = if (stepsGranted) {
                        R.string.smartspace_permission_granted
                    } else {
                        R.string.smartspace_permission_missing
                    },
                ),
            ) { openAppSettings(context) }
            SwitchPreference(
                adapter = prefs.smartspaceRealIcons.getAdapter(),
                label = stringResource(id = R.string.smartspace_real_icons),
            )
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.smartspace_conditions_heading),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            SliderPreference(
                label = stringResource(id = R.string.smartspace_calendar_lead_time),
                adapter = prefs.smartspaceCalendarLeadMinutes.getAdapter(),
                valueRange = 0..1440,
                step = 15,
                showUnit = " min",
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_battery_threshold),
                adapter = prefs.smartspaceBatteryThresholdPercent.getAdapter(),
                valueRange = 5..50,
                step = 5,
                showUnit = "%",
            )
            SwitchPreference(
                adapter = prefs.smartspaceBatteryChargingOnly.getAdapter(),
                label = stringResource(id = R.string.smartspace_battery_charging_only),
            )
            SwitchPreference(
                adapter = prefs.smartspaceBatteryShowEta.getAdapter(),
                label = stringResource(id = R.string.smartspace_battery_show_eta),
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_steps_goal),
                adapter = prefs.smartspaceStepsGoal.getAdapter(),
                valueRange = 1000..30000,
                step = 500,
            )
            ListPreference(
                adapter = prefs.smartspaceWeatherDetail.getAdapter(),
                entries = weatherDetailEntries,
                label = stringResource(id = R.string.smartspace_weather_detail),
            )
            ListPreference(
                adapter = prefs.smartspaceWeatherTapTarget.getAdapter(),
                entries = weatherTapEntries,
                label = stringResource(id = R.string.smartspace_weather_tap_target),
            )
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.smartspace_priority_heading),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            SliderPreference(
                label = stringResource(id = R.string.smartspace_priority_weather),
                adapter = prefs.smartspaceWeatherPriority.getAdapter(),
                valueRange = -10..10,
                step = 1,
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_priority_calendar),
                adapter = prefs.smartspaceCalendarPriority.getAdapter(),
                valueRange = -10..10,
                step = 1,
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_priority_battery),
                adapter = prefs.smartspaceBatteryPriority.getAdapter(),
                valueRange = -10..10,
                step = 1,
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_priority_usage),
                adapter = prefs.smartspaceUsagePriority.getAdapter(),
                valueRange = -10..10,
                step = 1,
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_priority_sunset),
                adapter = prefs.smartspaceSunsetPriority.getAdapter(),
                valueRange = -10..10,
                step = 1,
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_priority_alarm),
                adapter = prefs.smartspaceAlarmPriority.getAdapter(),
                valueRange = -10..10,
                step = 1,
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_priority_focus),
                adapter = prefs.smartspaceFocusPriority.getAdapter(),
                valueRange = -10..10,
                step = 1,
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_priority_steps),
                adapter = prefs.smartspaceStepsPriority.getAdapter(),
                valueRange = -10..10,
                step = 1,
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_priority_rain),
                adapter = prefs.smartspaceRainPriority.getAdapter(),
                valueRange = -10..10,
                step = 1,
            )
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.smartspace_cards_heading),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            ListPreference(
                adapter = prefs.smartspaceAutoRotateSeconds.getAdapter(),
                entries = rotateEntries,
                label = stringResource(id = R.string.smartspace_auto_rotate),
            )
            SwitchPreference(
                adapter = prefs.smartspaceDismissEnabled.getAdapter(),
                label = stringResource(id = R.string.smartspace_dismiss_cards),
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_font_size),
                adapter = prefs.smartspaceFontSizePercent.getAdapter(),
                valueRange = 75..150,
                step = 5,
                showUnit = "%",
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_opacity),
                adapter = prefs.smartspaceOpacityPercent.getAdapter(),
                valueRange = 30..100,
                step = 5,
                showUnit = "%",
            )
            ListPreference(
                adapter = prefs.smartspaceAlignment.getAdapter(),
                entries = alignmentEntries,
                label = stringResource(id = R.string.smartspace_alignment),
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_shadow_strength),
                adapter = prefs.smartspaceShadowPercent.getAdapter(),
                valueRange = 0..100,
                step = 10,
                showUnit = "%",
            )
        }

        PreferenceGroup(
            heading = stringResource(id = R.string.smartspace_quiet_hours),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            val quietEnabledAdapter = prefs.smartspaceQuietHoursEnabled.getAdapter()
            val quietEnabled = quietEnabledAdapter.state.value
            SwitchPreference(
                adapter = quietEnabledAdapter,
                label = stringResource(id = R.string.smartspace_quiet_hours),
                description = stringResource(id = R.string.smartspace_quiet_hours_desc),
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_quiet_start),
                adapter = prefs.smartspaceQuietStartHour.getAdapter(),
                valueRange = 0..23,
                step = 1,
                enabled = quietEnabled,
            )
            SliderPreference(
                label = stringResource(id = R.string.smartspace_quiet_end),
                adapter = prefs.smartspaceQuietEndHour.getAdapter(),
                valueRange = 0..23,
                step = 1,
                enabled = quietEnabled,
            )
        }
    }
}
