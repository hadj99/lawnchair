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
import android.provider.AlarmClock
import android.provider.Settings
import android.widget.RemoteViews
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

    enum class Kind {
        BATTERY,
        WEATHER,
        CLOCK,
        SCREEN,
        SCHEDULE,
        MEDIA,
        DEVICE,
        POWER,
        AMBIENT,
        STEPS,
        STATUS,
        NETWORK,
    }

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
            ACTION_MEDIA_PLAY_PAUSE -> {
                controlMedia(context, "play_pause")
                refreshAll(context, forceRefresh = false)
            }

            ACTION_MEDIA_NEXT -> {
                controlMedia(context, "next")
                refreshAll(context, forceRefresh = false)
            }

            ACTION_MEDIA_PREVIOUS -> {
                controlMedia(context, "previous")
                refreshAll(context, forceRefresh = false)
            }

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

            Kind.CLOCK -> {
                val clock = loadClockInfo(context)
                views.setTextViewText(R.id.clock_time, clock.timeText)
                views.setTextViewText(R.id.clock_date, clock.dateText)
                views.setTextViewText(R.id.clock_greeting, clock.greetingText)
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    activityPendingIntent(context, Intent(AlarmClock.INTENT_ACTION_SHOW_ALARMS), appWidgetId, 4),
                )
            }

            Kind.SCREEN -> {
                val screen = loadScreenTime(context)
                views.setTextViewText(R.id.screen_value, screen.valueText)
                views.setTextViewText(R.id.screen_bars, screen.barsText)
                views.setTextViewText(R.id.screen_sub, screen.subText)
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    activityPendingIntent(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS), appWidgetId, 4),
                )
                views.setOnClickPendingIntent(R.id.widget_refresh, refreshPendingIntent(context, appWidgetId))
            }

            Kind.SCHEDULE -> {
                val schedule = loadSchedule(context)
                views.setTextViewText(R.id.schedule_line1, schedule.lines.getOrElse(0) { "—" })
                views.setTextViewText(R.id.schedule_line2, schedule.lines.getOrElse(1) { "—" })
                views.setTextViewText(R.id.schedule_line3, schedule.lines.getOrElse(2) { "—" })
                views.setTextViewText(R.id.schedule_sub, schedule.subText)
                val calendarIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("content://com.android.calendar/time/${System.currentTimeMillis()}"),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    activityPendingIntent(context, calendarIntent, appWidgetId, 4),
                )
                views.setOnClickPendingIntent(R.id.widget_refresh, refreshPendingIntent(context, appWidgetId))
            }

            Kind.MEDIA -> {
                val media = loadMedia(context)
                views.setTextViewText(R.id.media_title, media.title)
                views.setTextViewText(R.id.media_artist, media.artist)
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    broadcastActionPendingIntent(context, ACTION_MEDIA_PLAY_PAUSE, appWidgetId, 4),
                )
                views.setOnClickPendingIntent(
                    R.id.media_prev,
                    broadcastActionPendingIntent(context, ACTION_MEDIA_PREVIOUS, appWidgetId, 5),
                )
                views.setOnClickPendingIntent(
                    R.id.media_play,
                    broadcastActionPendingIntent(context, ACTION_MEDIA_PLAY_PAUSE, appWidgetId, 6),
                )
                views.setOnClickPendingIntent(
                    R.id.media_next,
                    broadcastActionPendingIntent(context, ACTION_MEDIA_NEXT, appWidgetId, 7),
                )
            }

            Kind.DEVICE -> {
                val device = loadDeviceInfo(context)
                views.setTextViewText(R.id.device_value, device.valueText)
                views.setTextViewText(R.id.device_line1, device.line1)
                views.setTextViewText(R.id.device_line2, device.line2)
                views.setTextViewText(R.id.device_line3, device.line3)
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    activityPendingIntent(context, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), appWidgetId, 4),
                )
            }

            Kind.POWER -> {
                val power = loadPowerInfo(context)
                views.setTextViewText(R.id.power_watts, power.wattsText)
                views.setTextViewText(R.id.power_line1, power.line1)
                views.setTextViewText(R.id.power_line2, power.line2)
                views.setTextViewText(R.id.power_line3, power.line3)
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    batterySettingsPendingIntent(context, appWidgetId),
                )
            }

            Kind.AMBIENT -> {
                val ambient = loadAmbientInfo(context)
                views.setTextViewText(R.id.ambient_lux, ambient.luxText)
                views.setTextViewText(R.id.ambient_label, ambient.labelText)
                views.setTextViewText(R.id.ambient_line, ambient.lineText)
                views.setOnClickPendingIntent(R.id.widget_root, refreshPendingIntent(context, appWidgetId))
                views.setOnClickPendingIntent(
                    R.id.widget_refresh,
                    broadcastActionPendingIntent(context, ACTION_REFRESH, appWidgetId, 8),
                )
            }

            Kind.STEPS -> {
                val steps = loadStepsInfo(context)
                views.setTextViewText(R.id.steps_value, steps.valueText)
                views.setTextViewText(R.id.steps_segments_text, steps.segmentsText)
                views.setTextViewText(R.id.steps_sub, steps.subText)
                views.setOnClickPendingIntent(R.id.widget_root, refreshPendingIntent(context, appWidgetId))
                views.setOnClickPendingIntent(
                    R.id.widget_refresh,
                    broadcastActionPendingIntent(context, ACTION_REFRESH, appWidgetId, 8),
                )
            }

            Kind.STATUS -> {
                val status = loadSystemStatus(context)
                views.setTextViewText(R.id.status_title, status.titleText)
                views.setTextViewText(R.id.status_score, status.scoreText)
                views.setTextViewText(R.id.status_line1, status.line1)
                views.setTextViewText(R.id.status_line2, status.line2)
                views.setTextViewText(R.id.status_line3, status.line3)
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    activityPendingIntent(context, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), appWidgetId, 4),
                )
                views.setOnClickPendingIntent(R.id.widget_refresh, refreshPendingIntent(context, appWidgetId))
            }

            Kind.NETWORK -> {
                val network = loadNetworkInfo(context)
                views.setTextViewText(R.id.network_type, network.typeText)
                views.setTextViewText(R.id.network_ssid, network.ssidText)
                views.setTextViewText(R.id.network_line, network.lineText)
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    activityPendingIntent(context, Intent(Settings.ACTION_WIFI_SETTINGS), appWidgetId, 4),
                )
                views.setOnClickPendingIntent(R.id.widget_refresh, refreshPendingIntent(context, appWidgetId))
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

    private fun refreshPendingIntent(context: Context, appWidgetId: Int): PendingIntent =
        broadcastActionPendingIntent(context, ACTION_REFRESH, appWidgetId, 3)

    private fun broadcastActionPendingIntent(
        context: Context,
        action: String,
        appWidgetId: Int,
        slot: Int,
    ): PendingIntent {
        val intent = Intent(context, javaClass).apply { this.action = action }
        return PendingIntent.getBroadcast(
            context,
            appWidgetId * 10 + slot,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun activityPendingIntent(
        context: Context,
        intent: Intent,
        appWidgetId: Int,
        slot: Int,
    ): PendingIntent {
        val resolved = if (intent.resolveActivity(context.packageManager) != null) {
            intent
        } else {
            Intent(Settings.ACTION_SETTINGS)
        }
        resolved.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            appWidgetId * 10 + slot,
            resolved,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_REFRESH = "app.lawnchair.livewidgets.REFRESH"
        const val ACTION_MEDIA_PLAY_PAUSE = "app.lawnchair.livewidgets.MEDIA_PLAY_PAUSE"
        const val ACTION_MEDIA_NEXT = "app.lawnchair.livewidgets.MEDIA_NEXT"
        const val ACTION_MEDIA_PREVIOUS = "app.lawnchair.livewidgets.MEDIA_PREVIOUS"
    }
}
