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

import android.content.Context
import android.widget.RemoteViews
import com.android.launcher3.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Graphite Mono picture: white battery card with the live charge percentage. */
class GraphiteBatteryWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget_graphite_battery
    override val kind = Kind.BATTERY
}

/** Graphite Mono picture: dot-matrix clock/date plus live local weather. */
class GraphiteClockWeatherWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget_graphite_clock_weather
    override val kind = Kind.WEATHER

    override fun bindExtraViews(
        context: Context,
        views: RemoteViews,
        weather: WeatherInfo,
        fahrenheit: Boolean,
    ) {
        val now = Date()
        val locale = Locale.getDefault()
        views.setTextViewText(R.id.weather_greeting_text, greetingText())
        views.setTextViewText(
            R.id.weather_date_text,
            SimpleDateFormat("EEEE d MMMM yyyy", locale).format(now).uppercase(locale),
        )
        views.setTextViewText(
            R.id.weather_time_text,
            SimpleDateFormat("HH:mm", locale).format(now),
        )
    }

    private fun greetingText(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 0..11 -> "GOOD MORNING"
            in 12..17 -> "GOOD AFTERNOON"
            else -> "GOOD EVENING"
        }
    }
}

/** DeerFlow picture: device-status card with live battery and cell temperature. */
class DeerFlowBatteryWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget_deerflow_battery
    override val kind = Kind.BATTERY
}

/** DeerFlow picture: environment card with live weather for this location. */
class DeerFlowWeatherWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget_deerflow_weather
    override val kind = Kind.WEATHER
}

/** Slate Dashboard picture: beige battery card with the live charge percentage. */
class SlateBatteryWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget_slate_battery
    override val kind = Kind.BATTERY
}

/** Slate Dashboard picture: slate-blue weather card for this location. */
class SlateWeatherWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget_slate_weather
    override val kind = Kind.WEATHER
}

/** Sun & Moon card: offline sunrise/sunset and moon phase for this location. */
class SunMoonWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget_sun_moon
    override val kind = Kind.SUNMOON
}

/** Data & Signal card: mobile data, Wi-Fi quality and battery health, all on-device. */
class DataSignalWidgetProvider : LiveWidgetProviderBase() {
    override val layoutRes = R.layout.widget_data_signal
    override val kind = Kind.DATA_SIGNAL
}
