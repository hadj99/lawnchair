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

import android.Manifest
import android.app.ActivityManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.StatFs
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.android.launcher3.notification.NotificationListener
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/*
 * Live data sources for the 16.0.4 widget concepts. Every loader reads the
 * real device state at call time and degrades gracefully when a permission
 * or sensor is unavailable -- widgets show "--" and a hint instead of
 * invented numbers. All loaders must be called off the main thread.
 */

fun hasPermissions(context: Context, vararg permissions: String): Boolean =
    permissions.all { permission ->
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

private fun startOfDay(timeMillis: Long): Long {
    val calendar = Calendar.getInstance().apply { timeInMillis = timeMillis }
    calendar.set(Calendar.HOUR_OF_DAY, 0)
    calendar.set(Calendar.MINUTE, 0)
    calendar.set(Calendar.SECOND, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    return calendar.timeInMillis
}

// ---------------------------------------------------------------------------
// Clock
// ---------------------------------------------------------------------------

data class ClockInfo(val timeText: String, val dateText: String, val greetingText: String)

fun loadClockInfo(context: Context): ClockInfo {
    val now = System.currentTimeMillis()
    val locale = Locale.getDefault()
    val is24Hour = DateFormat.is24HourFormat(context)
    val timeText = SimpleDateFormat(if (is24Hour) "HH:mm" else "h:mm", locale).format(now)
    val dateText = SimpleDateFormat("EEEE, d MMMM", locale).format(now).uppercase(locale)
    val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    val greeting = when (hour) {
        in 0..11 -> "GOOD MORNING"
        in 12..17 -> "GOOD AFTERNOON"
        else -> "GOOD EVENING"
    }
    return ClockInfo(timeText = timeText, dateText = dateText, greetingText = greeting)
}

// ---------------------------------------------------------------------------
// Screen time (UsageStats)
// ---------------------------------------------------------------------------

data class ScreenTimeInfo(val valueText: String, val barsText: String, val subText: String)

fun loadScreenTime(context: Context): ScreenTimeInfo {
    val fallback = ScreenTimeInfo("--", "░░░░░░░", "GRANT USAGE ACCESS")
    val usageStatsManager = context.getSystemService<UsageStatsManager>() ?: return fallback
    val dayMillis = 86_400_000L
    val todayStart = startOfDay(System.currentTimeMillis())
    val minutesPerDay = runCatching {
        (0 until 7).map { dayOffset ->
            val end = todayStart - dayOffset * dayMillis + dayMillis
            val start = end - dayMillis
            foregroundMinutes(usageStatsManager, start, end.coerceAtMost(System.currentTimeMillis()))
        }
    }.getOrNull() ?: return fallback

    val todayMinutes = minutesPerDay.first()
    val maxMinutes = minutesPerDay.maxOrNull()?.toLong() ?: 0L
    val barChars = "▁▂▃▄▅▆▇█"
    val bars = minutesPerDay.reversed().joinToString("") { minutes ->
        if (maxMinutes <= 0L) {
            "░"
        } else {
            val index = (minutes.toDouble() / maxMinutes.toDouble() * (barChars.length - 1)).toInt()
            barChars[index.coerceIn(0, barChars.length - 1)].toString()
        }
    }
    return ScreenTimeInfo(
        valueText = formatDuration(todayMinutes.toLong()),
        barsText = bars,
        subText = "TODAY · LAST 7 DAYS BELOW",
    )
}

private fun foregroundMinutes(
    usageStatsManager: UsageStatsManager,
    start: Long,
    end: Long,
): Int {
    if (end <= start) return 0
    val events = usageStatsManager.queryEvents(start, end)
    val event = UsageEvents.Event()
    val starts = mutableMapOf<String, Long>()
    var totalMillis = 0L
    while (events.hasNextEvent()) {
        events.getNextEvent(event)
        when (event.eventType) {
            UsageEvents.Event.MOVE_TO_FOREGROUND -> starts[event.packageName] = event.timeStamp
            UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                val startedAt = starts.remove(event.packageName)
                if (startedAt != null) totalMillis += (event.timeStamp - startedAt).coerceAtLeast(0)
            }
        }
    }
    starts.values.forEach { startedAt -> totalMillis += (end - startedAt).coerceAtLeast(0) }
    return (totalMillis / 60_000L).toInt()
}

// ---------------------------------------------------------------------------
// Calendar schedule
// ---------------------------------------------------------------------------

data class ScheduleInfo(val lines: List<String>, val subText: String)

fun loadSchedule(context: Context): ScheduleInfo {
    val placeholder = listOf("—", "—", "—")
    if (!hasPermissions(context, Manifest.permission.READ_CALENDAR)) {
        return ScheduleInfo(placeholder, "GRANT CALENDAR PERMISSION")
    }
    val now = System.currentTimeMillis()
    val start = startOfDay(now)
    val end = start + 86_400_000L
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
        .appendPath(start.toString())
        .appendPath(end.toString())
        .build()
    val projection = arrayOf(
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.BEGIN,
    )
    val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    val titles = mutableListOf<String>()
    runCatching {
        context.contentResolver.query(uri, projection, null, null, "${CalendarContract.Instances.BEGIN} ASC")
            ?.use { cursor ->
                val titleIndex = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val beginIndex = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                while (cursor.moveToNext() && titles.size < 12) {
                    val title = cursor.getString(titleIndex).orEmpty()
                    val begin = cursor.getLong(beginIndex)
                    if (title.isNotBlank()) titles.add("${timeFormat.format(begin)}  $title")
                }
            }
    }
    return if (titles.isEmpty()) {
        ScheduleInfo(placeholder, "NO EVENTS TODAY")
    } else {
        val lines = (titles + listOf("—", "—", "—")).take(3)
        val extra = if (titles.size > 3) " · +${titles.size - 3} MORE" else ""
        ScheduleInfo(lines, "${titles.size} EVENT${if (titles.size == 1) "" else "S"} TODAY$extra")
    }
}

// ---------------------------------------------------------------------------
// Now playing (media sessions)
// ---------------------------------------------------------------------------

data class MediaInfo(
    val title: String,
    val artist: String,
    val playing: Boolean,
    val hasSession: Boolean,
)

private fun activeMediaController(context: Context) = runCatching {
    val sessionManager = context.getSystemService<MediaSessionManager>()
    val controllers = sessionManager
        ?.getActiveSessions(ComponentName(context, NotificationListener::class.java))
        .orEmpty()
    fun controllerTitle(controller: android.media.session.MediaController): String? =
        controller.metadata?.getText(MediaMetadata.METADATA_KEY_TITLE)?.toString()
            ?: controller.metadata?.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.toString()

    controllers.firstOrNull { controller ->
        controller.playbackState?.state == PlaybackState.STATE_PLAYING && !controllerTitle(controller).isNullOrBlank()
    } ?: controllers.firstOrNull { !controllerTitle(it).isNullOrBlank() }
        ?: controllers.firstOrNull()
}.getOrNull()

fun loadMedia(context: Context): MediaInfo {
    val controller = activeMediaController(context)
        ?: return MediaInfo("Nothing playing", "Play media to see it here", playing = false, hasSession = false)
    val metadata = controller.metadata
    val title = metadata?.getText(MediaMetadata.METADATA_KEY_TITLE)?.toString()
        ?: metadata?.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.toString()
        ?: "Unknown title"
    val artist = metadata?.getText(MediaMetadata.METADATA_KEY_ARTIST)?.toString()
        ?: metadata?.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.toString()
        ?: controller.packageName
    val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
    return MediaInfo(title = title, artist = artist, playing = playing, hasSession = true)
}

fun controlMedia(context: Context, control: String) {
    val controller = activeMediaController(context) ?: return
    val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
    runCatching {
        when (control) {
            "play_pause" -> if (playing) controller.transportControls.pause() else controller.transportControls.play()
            "next" -> controller.transportControls.skipToNext()
            "previous" -> controller.transportControls.skipToPrevious()
        }
    }
}

// ---------------------------------------------------------------------------
// Device overview
// ---------------------------------------------------------------------------

data class DeviceInfo(
    val valueText: String,
    val line1: String,
    val line2: String,
    val line3: String,
)

private fun memoryInfo(context: Context): Pair<Long, Long> {
    val activityManager = context.getSystemService<ActivityManager>() ?: return 0L to 0L
    val info = ActivityManager.MemoryInfo()
    activityManager.getMemoryInfo(info)
    return info.availMem to info.totalMem
}

private fun storageInfo(context: Context): Pair<Long, Long> {
    val path = context.getExternalFilesDir(null)?.path ?: context.filesDir.path
    val statFs = StatFs(path)
    return statFs.availableBytes to statFs.totalBytes
}

private fun formatGb(bytes: Long): String = "%.1f GB".format(Locale.US, bytes / 1_000_000_000.0)

fun loadDeviceInfo(context: Context): DeviceInfo {
    val (ramFree, ramTotal) = memoryInfo(context)
    val (storageFree, storageTotal) = storageInfo(context)
    val ramFreePercent = if (ramTotal > 0) (100 * ramFree / ramTotal).toInt() else 0
    val model = listOf(Build.MANUFACTURER, Build.MODEL)
        .map { it?.trim().orEmpty() }
        .filter { it.isNotEmpty() }
        .distinct()
        .joinToString(" ")
        .uppercase(Locale.getDefault())
    return DeviceInfo(
        valueText = "$ramFreePercent%",
        line1 = model.ifBlank { "THIS DEVICE" },
        line2 = "RAM ${formatGb(ramFree)} FREE · STORAGE ${formatGb(storageFree)} FREE",
        line3 = "ANDROID ${Build.VERSION.RELEASE} · ${Runtime.getRuntime().availableProcessors()} CORES" +
            " · ${formatGb(storageTotal)} TOTAL",
    )
}

// ---------------------------------------------------------------------------
// Power details
// ---------------------------------------------------------------------------

data class PowerInfo(
    val wattsText: String,
    val line1: String,
    val line2: String,
    val line3: String,
)

private fun batteryHealthLabel(health: Int): String = when (health) {
    BatteryManager.BATTERY_HEALTH_GOOD -> "GOOD"
    BatteryManager.BATTERY_HEALTH_OVERHEAT -> "OVERHEATING"
    BatteryManager.BATTERY_HEALTH_DEAD -> "DEAD"
    BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "OVER VOLTAGE"
    BatteryManager.BATTERY_HEALTH_COLD -> "TOO COLD"
    BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "FAILURE"
    else -> "UNKNOWN"
}

fun loadPowerInfo(context: Context): PowerInfo {
    val battery = readBatteryInfo(context)
    val sticky = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
    val voltageMillivolts = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
    val volts = voltageMillivolts.takeIf { it > 0 }?.let { it / 1000f }
    val health = sticky?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
        ?: BatteryManager.BATTERY_HEALTH_UNKNOWN

    val batteryManager = context.getSystemService<BatteryManager>()
    val currentMicroAmps = runCatching {
        batteryManager?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Long.MIN_VALUE
    }.getOrDefault(Long.MIN_VALUE)
    val wattsText = if (currentMicroAmps == Long.MIN_VALUE || currentMicroAmps == 0L) {
        "-- W"
    } else {
        val watts = abs(currentMicroAmps.toFloat() / 1_000_000f) * (volts ?: 3.7f)
        "%.1f W".format(Locale.US, watts)
    }

    val voltageText = volts?.let { "%.2fV".format(Locale.US, it) } ?: "--V"
    val tempText = battery.temperatureC?.let { "%.1f°C".format(Locale.US, it) } ?: "--°C"
    return PowerInfo(
        wattsText = wattsText,
        line1 = "VOLTAGE $voltageText · CELL $tempText",
        line2 = "HEALTH ${batteryHealthLabel(health)}",
        line3 = battery.statusText,
    )
}

// ---------------------------------------------------------------------------
// Ambient sensors
// ---------------------------------------------------------------------------

data class AmbientInfo(val luxText: String, val labelText: String, val lineText: String)

private fun readSensorOnce(context: Context, sensorType: Int, timeoutMs: Long): Float? {
    val sensorManager = context.getSystemService<SensorManager>() ?: return null
    val sensor = sensorManager.getDefaultSensor(sensorType) ?: return null
    var value: Float? = null
    val latch = CountDownLatch(1)
    val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            value = event.values.firstOrNull()
            latch.countDown()
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    latch.await(timeoutMs, TimeUnit.MILLISECONDS)
    sensorManager.unregisterListener(listener)
    return value
}

fun loadAmbientInfo(context: Context): AmbientInfo {
    val lux = readSensorOnce(context, Sensor.TYPE_LIGHT, 700)
    if (lux == null) {
        return AmbientInfo("-- lx", "NO LIGHT SENSOR", "AMBIENT SENSORS UNAVAILABLE")
    }
    val label = when {
        lux < 10 -> "DARK"
        lux < 100 -> "DIM LIGHT"
        lux < 1000 -> "INDOOR LIGHT"
        else -> "BRIGHT LIGHT"
    }
    val humidity = readSensorOnce(context, Sensor.TYPE_RELATIVE_HUMIDITY, 400)
    val pressure = if (humidity == null) readSensorOnce(context, Sensor.TYPE_PRESSURE, 400) else null
    val line = when {
        humidity != null -> "HUMIDITY ${humidity.toInt()}%"
        pressure != null -> "PRESSURE ${pressure.toInt()} hPa"
        else -> "LIGHT SENSOR LIVE"
    }
    return AmbientInfo(luxText = "${lux.toInt()} lx", labelText = label, lineText = line)
}

// ---------------------------------------------------------------------------
// Steps (motion sensor)
// ---------------------------------------------------------------------------

data class StepsInfo(val valueText: String, val segmentsText: String, val subText: String)

fun loadStepsInfo(context: Context): StepsInfo {
    val emptySegments = "░░░░░░░░░░"
    if (!hasPermissions(context, Manifest.permission.ACTIVITY_RECOGNITION)) {
        return StepsInfo("--", emptySegments, "GRANT ACTIVITY PERMISSION")
    }
    val counter = readSensorOnce(context, Sensor.TYPE_STEP_COUNTER, 700)
        ?: return StepsInfo("--", emptySegments, "NO STEP SENSOR")
    val dayKey = SimpleDateFormat("yyyyMMdd", Locale.US).format(System.currentTimeMillis())
    val prefs = context.getSharedPreferences("widget2_steps", Context.MODE_PRIVATE)
    val baselineKey = "baseline_$dayKey"
    var baseline = prefs.getFloat(baselineKey, -1f)
    if (baseline < 0f || counter < baseline) {
        baseline = counter
        prefs.edit().putFloat(baselineKey, baseline).apply()
    }
    val steps = (counter - baseline).toInt().coerceAtLeast(0)
    val goal = 8000
    val filled = (steps * 10 / goal).coerceIn(0, 10)
    return StepsInfo(
        valueText = "%,d".format(Locale.US, steps),
        segmentsText = "█".repeat(filled) + "░".repeat(10 - filled),
        subText = "STEPS TODAY · GOAL 8,000",
    )
}

// ---------------------------------------------------------------------------
// Network
// ---------------------------------------------------------------------------

data class NetworkInfo(val typeText: String, val ssidText: String, val lineText: String)

fun loadNetworkInfo(context: Context): NetworkInfo {
    val connectivityManager = context.getSystemService<ConnectivityManager>()
    val network = runCatching { connectivityManager?.activeNetwork }.getOrNull()
    val capabilities = network?.let { runCatching { connectivityManager?.getNetworkCapabilities(it) }.getOrNull() }
    val typeText = when {
        capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "WI-FI"
        capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "MOBILE"
        network != null -> "CONNECTED"
        else -> "OFFLINE"
    }

    val wifiManager = context.applicationContext.getSystemService<WifiManager>()
    @Suppress("DEPRECATION")
    val wifiInfo = runCatching { wifiManager?.connectionInfo }.getOrNull()
    val rawSsid = wifiInfo?.ssid?.trim('"')
    val ssidText = when {
        typeText != "WI-FI" -> typeText
        rawSsid.isNullOrBlank() || rawSsid == "<unknown ssid>" -> "WI-FI NETWORK"
        else -> rawSsid
    }

    val lineText = when (typeText) {
        "WI-FI" -> {
            val level = wifiInfo?.let { WifiManager.calculateSignalLevel(it.rssi, 5) } ?: -1
            if (level >= 0) "SIGNAL ${level + 1}/5 · CONNECTED" else "CONNECTED"
        }

        "MOBILE" -> {
            @Suppress("DEPRECATION")
            val kbps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                capabilities?.downstreamBandwidthKbps ?: 0
            } else {
                0
            }
            if (kbps > 0) "DOWNLINK $kbps KBPS" else "MOBILE DATA"
        }

        else -> typeText
    }
    return NetworkInfo(typeText = typeText, ssidText = ssidText, lineText = lineText)
}

// ---------------------------------------------------------------------------
// System status score (battery + storage + RAM)
// ---------------------------------------------------------------------------

data class SystemStatusInfo(
    val titleText: String,
    val scoreText: String,
    val line1: String,
    val line2: String,
    val line3: String,
)

fun loadSystemStatus(context: Context): SystemStatusInfo {
    val battery = readBatteryInfo(context)
    val sticky = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
    val health = sticky?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
        ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
    val healthScore = when (health) {
        BatteryManager.BATTERY_HEALTH_GOOD -> 92
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> 35
        BatteryManager.BATTERY_HEALTH_DEAD -> 10
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> 40
        BatteryManager.BATTERY_HEALTH_COLD -> 55
        else -> 70
    }
    val (storageFree, storageTotal) = storageInfo(context)
    val storageScore = if (storageTotal > 0) (100 * storageFree / storageTotal).toInt() else 0
    val (ramFree, ramTotal) = memoryInfo(context)
    val ramScore = if (ramTotal > 0) (100 * ramFree / ramTotal).toInt() else 0
    val score = ((healthScore + storageScore + ramScore) / 3).coerceIn(0, 100)
    val title = when {
        score >= 85 -> "ALL SYSTEMS"
        score >= 60 -> "MOSTLY READY"
        score >= 40 -> "CHECK DEVICE"
        else -> "ATTENTION"
    }
    val tempText = battery.temperatureC?.let { "%.1f°C".format(Locale.US, it) } ?: "--°C"
    return SystemStatusInfo(
        titleText = title,
        scoreText = "$score% HEALTH",
        line1 = "BATTERY ${battery.levelText} · ${batteryHealthLabel(health)}",
        line2 = "STORAGE $storageScore% FREE · RAM $ramScore% FREE",
        line3 = "CELL TEMP $tempText",
    )
}
