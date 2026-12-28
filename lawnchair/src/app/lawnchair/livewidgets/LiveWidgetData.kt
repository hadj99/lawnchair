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
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import app.lawnchair.preferences2.PreferenceManager2
import com.android.launcher3.Utilities
import com.patrykmichalik.opto.core.firstBlocking
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs
import org.json.JSONObject

/** Live device battery state, read fresh from the system on every widget update. */
data class BatteryInfo(
    /** Charge percentage 0–100, or -1 when the system did not report one. */
    val level: Int,
    val charging: Boolean,
    val full: Boolean,
    val plugged: Boolean,
    /** Minutes until full while charging, or -1 when unknown. */
    val chargeEtaMinutes: Long,
    /** Battery temperature in Celsius, or null when unavailable. */
    val temperatureC: Float?,
) {
    val levelText: String get() = if (level < 0) "--%" else "$level%"

    val statusText: String
        get() = when {
            full || level == 100 -> "FULL"
            charging && chargeEtaMinutes > 0 -> "CHARGING · FULL IN ${formatDuration(chargeEtaMinutes)}"
            charging -> "CHARGING"
            plugged -> "PLUGGED IN"
            else -> "DISCHARGING"
        }

    /** Ten-block dot-matrix style meter, e.g. "████░░░░░░" at 40%. */
    val segmentsText: String
        get() {
            val filled = if (level < 0) 0 else ((level + 5) / 10).coerceIn(0, 10)
            return "█".repeat(filled) + "░".repeat(10 - filled)
        }

    val temperatureText: String
        get() = temperatureC?.let { "CELL TEMP %.1f°C".format(Locale.US, it) } ?: "CELL TEMP --°C"
}

fun formatDuration(totalMinutes: Long): String {
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}H ${minutes}M" else "${minutes}M"
}

fun readBatteryInfo(context: Context): BatteryInfo {
    val batteryManager = context.getSystemService<BatteryManager>()
    // The sticky ACTION_BATTERY_CHANGED intent always carries the current level,
    // so the widget shows the real percentage (40 shows 40, 30 shows 30, ...).
    val sticky = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()

    var level = -1
    if (sticky != null) {
        val rawLevel = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (rawLevel >= 0 && scale > 0) level = (100f * rawLevel / scale).toInt()
    }
    if (level < 0) {
        level = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 } ?: -1
    }

    val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        ?: BatteryManager.BATTERY_STATUS_UNKNOWN
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING
    val full = status == BatteryManager.BATTERY_STATUS_FULL
    val plugged = (sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    val temperatureExtra = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        ?.takeIf { it != Int.MIN_VALUE }

    val etaMinutes = if (charging && Utilities.ATLEAST_P) {
        runCatching { batteryManager?.computeChargeTimeRemaining() ?: -1L }.getOrDefault(-1L)
    } else {
        -1L
    }

    return BatteryInfo(
        level = level,
        charging = charging,
        full = full,
        plugged = plugged,
        chargeEtaMinutes = etaMinutes,
        temperatureC = temperatureExtra?.let { it / 10f },
    )
}

/** Weather for the device's real location. Temperatures are stored in Celsius. */
data class WeatherInfo(
    val tempC: Double?,
    val conditionCode: Int,
    val city: String,
    val highC: Double?,
    val lowC: Double?,
    val latitude: Double,
    val longitude: Double,
    /** Epoch seconds; 0 when the forecast did not include them. */
    val sunriseEpochSec: Long = 0,
    val sunsetEpochSec: Long = 0,
    val feelsLikeC: Double? = null,
    val humidityPercent: Int = -1,
    val windKmh: Double? = null,
) {
    fun displayTemp(fahrenheit: Boolean): String {
        val value = tempC ?: return "--°"
        val converted = if (fahrenheit) value * 9.0 / 5.0 + 32.0 else value
        return "${converted.toInt()}°"
    }

    fun highLowText(fahrenheit: Boolean): String {
        fun convert(value: Double?) = value?.let { if (fahrenheit) it * 9.0 / 5.0 + 32.0 else it }?.toInt()
        val high = convert(highC)
        val low = convert(lowC)
        return if (high != null && low != null) "H $high°   L $low°" else ""
    }

    val conditionText: String get() = conditionLabel(conditionCode)
}

fun conditionLabel(code: Int): String = when (code) {
    0 -> "CLEAR SKY"
    1 -> "MAINLY CLEAR"
    2 -> "PARTLY CLOUDY"
    3 -> "OVERCAST"
    45, 48 -> "FOG"
    51, 53, 55, 56, 57 -> "DRIZZLE"
    61, 63, 65, 66, 67, 80, 81, 82 -> "RAIN"
    71, 73, 75, 77, 85, 86 -> "SNOW"
    95, 96, 99 -> "THUNDERSTORM"
    else -> "WEATHER"
}

private const val CACHE_NAME = "live_widget_cache"
private const val WEATHER_TTL_MS = 30 * 60 * 1000L

// Fallback used only until the device reports a real location (user's city, Oran DZ).
private const val FALLBACK_LATITUDE = 35.6961
private const val FALLBACK_LONGITUDE = -0.6334

private fun weatherUnitFahrenheit(context: Context): Boolean = runCatching {
    PreferenceManager2.getInstance(context).weatherUnitFahrenheit.firstBlocking()
}.getOrDefault(false)

fun useFahrenheit(context: Context): Boolean = weatherUnitFahrenheit(context)

/**
 * Loads weather for the device's current location.
 *
 * Data comes from the free Open-Meteo API (no key required). Results are cached
 * for 30 minutes; when a refresh fails (offline) the last real reading is shown
 * instead of inventing numbers. Must be called off the main thread.
 */
fun loadWeather(context: Context, forceRefresh: Boolean = false): WeatherInfo {
    val cached = readCachedWeather(context)
    if (!forceRefresh && cached != null) {
        val pref = context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
        val fetchedAt = pref.getLong("weather_ts", 0L)
        if (System.currentTimeMillis() - fetchedAt < WEATHER_TTL_MS) return cached
    }

    val (latitude, longitude) = resolveLocation(context)
    val city = resolveCity(context, latitude, longitude, cached)

    val fetched = runCatching { fetchWeather(context, latitude, longitude, city) }.getOrNull()
    return when {
        fetched != null -> fetched.also { saveWeather(context, it) }

        cached != null -> cached

        else -> WeatherInfo(
            tempC = null,
            conditionCode = -1,
            city = city,
            highC = null,
            lowC = null,
            latitude = latitude,
            longitude = longitude,
        )
    }
}

private fun fetchWeather(context: Context, latitude: Double, longitude: Double, city: String): WeatherInfo {
    val url = URL(
        "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$latitude&longitude=$longitude" +
            "&current=temperature_2m,weather_code,apparent_temperature,relative_humidity_2m,wind_speed_10m" +
            "&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset&timezone=auto",
    )
    val connection = (url.openConnection() as HttpURLConnection).apply {
        connectTimeout = 8_000
        readTimeout = 8_000
        requestMethod = "GET"
        setRequestProperty("Accept", "application/json")
        setRequestProperty("User-Agent", "LawnchairLiveWidgets/1.0")
    }
    val body = connection.inputStream.bufferedReader().use { it.readText() }
    val json = JSONObject(body)
    val current = json.getJSONObject("current")
    val daily = json.optJSONObject("daily")

    fun dailyDouble(key: String): Double? = daily
        ?.optJSONArray(key)
        ?.takeIf { it.length() > 0 }
        ?.optDouble(0)
        ?.takeIf { !it.isNaN() }

    fun dailyLong(key: String): Long = daily
        ?.optJSONArray(key)
        ?.takeIf { it.length() > 0 }
        ?.optString(0)
        ?.let { value ->
            // Open-Meteo returns ISO local times ("2026-09-01T06:12"); the
            // epoch-seconds form is only used with an explicit forecast_days
            // epoch API, so parse the local wall time in the response zone.
            runCatching {
                val format = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US)
                format.timeZone = java.util.TimeZone.getTimeZone(
                    json.optString("timezone", java.util.TimeZone.getDefault().id),
                )
                (format.parse(value)?.time ?: 0L) / 1000L
            }.getOrDefault(0L)
        } ?: 0L

    return WeatherInfo(
        tempC = current.optDouble("temperature_2m").takeIf { !it.isNaN() },
        conditionCode = current.optInt("weather_code", -1),
        city = city,
        highC = dailyDouble("temperature_2m_max"),
        lowC = dailyDouble("temperature_2m_min"),
        latitude = latitude,
        longitude = longitude,
        sunriseEpochSec = dailyLong("sunrise"),
        sunsetEpochSec = dailyLong("sunset"),
        feelsLikeC = current.optDouble("apparent_temperature").takeIf { !it.isNaN() },
        humidityPercent = current.optInt("relative_humidity_2m", -1),
        windKmh = current.optDouble("wind_speed_10m").takeIf { !it.isNaN() },
    )
}

private fun resolveLocation(context: Context): Pair<Double, Double> {
    val cached = readCachedWeather(context)
    val cachedCoords = cached?.let { it.latitude to it.longitude }

    val hasLocationPermission =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    if (!hasLocationPermission) {
        return cachedCoords ?: (FALLBACK_LATITUDE to FALLBACK_LONGITUDE)
    }

    val locationManager = context.getSystemService<LocationManager>() ?: return cachedCoords
        ?: (FALLBACK_LATITUDE to FALLBACK_LONGITUDE)

    var best: Location? = null
    for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
        val location = runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
        if (location != null && (best == null || location.time > best.time)) {
            best = location
        }
    }
    best?.let { return it.latitude to it.longitude }
    return cachedCoords ?: (FALLBACK_LATITUDE to FALLBACK_LONGITUDE)
}

private fun resolveCity(context: Context, latitude: Double, longitude: Double, cached: WeatherInfo?): String {
    if (cached != null && cached.city.isNotBlank() &&
        abs(cached.latitude - latitude) < 0.05 && abs(cached.longitude - longitude) < 0.05
    ) {
        return cached.city
    }
    val resolved = runCatching {
        @Suppress("DEPRECATION")
        Geocoder(context, Locale.getDefault()).getFromLocation(latitude, longitude, 1)
            ?.firstOrNull()
            ?.let { address ->
                address.locality ?: address.subAdminArea ?: address.adminArea ?: address.countryName
            }
    }.getOrNull()
    return resolved?.takeIf { it.isNotBlank() }
        ?: cached?.city?.takeIf { it.isNotBlank() }
        ?: context.getString(com.android.launcher3.R.string.widget_current_location)
}

private fun readCachedWeather(context: Context): WeatherInfo? {
    val pref = context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
    if (!pref.getBoolean("weather_has", false)) return null
    return WeatherInfo(
        tempC = if (pref.contains("weather_temp")) pref.getFloat("weather_temp", Float.NaN).toDouble() else null,
        conditionCode = pref.getInt("weather_code", -1),
        city = pref.getString("weather_city", "") ?: "",
        highC = if (pref.contains("weather_high")) pref.getFloat("weather_high", Float.NaN).toDouble() else null,
        lowC = if (pref.contains("weather_low")) pref.getFloat("weather_low", Float.NaN).toDouble() else null,
        latitude = pref.getFloat("weather_lat", FALLBACK_LATITUDE.toFloat()).toDouble(),
        longitude = pref.getFloat("weather_lon", FALLBACK_LONGITUDE.toFloat()).toDouble(),
        sunriseEpochSec = pref.getLong("weather_sunrise", 0L),
        sunsetEpochSec = pref.getLong("weather_sunset", 0L),
        feelsLikeC = if (pref.contains("weather_feels")) pref.getFloat("weather_feels", Float.NaN).toDouble() else null,
        humidityPercent = pref.getInt("weather_humidity", -1),
        windKmh = if (pref.contains("weather_wind")) pref.getFloat("weather_wind", Float.NaN).toDouble() else null,
    ).let { weather ->
        // Guard against NaN sentinel values leaking into the UI.
        weather.copy(
            tempC = weather.tempC?.takeIf { !it.isNaN() },
            highC = weather.highC?.takeIf { !it.isNaN() },
            lowC = weather.lowC?.takeIf { !it.isNaN() },
            feelsLikeC = weather.feelsLikeC?.takeIf { !it.isNaN() },
            windKmh = weather.windKmh?.takeIf { !it.isNaN() },
        )
    }
}

private fun saveWeather(context: Context, weather: WeatherInfo) {
    val editor = context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE).edit()
        .putBoolean("weather_has", true)
        .putInt("weather_code", weather.conditionCode)
        .putString("weather_city", weather.city)
        .putFloat("weather_lat", weather.latitude.toFloat())
        .putFloat("weather_lon", weather.longitude.toFloat())
        .putLong("weather_ts", System.currentTimeMillis())
        .putLong("weather_sunrise", weather.sunriseEpochSec)
        .putLong("weather_sunset", weather.sunsetEpochSec)
    editor.putInt("weather_humidity", weather.humidityPercent)
    weather.feelsLikeC?.let { editor.putFloat("weather_feels", it.toFloat()) }
    weather.windKmh?.let { editor.putFloat("weather_wind", it.toFloat()) }
    weather.tempC?.let { editor.putFloat("weather_temp", it.toFloat()) }
    weather.highC?.let { editor.putFloat("weather_high", it.toFloat()) }
    weather.lowC?.let { editor.putFloat("weather_low", it.toFloat()) }
    editor.apply()
}

private const val RAIN_PROBABILITY_THRESHOLD = 60
private const val RAIN_WINDOW_MS = 3 * 60 * 60 * 1000L

/**
 * Returns a short "Rain likely at 15:00 (80%)" text when the precipitation
 * probability reaches [RAIN_PROBABILITY_THRESHOLD] within the next three
 * hours, otherwise null. Cached for 30 minutes like the weather itself.
 * Must be called off the main thread.
 */
fun nextRainText(context: Context): String? {
    val pref = context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
    val now = System.currentTimeMillis()
    if (pref.getBoolean("rain_has", false) && now - pref.getLong("rain_ts", 0L) < WEATHER_TTL_MS) {
        return pref.getString("rain_text", null)?.takeIf { it.isNotBlank() }
    }
    val text = runCatching { fetchRainSoonText(context) }.getOrNull()
    pref.edit()
        .putBoolean("rain_has", true)
        .putLong("rain_ts", now)
        .putString("rain_text", text ?: "")
        .apply()
    return text
}

private fun fetchRainSoonText(context: Context): String? {
    val (latitude, longitude) = resolveLocation(context)
    val url = URL(
        "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$latitude&longitude=$longitude" +
            "&hourly=precipitation_probability&forecast_days=2&timezone=auto",
    )
    val connection = (url.openConnection() as HttpURLConnection).apply {
        connectTimeout = 8_000
        readTimeout = 8_000
        requestMethod = "GET"
        setRequestProperty("Accept", "application/json")
        setRequestProperty("User-Agent", "LawnchairLiveWidgets/1.0")
    }
    val body = connection.inputStream.bufferedReader().use { it.readText() }
    val json = JSONObject(body)
    val hourly = json.optJSONObject("hourly") ?: return null
    val times = hourly.optJSONArray("time") ?: return null
    val probabilities = hourly.optJSONArray("precipitation_probability") ?: return null
    val timeZone = java.util.TimeZone.getTimeZone(
        json.optString("timezone", java.util.TimeZone.getDefault().id),
    )
    val parseFormat = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US)
        .apply { this.timeZone = timeZone }
    val displayFormat = java.text.SimpleDateFormat("HH:mm", Locale.getDefault())
        .apply { this.timeZone = timeZone }
    val now = System.currentTimeMillis()
    val until = now + RAIN_WINDOW_MS
    for (index in 0 until minOf(times.length(), probabilities.length())) {
        val time = parseFormat.parse(times.optString(index))?.time ?: continue
        if (time !in (now - 30 * 60 * 1000L)..until) continue
        val probability = probabilities.optInt(index, 0)
        if (probability >= RAIN_PROBABILITY_THRESHOLD) {
            return context.getString(
                com.android.launcher3.R.string.smartspace_rain_at,
                displayFormat.format(java.util.Date(time)),
                probability,
            )
        }
    }
    return null
}
