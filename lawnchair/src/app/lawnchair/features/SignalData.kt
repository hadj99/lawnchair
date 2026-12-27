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

import android.content.Context
import android.net.TrafficStats
import android.net.wifi.WifiManager
import android.os.BatteryManager
import androidx.core.content.getSystemService
import app.lawnchair.livewidgets.readBatteryInfo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** On-device data presented by the Data & Signal widget (#26). */
data class SignalInfo(
    val dataTodayText: String,
    val dataMonthText: String,
    /** e.g. "HomeWiFi · -47 dBm" or "WI-FI OFF". */
    val wifiText: String,
    /** e.g. "5 GHz · 866 Mbps · CH 36" or nearby-network summary. */
    val wifiDetailText: String,
    val batteryHealthText: String,
)

/**
 * Data & Signal readings, all local:
 * - Mobile data today/month from [TrafficStats] cumulative counters minus
 *   persisted baselines (reset at day/month rollover or after reboot).
 * - Wi-Fi connection quality (throughput, band, signal) from [WifiManager].
 * - Battery health trend: extrapolated full-charge capacity samples compared
 *   against the first sample ever recorded.
 */
object SignalData {

    private const val PREFS_NAME = "signal_data"

    fun readSignalInfo(context: Context): SignalInfo {
        val (today, month) = mobileDataUsage(context)
        val (wifi, wifiDetail) = wifiInfo(context)
        return SignalInfo(
            dataTodayText = formatBytes(today),
            dataMonthText = formatBytes(month),
            wifiText = wifi,
            wifiDetailText = wifiDetail,
            batteryHealthText = batteryHealthText(context),
        )
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return "%.1f KB".format(Locale.US, kb)
        val mb = kb / 1024
        if (mb < 1024) return "%.1f MB".format(Locale.US, mb)
        return "%.2f GB".format(Locale.US, mb / 1024)
    }

    private fun mobileDataUsage(context: Context): Pair<Long, Long> {
        val current = runCatching {
            TrafficStats.getMobileRxBytes() + TrafficStats.getMobileTxBytes()
        }.getOrDefault(0L)
        if (current <= 0) return 0L to 0L
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = Calendar.getInstance()
        val dayKey = SimpleDateFormat("yyyyMMdd", Locale.US).format(now.time)
        val monthKey = SimpleDateFormat("yyyyMM", Locale.US).format(now.time)

        fun baseline(key: String, dateKey: String): Long {
            val storedDate = prefs.getString("${key}_date", null)
            var base = prefs.getLong("${key}_base", -1L)
            if (storedDate != dateKey || base < 0 || base > current) {
                base = current
                prefs.edit()
                    .putString("${key}_date", dateKey)
                    .putLong("${key}_base", base)
                    .apply()
            }
            return base
        }

        val today = (current - baseline("day", dayKey)).coerceAtLeast(0L)
        val month = (current - baseline("month", monthKey)).coerceAtLeast(0L)
        return today to month
    }

    @Suppress("DEPRECATION")
    private fun wifiInfo(context: Context): Pair<String, String> {
        val manager = context.getSystemService<WifiManager>() ?: return "WI-FI --" to ""
        if (!manager.isWifiEnabled) return "WI-FI OFF" to "Turn on Wi-Fi for signal details"
        val connection = runCatching { manager.connectionInfo }.getOrNull()
        val ssid = connection?.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
        val rssi = connection?.rssi ?: 0
        val signalDbm = if (rssi != 0) "$rssi dBm" else "-- dBm"
        val title = if (ssid != null) "$ssid · $signalDbm" else "WI-FI · $signalDbm"
        val parts = mutableListOf<String>()
        connection?.let { info ->
            if (info.linkSpeed > 0) parts += "${info.linkSpeed} Mbps"
            val freq = info.frequency
            if (freq in 2412..2484) {
                parts += "2.4 GHz"
            } else if (freq in 4900..5895) {
                parts += "5 GHz"
            } else if (freq > 5895) {
                parts += "6 GHz"
            }
            if (info.networkId > 0) {
                @Suppress("DEPRECATION")
                val apBand = runCatching { info.toString() }.getOrNull()
                apBand?.let { /* channel is not exposed on modern Android; band suffices */ }
            }
        }
        val detail = if (parts.isNotEmpty()) parts.joinToString(" · ") else nearbySummary(manager)
        return title to detail
    }

    @Suppress("DEPRECATION")
    private fun nearbySummary(manager: WifiManager): String {
        val results = runCatching { manager.scanResults }.getOrNull().orEmpty()
        if (results.isEmpty()) return "No nearby networks visible"
        val strongest = results.maxByOrNull { it.level }
        val count5g = results.count { it.frequency > 4900 }
        val strongestText = strongest?.let { "\"${it.SSID}\" ${it.level} dBm" } ?: ""
        return if (strongestText.isNotEmpty()) {
            "$strongestText · ${results.size} networks · $count5g on 5/6 GHz"
        } else {
            "${results.size} nearby networks"
        }
    }

    private fun batteryHealthText(context: Context): String {
        val battery = readBatteryInfo(context)
        val manager = context.getSystemService<BatteryManager>()
        val chargeCounterUah = runCatching {
            manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: -1
        }.getOrDefault(-1)
        val tempText = battery.temperatureC?.let { " · %.1f°C".format(Locale.US, it) } ?: ""
        if (chargeCounterUah <= 0 || battery.level <= 0) {
            return "HEALTH --$tempText"
        }
        // Extrapolate a full-charge capacity estimate from the current sample.
        val estimateUah = chargeCounterUah * 100.0 / battery.level
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var baseline = prefs.getLong("health_baseline_uah", 0L)
        if (baseline <= 0L) {
            baseline = estimateUah.toLong()
            prefs.edit().putLong("health_baseline_uah", baseline).apply()
        }
        var latest = prefs.getLong("health_latest_uah", 0L)
        if (estimateUah > latest) {
            latest = estimateUah.toLong()
            prefs.edit().putLong("health_latest_uah", latest).apply()
        }
        val percent = if (baseline > 0) (latest * 100.0 / baseline).toInt().coerceIn(1, 100) else 100
        val ageDays = runCatching {
            val first = prefs.getLong("health_first_seen_ms", 0L)
            if (first == 0L) {
                prefs.edit().putLong("health_first_seen_ms", System.currentTimeMillis()).apply()
                0L
            } else {
                (System.currentTimeMillis() - first) / 86_400_000L
            }
        }.getOrDefault(0L)
        val trend = if (ageDays >= 7) " · ~$percent% vs new" else " · tracking"
        return "HEALTH$trend$tempText"
    }
}
