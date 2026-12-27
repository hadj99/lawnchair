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

package app.lawnchair.features

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Offline astronomy used by the Sun & Moon widget and sunrise/sunset theme
 * switching. Sunrise/sunset uses the standard NOAA fractional-year
 * approximation (accurate to a couple of minutes); the moon phase uses the
 * synodic month from a known new moon. No network or location upload needed.
 */
object AstroCore {

    data class SunMoonInfo(
        /** Local sunrise time in minutes since midnight (0..1439), or -1 at the poles. */
        val sunriseMinutes: Int,
        val sunsetMinutes: Int,
        val moonAgeDays: Double,
        val illumination: Float,
        val phaseName: String,
        val phaseGlyph: String,
        val isDay: Boolean,
        /** Fraction of the way through daylight (0..1), or -1 at night. */
        val dayProgress: Float,
    ) {
        fun sunriseText(): String = if (sunriseMinutes < 0) "--:--" else formatMinutes(sunriseMinutes)
        fun sunsetText(): String = if (sunsetMinutes < 0) "--:--" else formatMinutes(sunsetMinutes)
        fun dayLengthText(): String {
            if (sunriseMinutes < 0 || sunsetMinutes < 0) return "--:--"
            val length = sunsetMinutes - sunriseMinutes
            return "%dh %02dm".format(Locale.US, length / 60, length % 60)
        }
    }

    fun formatMinutes(totalMinutes: Int): String {
        val m = ((totalMinutes % (24 * 60)) + 24 * 60) % (24 * 60)
        return "%02d:%02d".format(Locale.US, m / 60, m % 60)
    }

    /** Best available device location without requesting a fresh fix. */
    fun currentLocation(context: Context): Pair<Double, Double> {
        val hasPermission =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            val manager = context.getSystemService<LocationManager>()
            var bestTime = 0L
            var best: Pair<Double, Double>? = null
            manager?.let {
                for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
                    val location = runCatching { it.getLastKnownLocation(provider) }.getOrNull() ?: continue
                    if (location.time > bestTime) {
                        bestTime = location.time
                        best = location.latitude to location.longitude
                    }
                }
            }
            best?.let { return it }
        }
        // Fall back to the coordinates the weather widgets last cached.
        val prefs = context.getSharedPreferences("live_widget_cache", Context.MODE_PRIVATE)
        if (prefs.getBoolean("weather_has", false)) {
            return prefs.getFloat("weather_lat", FALLBACK_LATITUDE.toFloat()).toDouble() to
                prefs.getFloat("weather_lon", FALLBACK_LONGITUDE.toFloat()).toDouble()
        }
        return FALLBACK_LATITUDE to FALLBACK_LONGITUDE
    }

    fun sunMoonInfo(
        latitude: Double,
        longitude: Double,
        calendar: Calendar = Calendar.getInstance(),
    ): SunMoonInfo {
        val (sunrise, sunset) = sunriseSunsetUtcMinutes(latitude, longitude, calendar)
        val offsetMinutes = calendar.timeZone.getOffset(calendar.timeInMillis) / 60_000
        val localSunrise = if (sunrise < 0) -1 else normalizeMinutes(sunrise + offsetMinutes)
        val localSunset = if (sunset < 0) -1 else normalizeMinutes(sunset + offsetMinutes)
        val nowMinutes = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        val isDay = localSunrise >= 0 && nowMinutes in localSunrise until localSunset
        val dayProgress = if (isDay && localSunset > localSunrise) {
            (nowMinutes - localSunrise).toFloat() / (localSunset - localSunrise)
        } else {
            -1f
        }

        val age = moonAgeDays(calendar.timeInMillis)
        val illumination = ((1 - cos(2 * Math.PI * age / SYNODIC_MONTH_DAYS)) / 2).toFloat()
        val (name, glyph) = moonPhase(age)
        return SunMoonInfo(
            sunriseMinutes = localSunrise,
            sunsetMinutes = localSunset,
            moonAgeDays = age,
            illumination = illumination.coerceIn(0f, 1f),
            phaseName = name,
            phaseGlyph = glyph,
            isDay = isDay,
            dayProgress = dayProgress,
        )
    }

    fun sunMoonInfo(context: Context): SunMoonInfo {
        val (lat, lon) = currentLocation(context)
        return sunMoonInfo(lat, lon)
    }

    /** True when the sun is below the horizon at [calendar] for this location. */
    fun isNight(context: Context, calendar: Calendar = Calendar.getInstance()): Boolean {
        val info = sunMoonInfo(context)
        if (info.sunriseMinutes < 0) {
            val hour = calendar.get(Calendar.HOUR_OF_DAY)
            return hour < 6 || hour >= 19
        }
        val nowMinutes = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        return nowMinutes < info.sunriseMinutes || nowMinutes >= info.sunsetMinutes
    }

    private fun normalizeMinutes(minutes: Int): Int = ((minutes % 1440) + 1440) % 1440

    /**
     * NOAA sunrise/sunset in UTC minutes since midnight. Returns (-1, -1) during
     * polar day/night where the hour angle has no solution.
     */
    private fun sunriseSunsetUtcMinutes(latitude: Double, longitude: Double, calendar: Calendar): Pair<Int, Int> {
        val dayOfYear = calendar.get(Calendar.DAY_OF_YEAR)
        val gamma = 2 * Math.PI / 365 * (dayOfYear - 1 + (12 - 12) / 24.0)
        val eqTime = 229.18 * (
            0.000075 + 0.001868 * cos(gamma) - 0.032077 * sin(gamma) -
                0.014615 * cos(2 * gamma) - 0.040849 * sin(2 * gamma)
            )
        val decl = 0.006918 - 0.399912 * cos(gamma) + 0.070257 * sin(gamma) -
            0.006758 * cos(2 * gamma) + 0.000907 * sin(2 * gamma) -
            0.002697 * cos(3 * gamma) + 0.00148 * sin(3 * gamma)
        val latRad = Math.toRadians(latitude)
        val zenith = Math.toRadians(90.833)
        val cosHourAngle = (cos(zenith) / (cos(latRad) * cos(decl))) - (tan(latRad) * tan(decl))
        if (cosHourAngle < -1 || cosHourAngle > 1) return -1 to -1
        val hourAngleDeg = Math.toDegrees(acos(cosHourAngle))
        val sunriseUtc = 720 - eqTime - hourAngleDeg * 4 - longitude * 4
        val sunsetUtc = 720 - eqTime + hourAngleDeg * 4 - longitude * 4
        return normalizeMinutes(sunriseUtc.toInt()) to normalizeMinutes(sunsetUtc.toInt())
    }

    private fun moonAgeDays(timeMillis: Long): Double {
        val daysSinceNewMoon = (timeMillis - NEW_MOON_EPOCH_MS) / 86_400_000.0
        val age = daysSinceNewMoon % SYNODIC_MONTH_DAYS
        return if (age < 0) age + SYNODIC_MONTH_DAYS else age
    }

    private fun moonPhase(ageDays: Double): Pair<String, String> {
        val fraction = ageDays / SYNODIC_MONTH_DAYS
        return when {
            fraction < 0.0338 || fraction > 0.9662 -> "New Moon" to "🌑"
            fraction < 0.2162 -> "Waxing Crescent" to "🌒"
            fraction < 0.2838 -> "First Quarter" to "🌓"
            fraction < 0.4662 -> "Waxing Gibbous" to "🌔"
            fraction < 0.5338 -> "Full Moon" to "🌕"
            fraction < 0.7162 -> "Waning Gibbous" to "🌖"
            fraction < 0.7838 -> "Last Quarter" to "🌗"
            else -> "Waning Crescent" to "🌘"
        }
    }

    // Oran, DZ — same fallback the weather widgets use until a fix is available.
    private const val FALLBACK_LATITUDE = 35.6961
    private const val FALLBACK_LONGITUDE = -0.6334
    private const val SYNODIC_MONTH_DAYS = 29.530588853

    // New moon: 2000-01-06 18:14 UTC.
    private const val NEW_MOON_EPOCH_MS = 947_182_440_000L

    /** Timezone helper kept for callers that need a DST-correct offset. */
    fun timeZone(): TimeZone = TimeZone.getDefault()
}
