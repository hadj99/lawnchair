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

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.RemoteViews
import app.lawnchair.features.AstroCore
import app.lawnchair.features.SignalData
import com.android.launcher3.R
import java.util.Locale

/**
 * Base class for the live picture widgets.
 *
 * Every update reads real device state at that moment: the exact battery
 * percentage from the system (40% shows 40, 30% shows 30), charging state and
 * eta, cell temperature, and weather/location for the device's actual
 * position. Cards are tappable:
 *
 * - Battery cards open battery settings.
 * - Weather cards open the Open-Meteo forecast for the current location.
 * - The "↻" on weather cards forces an immediate weather refresh.
 *
 * All RemoteViews work (including the weather fetch) happens on a background
 * thread via [goAsync] so neither the widget nor the launcher ever blocks.
 */
abstract class LiveWidgetProviderBase : AppWidgetProvider() {

    protected abstract val layoutRes: Int

    protected abstract val kind: Kind

    enum class Kind { BATTERY, WEATHER, SUNMOON, DATA_SIGNAL }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        Thread {
            try {
                appWidgetIds.forEach { appWidgetId ->
                    appWidgetManager.updateAppWidget(appWidgetId, buildRemoteViews(context, appWidgetId))
                }
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_BATTERY_CHANGED,
            Intent.ACTION_POWER_CONNECTED,
            Intent.ACTION_POWER_DISCONNECTED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_USER_PRESENT,
            ACTION_REFRESH,
            -> refreshAll(context, forceRefresh = intent.action == ACTION_REFRESH)
        }
    }

    private fun refreshAll(context: Context, forceRefresh: Boolean) {
        val pendingResult = goAsync()
        Thread {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, javaClass))
                ids.forEach { appWidgetId ->
                    manager.updateAppWidget(
                        appWidgetId,
                        buildRemoteViews(context, appWidgetId, forceRefresh = forceRefresh),
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    protected open fun bindExtraViews(
        context: Context,
        views: RemoteViews,
        weather: WeatherInfo,
        fahrenheit: Boolean,
    ) = Unit

    private fun buildRemoteViews(
        context: Context,
        appWidgetId: Int,
        forceRefresh: Boolean = false,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, layoutRes)
        when (kind) {
            Kind.BATTERY -> {
                val battery = readBatteryInfo(context)
                views.setTextViewText(R.id.battery_level_text, battery.levelText)
                views.setTextViewText(R.id.battery_status_text, battery.statusText)
                views.setTextViewText(R.id.battery_segments_text, battery.segmentsText)
                views.setTextViewText(R.id.battery_temp_text, battery.temperatureText)
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    batterySettingsPendingIntent(context, appWidgetId),
                )
            }

            Kind.WEATHER -> {
                val weather = loadWeather(context, forceRefresh = forceRefresh)
                val fahrenheit = useFahrenheit(context)
                views.setTextViewText(R.id.weather_temp_text, weather.displayTemp(fahrenheit))
                views.setTextViewText(R.id.weather_condition_text, weather.conditionText)
                views.setTextViewText(
                    R.id.weather_city_text,
                    weather.city.uppercase(Locale.getDefault()),
                )
                views.setTextViewText(R.id.weather_highlow_text, weather.highLowText(fahrenheit))
                bindExtraViews(context, views, weather, fahrenheit)
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    weatherPendingIntent(context, weather, appWidgetId),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_refresh,
                    refreshPendingIntent(context, appWidgetId),
                )
            }

            Kind.SUNMOON -> {
                val info = AstroCore.sunMoonInfo(context)
                views.setTextViewText(R.id.sunmoon_glyph_text, if (info.isDay) "☀" else info.phaseGlyph)
                views.setTextViewText(
                    R.id.sunmoon_phase_text,
                    if (info.isDay) "SUN & MOON" else info.phaseName.uppercase(Locale.getDefault()),
                )
                views.setTextViewText(
                    R.id.sunmoon_illumination_text,
                    "MOON ${(info.illumination * 100).toInt()}% ILLUMINATED",
                )
                views.setTextViewText(R.id.sunmoon_sunrise_text, info.sunriseText())
                views.setTextViewText(R.id.sunmoon_sunset_text, info.sunsetText())
                views.setTextViewText(R.id.sunmoon_daylength_text, info.dayLengthText())
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    sunMoonPendingIntent(context, appWidgetId),
                )
            }

            Kind.DATA_SIGNAL -> {
                val signal = SignalData.readSignalInfo(context)
                views.setTextViewText(R.id.data_today_text, signal.dataTodayText)
                views.setTextViewText(R.id.data_month_text, signal.dataMonthText)
                views.setTextViewText(R.id.wifi_text, signal.wifiText)
                views.setTextViewText(R.id.wifi_detail_text, signal.wifiDetailText)
                views.setTextViewText(R.id.battery_health_text, signal.batteryHealthText)
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    dataUsagePendingIntent(context, appWidgetId),
                )
            }
        }
        return views
    }

    @Suppress("DEPRECATION")
    private fun batterySettingsPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val candidates = listOf(
            Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
            Intent("android.settings.POWER_USAGE_SUMMARY"),
            Intent(Settings.ACTION_SETTINGS),
        )
        val intent = candidates.firstOrNull { it.resolveActivity(context.packageManager) != null }
            ?: candidates.last()
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            appWidgetId * 10 + 1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun weatherPendingIntent(
        context: Context,
        weather: WeatherInfo,
        appWidgetId: Int,
    ): PendingIntent {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://open-meteo.com/en/${weather.latitude},${weather.longitude}"),
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return PendingIntent.getActivity(
            context,
            appWidgetId * 10 + 2,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun sunMoonPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val candidates = listOf(
            Intent(Settings.ACTION_DATE_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        val intent = candidates.firstOrNull { it.resolveActivity(context.packageManager) != null }
            ?: candidates.last()
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            appWidgetId * 10 + 4,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun dataUsagePendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val candidates = listOf(
            Intent(Settings.ACTION_DATA_USAGE_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        val intent = candidates.firstOrNull { it.resolveActivity(context.packageManager) != null }
            ?: candidates.last()
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            appWidgetId * 10 + 5,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun refreshPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val intent = Intent(context, javaClass).apply { action = ACTION_REFRESH }
        return PendingIntent.getBroadcast(
            context,
            appWidgetId * 10 + 3,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_REFRESH = "app.lawnchair.livewidgets.REFRESH"
    }
}
