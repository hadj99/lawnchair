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

import android.content.Context

/** Persists per-card snooze deadlines set by long-pressing an At a Glance card. */
object SmartspaceSnooze {

    private const val PREFS_NAME = "smartspace_snooze"
    private const val KEY_PREFIX = "snooze_"

    const val DEFAULT_DURATION_MS = 60 * 60 * 1000L

    fun snooze(context: Context, targetId: String, durationMs: Long = DEFAULT_DURATION_MS) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_PREFIX + targetId, System.currentTimeMillis() + durationMs)
            .apply()
    }

    fun snoozedIds(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val result = mutableSetOf<String>()
        val editor = prefs.edit()
        var changed = false
        for ((key, value) in prefs.all) {
            if (!key.startsWith(KEY_PREFIX)) continue
            val expiry = value as? Long ?: continue
            if (expiry > now) {
                result += key.removePrefix(KEY_PREFIX)
            } else {
                editor.remove(key)
                changed = true
            }
        }
        if (changed) editor.apply()
        return result
    }
}
