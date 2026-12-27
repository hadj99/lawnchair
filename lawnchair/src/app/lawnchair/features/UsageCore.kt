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

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import android.util.Log
import androidx.core.content.getSystemService
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Shared usage-stats access for Usage Badges, Focus Mode, Smart Decks sorting,
 * contextual predictions and Living Folders. Everything is best-effort: without
 * usage access every call returns empty/zero instead of throwing.
 */
object UsageCore {

    @Volatile
    private var cachedTodayMap: Map<String, Long> = emptyMap()

    @Volatile
    private var cachedTodayAt: Long = 0L

    @Volatile
    private var cachedWeekMap: Map<String, Long> = emptyMap()

    @Volatile
    private var cachedWeekAt: Long = 0L

    private const val CACHE_MS = 60_000L
    private const val TAG = "UsageCore"

    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        ) == AppOpsManager.MODE_ALLOWED
    }

    /** Foreground minutes per package since local midnight. Cached for a minute. */
    fun todayMinutesMap(context: Context): Map<String, Long> {
        val now = System.currentTimeMillis()
        if (now - cachedTodayAt < CACHE_MS && cachedTodayMap.isNotEmpty()) return cachedTodayMap
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val result = foregroundMinutesSince(context, start, now)
        if (result.isNotEmpty()) {
            cachedTodayMap = result
            cachedTodayAt = now
        }
        return result
    }

    /** Foreground minutes per package over the last [days] days. Cached for a minute. */
    fun minutesMapSinceDays(context: Context, days: Int): Map<String, Long> {
        if (days <= 1) return todayMinutesMap(context)
        val now = System.currentTimeMillis()
        if (days == 7 && now - cachedWeekAt < CACHE_MS && cachedWeekMap.isNotEmpty()) return cachedWeekMap
        val start = now - TimeUnit.DAYS.toMillis(days.toLong())
        val result = foregroundMinutesSince(context, start, now)
        if (days == 7 && result.isNotEmpty()) {
            cachedWeekMap = result
            cachedWeekAt = now
        }
        return result
    }

    fun minutesToday(context: Context, packageName: String): Long = todayMinutesMap(context)[packageName] ?: 0L

    fun clearCache() {
        cachedTodayAt = 0L
        cachedWeekAt = 0L
        cachedTodayMap = emptyMap()
        cachedWeekMap = emptyMap()
    }

    /** Packages sorted by foreground time (descending) for the given window. */
    fun topPackages(context: Context, days: Int): List<Pair<String, Long>> = minutesMapSinceDays(context, days).entries
        .sortedByDescending { it.value }
        .map { it.key to it.value }

    private fun foregroundMinutesSince(context: Context, startMs: Long, endMs: Long): Map<String, Long> {
        val manager = context.getSystemService<UsageStatsManager>() ?: return emptyMap()
        if (!hasUsageAccess(context)) return emptyMap()
        return try {
            val stats = manager.queryUsageStats(UsageStatsManager.INTERVAL_BEST, startMs, endMs) ?: return emptyMap()
            val result = HashMap<String, Long>()
            stats.forEach { stat ->
                val pkg = stat.packageName ?: return@forEach
                if (pkg == context.packageName) return@forEach
                val minutes = TimeUnit.MILLISECONDS.toMinutes(stat.totalTimeInForeground)
                if (minutes > 0) result[pkg] = (result[pkg] ?: 0L) + minutes
            }
            result
        } catch (e: Exception) {
            Log.w(TAG, "Failed to query usage stats", e)
            emptyMap()
        }
    }

    /**
     * Packages ranked by how likely they are *right now*: launches in the last
     * 28 days are weighted by closeness to the current hour-of-week (same
     * weekday and hour scores highest) plus a recency bonus. Returns package
     * names, best first.
     */
    fun contextualRankedPackages(context: Context): List<String> {
        val manager = context.getSystemService<UsageStatsManager>() ?: return emptyList()
        if (!hasUsageAccess(context)) return emptyList()
        val now = System.currentTimeMillis()
        val start = now - TimeUnit.DAYS.toMillis(28)
        val calendar = Calendar.getInstance()
        val nowDayOfWeek = calendar.get(Calendar.DAY_OF_WEEK)
        val nowHour = calendar.get(Calendar.HOUR_OF_DAY)
        val scores = HashMap<String, Double>()
        try {
            val events = manager.queryEvents(start, now) ?: return emptyList()
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType != UsageEvents.Event.MOVE_TO_FOREGROUND &&
                    event.eventType != UsageEvents.Event.ACTIVITY_RESUMED
                ) {
                    continue
                }
                val pkg = event.packageName ?: continue
                if (pkg == context.packageName) continue
                calendar.timeInMillis = event.timeStamp
                val dayDiff = kotlin.math.abs(calendar.get(Calendar.DAY_OF_WEEK) - nowDayOfWeek)
                val hourDiff = kotlin.math.abs(calendar.get(Calendar.HOUR_OF_DAY) - nowHour)
                val ageDays = (now - event.timeStamp).toDouble() / TimeUnit.DAYS.toMillis(1)
                var weight = 1.0
                if (dayDiff == 0) weight += 3.0
                if (hourDiff == 0) {
                    weight += 4.0
                } else if (hourDiff == 1) {
                    weight += 2.0
                }
                weight += 1.0 / (1.0 + ageDays)
                scores[pkg] = (scores[pkg] ?: 0.0) + weight
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to query contextual usage events", e)
            return emptyList()
        }
        return scores.entries.sortedByDescending { it.value }.map { it.key }
    }

    /** "2h 05m", "45m" or "0m". */
    fun formatMinutes(minutes: Long): String {
        if (minutes <= 0) return "0m"
        val hours = minutes / 60
        val mins = minutes % 60
        return if (hours > 0) {
            if (mins > 0) "${hours}h ${mins}m" else "${hours}h"
        } else {
            "${mins}m"
        }
    }

    fun formatMinutesLocal(context: Context, minutes: Long): String = formatMinutes(minutes)

    fun weekSummaryText(context: Context): String {
        val week = minutesMapSinceDays(context, 7)
        val total = week.values.sum()
        val top = week.maxByOrNull { it.value }
        return if (top != null) {
            String.format(Locale.getDefault(), "%s · top %s", formatMinutes(total), top.key)
        } else {
            formatMinutes(total)
        }
    }
}
