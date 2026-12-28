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
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import app.lawnchair.features.AstroCore
import app.lawnchair.features.UsageCore
import app.lawnchair.livewidgets.loadWeather
import app.lawnchair.livewidgets.nextRainText
import app.lawnchair.livewidgets.useFahrenheit
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import app.lawnchair.smartspace.model.SmartspaceAction
import app.lawnchair.smartspace.model.SmartspaceScores
import app.lawnchair.smartspace.model.SmartspaceTarget
import app.lawnchair.ui.preferences.PreferenceActivity
import app.lawnchair.ui.preferences.navigation.SmartFeatures
import app.lawnchair.util.broadcastReceiverFlow
import app.lawnchair.util.createTextBitmap
import com.android.launcher3.R
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

private fun Context.glancePrefs(): PreferenceManager2 = PreferenceManager2.getInstance(this)

private fun drawableToBitmap(drawable: Drawable): Bitmap {
    val size = 96
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, size, size)
    drawable.draw(canvas)
    return bitmap
}

private fun appIconBitmap(context: Context, packageName: String): Bitmap? = runCatching {
    drawableToBitmap(context.packageManager.getApplicationIcon(packageName))
}.getOrNull()

private val WEATHER_APP_PACKAGES = listOf(
    "com.accuweather.android",
    "com.wunderground.android.weather",
    "com.sec.android.weather",
    "com.google.android.apps.weather",
)

private fun weatherTapIntent(context: Context, tapTarget: String, latitude: Double, longitude: Double): Intent {
    val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/en/$latitude,$longitude"))
    if (tapTarget != "app") return browserIntent
    val launchIntent = WEATHER_APP_PACKAGES.firstNotNullOfOrNull {
        context.packageManager.getLaunchIntentForPackage(it)
    }
    return launchIntent ?: browserIntent
}

/**
 * Native At-a-Glance replacements (#4): weather, next calendar event and a
 * weekly usage digest — computed on-device instead of scraping the Google
 * app's Smartspace widget layout. Additional native providers (sunset,
 * alarm, focus, steps, rain) follow the same pattern and are each gated by
 * their own preference in PreferenceManager2.
 */
class NativeWeatherProvider(context: Context) :
    SmartspaceDataSource(
        context,
        R.string.smartspace_native_weather,
        { smartspaceNativeWeather },
    ) {

    private val prefs2 get() = context.glancePrefs()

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
        val detailSuffix = if (prefs2.smartspaceWeatherDetail.firstCached() == "detailed") {
            buildString {
                val highLow = weather.highLowText(fahrenheit)
                if (highLow.isNotEmpty()) append(" · ").append(highLow)
                weather.feelsLikeC?.let { feels ->
                    val feelsText = if (fahrenheit) {
                        "${(feels * 9.0 / 5.0 + 32.0).toInt()}°"
                    } else {
                        "${feels.toInt()}°"
                    }
                    append(" · ").append(feelsText)
                }
                if (weather.humidityPercent >= 0) {
                    append(" · ").append(weather.humidityPercent).append("%")
                }
                weather.windKmh?.let { wind ->
                    append(" · ").append(wind.toInt()).append(" km/h")
                }
            }
        } else {
            ""
        }
        val intent = weatherTapIntent(
            context,
            prefs2.smartspaceWeatherTapTarget.firstCached(),
            weather.latitude,
            weather.longitude,
        )
        return SmartspaceTarget(
            id = "nativeWeather",
            headerAction = SmartspaceAction(
                id = "nativeWeatherAction",
                icon = Icon.createWithBitmap(createTextBitmap(context, glyph)),
                title = "",
                subtitle = "${weather.displayTemp(fahrenheit)} ${weather.conditionText}$sunset$detailSuffix",
                intent = intent,
            ),
            score = SmartspaceScores.SCORE_WEATHER + prefs2.smartspaceWeatherPriority.firstCached(),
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

    private val prefs2 get() = context.glancePrefs()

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
        val leadMinutes = prefs2.smartspaceCalendarLeadMinutes.firstCached()
        if (leadMinutes > 0 && begin - now > leadMinutes * 60_000L) return null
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
        val icon = if (prefs2.smartspaceRealIcons.firstCached()) {
            val packageName = context.packageManager
                .resolveActivity(Intent(Intent.ACTION_VIEW, eventUri), 0)?.activityInfo?.packageName
            packageName?.let { appIconBitmap(context, it) }?.let { Icon.createWithBitmap(it) }
                ?: Icon.createWithBitmap(createTextBitmap(context, "◷"))
        } else {
            Icon.createWithBitmap(createTextBitmap(context, "◷"))
        }
        return SmartspaceTarget(
            id = "nextEvent-$eventId",
            headerAction = SmartspaceAction(
                id = "nextEventAction-$eventId",
                icon = icon,
                title = eventTitle,
                subtitle = subtitle,
                intent = Intent(Intent.ACTION_VIEW, eventUri),
            ),
            score = (
                if (begin - now in 0..30 * 60_000L) {
                    SmartspaceScores.SCORE_NEXT_EVENT_SOON
                } else {
                    SmartspaceScores.SCORE_CALENDAR
                }
                ) + prefs2.smartspaceCalendarPriority.firstCached(),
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

    private val prefs2 get() = context.glancePrefs()

    @Volatile private var cachedTarget: SmartspaceTarget? = null

    @Volatile private var lastComputeAtMs = 0L

    @Volatile private var cachedPriorityOffset = Int.MIN_VALUE

    override val internalTargets = broadcastReceiverFlow(
        context,
        IntentFilter(Intent.ACTION_TIME_TICK),
    )
        .onStart { emit(Intent()) }
        .map { listOfNotNull(buildTarget()) }
        .flowOn(Dispatchers.IO)

    private fun buildTarget(): SmartspaceTarget? {
        val priorityOffset = prefs2.smartspaceUsagePriority.firstCached()
        val nowMs = System.currentTimeMillis()
        cachedTarget?.let { cached ->
            if (priorityOffset == cachedPriorityOffset && nowMs - lastComputeAtMs < THROTTLE_MS) {
                return cached
            }
        }
        if (!UsageCore.hasUsageAccess(context)) return null
        val week = UsageCore.minutesMapSinceDays(context, 7)
        if (week.isEmpty()) return null
        val totalMinutes = week.values.sum()
        val top = week.maxByOrNull { it.value } ?: return null
        val topLabel = runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(top.key, 0)).toString()
        }.getOrDefault(top.key)
        val subtitle = "${UsageCore.formatMinutes(totalMinutes)} · $topLabel ${UsageCore.formatMinutes(top.value)}"
        val icon = if (prefs2.smartspaceRealIcons.firstCached()) {
            appIconBitmap(context, top.key)?.let { Icon.createWithBitmap(it) }
                ?: Icon.createWithResource(context, R.drawable.ic_recent)
        } else {
            Icon.createWithResource(context, R.drawable.ic_recent)
        }
        val target = SmartspaceTarget(
            id = "usageDigest",
            headerAction = SmartspaceAction(
                id = "usageDigestAction",
                icon = icon,
                title = context.getString(R.string.usage_digest_title),
                subtitle = subtitle,
                intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
            ),
            score = SmartspaceScores.SCORE_USAGE_DIGEST + priorityOffset,
            featureType = SmartspaceTarget.FeatureType.FEATURE_TIPS,
        )
        cachedTarget = target
        cachedPriorityOffset = priorityOffset
        lastComputeAtMs = nowMs
        return target
    }

    companion object {
        private const val THROTTLE_MS = 60 * 60 * 1000L
    }
}

private data class SunMoonSlot(val titleRes: Int, val minutesText: String, val diffMinutes: Int, val glyph: String)

class SunsetSunriseProvider(context: Context) :
    SmartspaceDataSource(
        context,
        R.string.smartspace_native_sunset,
        { smartspaceNativeSunset },
    ) {

    private val prefs2 get() = context.glancePrefs()

    override val internalTargets = broadcastReceiverFlow(
        context,
        IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        },
    )
        .onStart { emit(Intent()) }
        .map { listOfNotNull(buildTarget()) }
        .flowOn(Dispatchers.IO)

    private fun buildTarget(): SmartspaceTarget? {
        val (latitude, longitude) = AstroCore.currentLocation(context)
        val calendar = Calendar.getInstance()
        val info = AstroCore.sunMoonInfo(latitude, longitude, calendar)
        val nowMinutes = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        val tomorrowSunrise = {
            val tomorrow = (calendar.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
            val tomorrowInfo = AstroCore.sunMoonInfo(latitude, longitude, tomorrow)
            if (tomorrowInfo.sunriseMinutes >= 0) {
                SunMoonSlot(
                    titleRes = R.string.smartspace_sunrise_title,
                    minutesText = tomorrowInfo.sunriseText(),
                    diffMinutes = (1440 - nowMinutes) + tomorrowInfo.sunriseMinutes,
                    glyph = "☾",
                )
            } else {
                null
            }
        }
        val slot = when {
            info.sunriseMinutes >= 0 && nowMinutes < info.sunriseMinutes -> SunMoonSlot(
                titleRes = R.string.smartspace_sunrise_title,
                minutesText = info.sunriseText(),
                diffMinutes = info.sunriseMinutes - nowMinutes,
                glyph = "☾",
            )

            info.sunsetMinutes >= 0 && nowMinutes < info.sunsetMinutes -> SunMoonSlot(
                titleRes = R.string.smartspace_sunset_title,
                minutesText = info.sunsetText(),
                diffMinutes = info.sunsetMinutes - nowMinutes,
                glyph = "☀",
            )

            else -> tomorrowSunrise()
        } ?: return null
        val soon = slot.diffMinutes <= 30
        return SmartspaceTarget(
            id = "sunsetSunrise",
            headerAction = SmartspaceAction(
                id = "sunsetSunriseAction",
                icon = Icon.createWithBitmap(createTextBitmap(context, slot.glyph)),
                title = context.getString(slot.titleRes),
                subtitle = context.getString(
                    R.string.smartspace_in_x,
                    slot.minutesText,
                    UsageCore.formatMinutes(slot.diffMinutes.toLong()),
                ),
                intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/en/$latitude,$longitude")),
            ),
            score = (if (soon) SmartspaceScores.SCORE_SUNSET_SOON else SmartspaceScores.SCORE_SUNSET) +
                prefs2.smartspaceSunsetPriority.firstCached(),
            featureType = SmartspaceTarget.FeatureType.FEATURE_UNDEFINED,
        )
    }
}

class NextAlarmProvider(context: Context) :
    SmartspaceDataSource(
        context,
        R.string.smartspace_native_alarm,
        { smartspaceNativeAlarm },
    ) {

    private val prefs2 get() = context.glancePrefs()

    override val internalTargets = broadcastReceiverFlow(
        context,
        IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
        },
    )
        .onStart { emit(Intent()) }
        .map { listOfNotNull(buildTarget()) }
        .flowOn(Dispatchers.IO)

    private fun buildTarget(): SmartspaceTarget? {
        val triggerTime = nextAlarmTriggerTime() ?: return null
        val now = System.currentTimeMillis()
        val diffMinutes = ((triggerTime - now).coerceAtLeast(0L)) / 60_000L
        val timeText = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
            .format(java.util.Date(triggerTime))
        return SmartspaceTarget(
            id = "nextAlarm",
            headerAction = SmartspaceAction(
                id = "nextAlarmAction",
                icon = Icon.createWithResource(context, android.R.drawable.ic_lock_idle_alarm),
                title = context.getString(R.string.smartspace_alarm_title),
                subtitle = context.getString(
                    R.string.smartspace_in_x,
                    timeText,
                    UsageCore.formatMinutes(diffMinutes),
                ),
                intent = Intent(AlarmClock.ACTION_SHOW_ALARMS),
            ),
            score = SmartspaceScores.SCORE_ALARM + prefs2.smartspaceAlarmPriority.firstCached(),
            featureType = SmartspaceTarget.FeatureType.FEATURE_UPCOMING_ALARM,
        )
    }

    private fun nextAlarmTriggerTime(): Long? {
        val alarmManager = context.getSystemService<AlarmManager>()
        val fromManager = runCatching { alarmManager?.nextAlarmClock?.triggerTime }.getOrNull()
        if (fromManager != null && fromManager > 0) return fromManager
        return deskClockTriggerTime()
    }

    private fun deskClockTriggerTime(): Long? = runCatching {
        val uri = Uri.parse("content://com.android.deskclock/alarm")
        context.contentResolver.query(
            uri,
            arrayOf("hour", "minutes", "enabled"),
            "enabled=1",
            null,
            "hour ASC, minutes ASC",
        )?.use { cursor ->
            val now = Calendar.getInstance()
            var best: Long? = null
            while (cursor.moveToNext()) {
                val candidate = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, cursor.getInt(0))
                    set(Calendar.MINUTE, cursor.getInt(1))
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    if (timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR, 1)
                }
                val currentBest = best
                if (currentBest == null || candidate.timeInMillis < currentBest) {
                    best = candidate.timeInMillis
                }
            }
            best
        }
    }.getOrNull()
}

class FocusBudgetProvider(context: Context) :
    SmartspaceDataSource(
        context,
        R.string.smartspace_native_focus,
        { smartspaceNativeFocus },
    ) {

    private val prefs2 get() = context.glancePrefs()

    override suspend fun requiresSetup(): Boolean = !UsageCore.hasUsageAccess(context)

    override suspend fun startSetup(activity: Activity) {
        activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    override val internalTargets = broadcastReceiverFlow(
        context,
        IntentFilter(Intent.ACTION_TIME_TICK),
    )
        .onStart { emit(Intent()) }
        .map { listOfNotNull(buildTarget()) }
        .flowOn(Dispatchers.IO)

    private fun buildTarget(): SmartspaceTarget? {
        if (!UsageCore.hasUsageAccess(context)) return null
        val budget = prefs2.focusDailyBudgetMinutes.firstCached().toLong()
        if (budget <= 0) return null
        val configured = prefs2.focusDistractorPackages.firstCached()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val today = UsageCore.todayMinutesMap(context)
        val candidates = if (configured.isNotEmpty()) configured else today.keys.toList()
        val topPackage = candidates.maxByOrNull { today[it] ?: 0L } ?: return null
        val minutes = today[topPackage] ?: 0L
        if (minutes < budget) return null
        val topLabel = runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(topPackage, 0)).toString()
        }.getOrDefault(topPackage)
        val icon = appIconBitmap(context, topPackage)?.let { Icon.createWithBitmap(it) }
            ?: Icon.createWithResource(context, R.drawable.ic_recent)
        return SmartspaceTarget(
            id = "focusBudget-$topPackage",
            headerAction = SmartspaceAction(
                id = "focusBudgetAction-$topPackage",
                icon = icon,
                title = context.getString(R.string.smartspace_focus_title),
                subtitle = "$topLabel · ${UsageCore.formatMinutes(minutes)} · " +
                    context.getString(
                        R.string.smartspace_focus_over,
                        UsageCore.formatMinutes(minutes - budget),
                    ),
                intent = PreferenceActivity.createIntent(context, SmartFeatures),
            ),
            score = SmartspaceScores.SCORE_FOCUS_BUDGET + prefs2.smartspaceFocusPriority.firstCached(),
            featureType = SmartspaceTarget.FeatureType.FEATURE_TIPS,
        )
    }
}

class StepsProvider(context: Context) :
    SmartspaceDataSource(
        context,
        R.string.smartspace_native_steps,
        { smartspaceNativeSteps },
    ) {

    private val prefs2 get() = context.glancePrefs()
    private val sensorManager = context.getSystemService<SensorManager>()
    private val stepSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)

    @Volatile private var latestStepValue: Float = -1f

    @Volatile private var listenerRegistered = false

    private val stepListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            latestStepValue = event.values.firstOrNull() ?: -1f
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    override suspend fun requiresSetup(): Boolean = requiresPermissionsMissing()

    override suspend fun startSetup(activity: Activity) {
        ActivityCompat.requestPermissions(
            activity,
            arrayOf(Manifest.permission.ACTIVITY_RECOGNITION),
            REQUEST_CODE,
        )
    }

    override val internalTargets = broadcastReceiverFlow(
        context,
        IntentFilter(Intent.ACTION_TIME_TICK),
    )
        .onStart { emit(Intent()) }
        .map { listOfNotNull(buildTarget()) }
        .flowOn(Dispatchers.IO)

    private fun ensureListenerRegistered() {
        if (listenerRegistered || stepSensor == null) return
        runCatching {
            val registered = sensorManager?.registerListener(
                stepListener,
                stepSensor,
                SensorManager.SENSOR_DELAY_NORMAL,
                Handler(Looper.getMainLooper()),
            ) ?: false
            if (registered) listenerRegistered = true
        }
    }

    private fun buildTarget(): SmartspaceTarget? {
        if (requiresPermissionsMissing()) return null
        ensureListenerRegistered()
        val sensorValue = latestStepValue
        if (sensorValue < 0f || stepSensor == null) return null
        val stepsToday = stepsToday(sensorValue)
        val goal = prefs2.smartspaceStepsGoal.firstCached()
        val numberFormat = NumberFormat.getInstance(Locale.getDefault())
        val reached = goal > 0 && stepsToday >= goal
        return SmartspaceTarget(
            id = "stepsToday",
            headerAction = SmartspaceAction(
                id = "stepsTodayAction",
                icon = Icon.createWithBitmap(createTextBitmap(context, "👟")),
                title = context.getString(R.string.smartspace_steps_title),
                subtitle = context.getString(
                    R.string.smartspace_steps_of_goal,
                    numberFormat.format(stepsToday),
                    numberFormat.format(goal),
                ),
                intent = fitnessIntent(),
            ),
            score = (if (reached) SmartspaceScores.SCORE_STEPS_GOAL else SmartspaceScores.SCORE_STEPS) +
                prefs2.smartspaceStepsPriority.firstCached(),
            featureType = SmartspaceTarget.FeatureType.FEATURE_STEP_COUNTING,
        )
    }

    private fun stepsToday(sensorValue: Float): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
        val storedDay = prefs.getString(KEY_DAY, null)
        var baseline = prefs.getFloat(KEY_BASELINE, -1f)
        if (storedDay != today || baseline < 0f || sensorValue < baseline) {
            baseline = sensorValue
            prefs.edit()
                .putString(KEY_DAY, today)
                .putFloat(KEY_BASELINE, baseline)
                .apply()
        }
        return (sensorValue - baseline).toLong().coerceAtLeast(0L)
    }

    private fun fitnessIntent(): Intent {
        val launchIntent = FITNESS_PACKAGES.firstNotNullOfOrNull {
            context.packageManager.getLaunchIntentForPackage(it)
        }
        return launchIntent ?: PreferenceActivity.createIntent(context, SmartFeatures)
    }

    private fun requiresPermissionsMissing(): Boolean = ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) !=
        PackageManager.PERMISSION_GRANTED

    companion object {
        private const val REQUEST_CODE = 4243
        private const val PREFS_NAME = "smartspace_steps"
        private const val KEY_DAY = "day"
        private const val KEY_BASELINE = "baseline"
        private val FITNESS_PACKAGES = listOf(
            "com.google.android.apps.fitness",
            "com.sec.android.app.shealth",
            "com.mi.health",
            "com.huawei.health",
        )
    }
}

class RainSoonProvider(context: Context) :
    SmartspaceDataSource(
        context,
        R.string.smartspace_native_rain_soon,
        { smartspaceNativeRainSoon },
    ) {

    private val prefs2 get() = context.glancePrefs()

    override val internalTargets = broadcastReceiverFlow(
        context,
        IntentFilter(Intent.ACTION_TIME_TICK),
    )
        .onStart { emit(Intent()) }
        .map { listOfNotNull(buildTarget()) }
        .flowOn(Dispatchers.IO)

    private fun buildTarget(): SmartspaceTarget? {
        val rainText = nextRainText(context) ?: return null
        val (latitude, longitude) = AstroCore.currentLocation(context)
        return SmartspaceTarget(
            id = "rainSoon",
            headerAction = SmartspaceAction(
                id = "rainSoonAction",
                icon = Icon.createWithBitmap(createTextBitmap(context, "☔")),
                title = context.getString(R.string.smartspace_rain_title),
                subtitle = rainText,
                intent = weatherTapIntent(
                    context,
                    prefs2.smartspaceWeatherTapTarget.firstCached(),
                    latitude,
                    longitude,
                ),
            ),
            score = SmartspaceScores.SCORE_RAIN_SOON + prefs2.smartspaceRainPriority.firstCached(),
            featureType = SmartspaceTarget.FeatureType.FEATURE_WEATHER_ALERT,
        )
    }
}
