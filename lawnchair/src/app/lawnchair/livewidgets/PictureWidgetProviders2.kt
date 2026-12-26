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

package app.lawnchair.livewidgets

import com.android.launcher3.R

// The 12 live widget concepts from the 16.0.4 release, each in three
// theme presets (Dot Grid / Terminal / Modular) with original palettes
// inspired by the reference designs' layout and ideas. All data is read
// live from the device; see WidgetDataSources.kt.

/** Dot Grid preset of the live Clock widget. */
class DotClockWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_clock_dot
    override val kind = Kind.CLOCK
}

/** Terminal preset of the live Clock widget. */
class TerminalClockWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_clock_terminal
    override val kind = Kind.CLOCK
}

/** Modular preset of the live Clock widget. */
class ModularClockWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_clock_modular
    override val kind = Kind.CLOCK
}

/** Dot Grid preset of the live Battery widget. */
class DotBatteryWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_battery_dot
    override val kind = Kind.BATTERY
}

/** Terminal preset of the live Battery widget. */
class TerminalBatteryWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_battery_terminal
    override val kind = Kind.BATTERY
}

/** Modular preset of the live Battery widget. */
class ModularBatteryWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_battery_modular
    override val kind = Kind.BATTERY
}

/** Dot Grid preset of the live Weather widget. */
class DotWeatherWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_weather_dot
    override val kind = Kind.WEATHER
}

/** Terminal preset of the live Weather widget. */
class TerminalWeatherWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_weather_terminal
    override val kind = Kind.WEATHER
}

/** Modular preset of the live Weather widget. */
class ModularWeatherWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_weather_modular
    override val kind = Kind.WEATHER
}

/** Dot Grid preset of the live Screen Time widget. */
class DotScreenTimeWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_screen_dot
    override val kind = Kind.SCREEN
}

/** Terminal preset of the live Screen Time widget. */
class TerminalScreenTimeWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_screen_terminal
    override val kind = Kind.SCREEN
}

/** Modular preset of the live Screen Time widget. */
class ModularScreenTimeWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_screen_modular
    override val kind = Kind.SCREEN
}

/** Dot Grid preset of the live Today Schedule widget. */
class DotScheduleWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_schedule_dot
    override val kind = Kind.SCHEDULE
}

/** Terminal preset of the live Today Schedule widget. */
class TerminalScheduleWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_schedule_terminal
    override val kind = Kind.SCHEDULE
}

/** Modular preset of the live Today Schedule widget. */
class ModularScheduleWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_schedule_modular
    override val kind = Kind.SCHEDULE
}

/** Dot Grid preset of the live Now Playing widget. */
class DotMediaWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_media_dot
    override val kind = Kind.MEDIA
}

/** Terminal preset of the live Now Playing widget. */
class TerminalMediaWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_media_terminal
    override val kind = Kind.MEDIA
}

/** Modular preset of the live Now Playing widget. */
class ModularMediaWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_media_modular
    override val kind = Kind.MEDIA
}

/** Dot Grid preset of the live Device widget. */
class DotDeviceWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_device_dot
    override val kind = Kind.DEVICE
}

/** Terminal preset of the live Device widget. */
class TerminalDeviceWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_device_terminal
    override val kind = Kind.DEVICE
}

/** Modular preset of the live Device widget. */
class ModularDeviceWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_device_modular
    override val kind = Kind.DEVICE
}

/** Dot Grid preset of the live Power widget. */
class DotPowerWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_power_dot
    override val kind = Kind.POWER
}

/** Terminal preset of the live Power widget. */
class TerminalPowerWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_power_terminal
    override val kind = Kind.POWER
}

/** Modular preset of the live Power widget. */
class ModularPowerWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_power_modular
    override val kind = Kind.POWER
}

/** Dot Grid preset of the live Ambient Light widget. */
class DotAmbientWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_ambient_dot
    override val kind = Kind.AMBIENT
}

/** Terminal preset of the live Ambient Light widget. */
class TerminalAmbientWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_ambient_terminal
    override val kind = Kind.AMBIENT
}

/** Modular preset of the live Ambient Light widget. */
class ModularAmbientWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_ambient_modular
    override val kind = Kind.AMBIENT
}

/** Dot Grid preset of the live Steps widget. */
class DotStepsWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_steps_dot
    override val kind = Kind.STEPS
}

/** Terminal preset of the live Steps widget. */
class TerminalStepsWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_steps_terminal
    override val kind = Kind.STEPS
}

/** Modular preset of the live Steps widget. */
class ModularStepsWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_steps_modular
    override val kind = Kind.STEPS
}

/** Dot Grid preset of the live System Status widget. */
class DotStatusWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_status_dot
    override val kind = Kind.STATUS
}

/** Terminal preset of the live System Status widget. */
class TerminalStatusWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_status_terminal
    override val kind = Kind.STATUS
}

/** Modular preset of the live System Status widget. */
class ModularStatusWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_status_modular
    override val kind = Kind.STATUS
}

/** Dot Grid preset of the live Network widget. */
class DotNetworkWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_network_dot
    override val kind = Kind.NETWORK
}

/** Terminal preset of the live Network widget. */
class TerminalNetworkWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_network_terminal
    override val kind = Kind.NETWORK
}

/** Modular preset of the live Network widget. */
class ModularNetworkWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget2_network_modular
    override val kind = Kind.NETWORK
}
