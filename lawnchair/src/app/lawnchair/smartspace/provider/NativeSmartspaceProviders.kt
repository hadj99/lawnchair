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

package app.lawnchair.smartspace.provider

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.provider.CalendarContract
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import app.lawnchair.features.AstroCore
import app.lawnchair.features.UsageCore
import app.lawnchair.livewidgets.loadWeather
import app.lawnchair.livewidgets.useFahrenheit
import app.lawnchair.smartspace.model.SmartspaceAction
import app.lawnchair.smartspace.model.SmartspaceScores
import app.lawnchair.smartspace.model.SmartspaceTarget
import app.lawnchair.util.broadcastReceiverFlow
import app.lawnchair.util.createTextBitmap
import com.android.launcher3.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/**
 * Native At-a-Glance replacements (#4): weather, next calendar event and a
 * weekly usage digest — computed on-device instead of scraping the Google
 * app's Smartspace widget layout.
 */
class NativeWeatherProvider(context: Context) :
    SmartspaceDataSource(
        context,
        R.string.smartspace_native_weather,
        { smartspaceNativeWeather },
    ) {

    override val internalTargets = broadcastReceiverFlow(
        context,
        IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        },
    )
        .onStart { emit(Intent()) }
        .map { listOfNotNull(buildTarget()) }
        .flowOn(Dispatchers.IO)

    private fun buildTarget(): SmartspaceTarget? {
        val weather = runCatching { loadWeather(context) }.getOrNull() ?: return null
        if (weather.tempC == null) return null
        val fahrenheit = useFahrenheit(context)
        val isDay = !AstroCore.isNight(context)
        val glyph = weatherGlyph(weather.conditionCode, isDay)
        val sunset = if (weather.sunsetEpochSec > 0) {
            val time = SimpleDateFormat("HH:mm", Locale.getDefault())
                .format(java.util.Date(weather.sunsetEpochSec * 1000))
            " · ↓ $time"
        } else {
            ""
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/en/${weather.latitude},${weather.longitude}"))
        return SmartspaceTarget(
            id = "nativeWeather",
            headerAction = SmartspaceAction(
                id = "nativeWeatherAction",
                icon = Icon.createWithBitmap(createTextBitmap(context, glyph)),
                title = "",
                subtitle = "${weather.displayTemp(fahrenheit)} ${weather.conditionText}$sunset",
                intent = intent,
            ),
            score = SmartspaceScores.SCORE_WEATHER,
            featureType = SmartspaceTarget.FeatureType.FEATURE_WEATHER,
        )
    }

    private fun weatherGlyph(code: Int, isDay: Boolean): String = when (code) {
        0, 1 -> if (isDay) "☀" else "☾"
        2 -> if (isDay) "⛅" else "☁"
        3, 45, 48 -> "☁"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "☔"
        71, 73, 75, 77, 85, 86 -> "❄"
        95, 96, 99 -> "⛈"
        else -> "☁"
    }
}

class NextEventProvider(context: Context) :
    SmartspaceDataSource(
        context,
        R.string.smartspace_native_calendar,
        { smartspaceNativeCalendar },
    ) {

    override suspend fun requiresSetup(): Boolean = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) !=
        PackageManager.PERMISSION_GRANTED

    override suspend fun startSetup(activity: Activity) {
        ActivityCompat.requestPermissions(
            activity,
            arrayOf(Manifest.permission.READ_CALENDAR),
            REQUEST_CODE,
        )
    }

    override val internalTargets = broadcastReceiverFlow(
        context,
        IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        },
    )
        .onStart { emit(Intent()) }
        .map { listOfNotNull(buildTarget()) }
        .flowOn(Dispatchers.IO)

    private fun buildTarget(): SmartspaceTarget? {
        if (requiresPermissionsMissing()) return null
        val now = System.currentTimeMillis()
        val until = now + 14 * 24 * 60 * 60 * 1000L
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(now.toString())
            .appendPath(until.toString())
            .build()
        val projection = arrayOf(
            CalendarContract.Instances._ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.EVENT_LOCATION,
        )
        var title: String? = null
        var begin = 0L
        var end = 0L
        var location: String? = null
        var eventId = 0L
        runCatching {
            context.contentResolver.query(uri, projection, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { cursor ->
                if (cursor.moveToFirst()) {
                    eventId = cursor.getLong(0)
                    title = cursor.getString(1)
                    begin = cursor.getLong(2)
                    end = cursor.getLong(3)
                    location = cursor.getString(4)
                }
            }
        }
        val eventTitle = title?.takeIf { it.isNotBlank() } ?: return null
        val subtitle = buildString {
            val diffMinutes = ((begin - now).coerceAtLeast(0L)) / 60_000L
            if (begin <= now && end > now) {
                append("Now · ends ")
                append(SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(end)))
            } else {
                append("in ")
                append(UsageCore.formatMinutes(diffMinutes))
            }
            if (!location.isNullOrBlank()) append(" · ").append(location)
        }
        val eventUri = Uri.withAppendedPath(CalendarContract.Events.CONTENT_URI, eventId.toString())
        return SmartspaceTarget(
            id = "nextEvent-$eventId",
            headerAction = SmartspaceAction(
                id = "nextEventAction-$eventId",
                icon = Icon.createWithBitmap(createTextBitmap(context, "◷")),
                title = eventTitle,
                subtitle = subtitle,
                intent = Intent(Intent.ACTION_VIEW, eventUri),
            ),
            score = if (begin - now in 0..30 * 60_000L) SmartspaceScores.SCORE_NEXT_EVENT_SOON else SmartspaceScores.SCORE_CALENDAR,
            featureType = SmartspaceTarget.FeatureType.FEATURE_CALENDAR,
        )
    }

    private fun requiresPermissionsMissing(): Boolean = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) !=
        PackageManager.PERMISSION_GRANTED

    companion object {
        private const val REQUEST_CODE = 4242
    }
}

class UsageDigestProvider(context: Context) :
    SmartspaceDataSource(
        context,
        R.string.usage_badges_weekly_digest,
        { usageBadgesWeeklyDigest },
    ) {

    override val internalTargets = broadcastReceiverFlow(
        context,
        IntentFilter(Intent.ACTION_TIME_TICK),
    )
        .onStart { emit(Intent()) }
        .map { listOfNotNull(buildTarget()) }
        .flowOn(Dispatchers.IO)

    private fun buildTarget(): SmartspaceTarget? {
        if (!UsageCore.hasUsageAccess(context)) return null
        val week = UsageCore.minutesMapSinceDays(context, 7)
        if (week.isEmpty()) return null
        val totalMinutes = week.values.sum()
        val top = week.maxByOrNull { it.value } ?: return null
        val topLabel = runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(top.key, 0)).toString()
        }.getOrDefault(top.key)
        val calendar = Calendar.getInstance()
        val subtitle = "${UsageCore.formatMinutes(totalMinutes)} · $topLabel ${UsageCore.formatMinutes(top.value)}"
        return SmartspaceTarget(
            id = "usageDigest",
            headerAction = SmartspaceAction(
                id = "usageDigestAction",
                icon = Icon.createWithResource(context, R.drawable.ic_recent),
                title = context.getString(R.string.usage_digest_title),
                subtitle = subtitle,
                intent = Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS),
            ),
            score = SmartspaceScores.SCORE_USAGE_DIGEST,
            featureType = SmartspaceTarget.FeatureType.FEATURE_TIPS,
        )
    }
}
