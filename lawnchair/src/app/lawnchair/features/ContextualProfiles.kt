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
import android.widget.Toast
import app.lawnchair.LawnchairLauncher
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import com.android.launcher3.R
import java.util.Calendar

/**
 * Contextual Home Profiles (#1): the home page follows the time of day / week.
 * Morning (05–12), Work (12–18 weekdays), Night (evenings and 22–05) and
 * Weekend (Sat/Sun daytime). Each profile owns a configurable page index;
 * applying a profile also shifts the daily-wallpaper offset, so wallpapers,
 * predictions and living folders all feel like "the same moment".
 */
object ContextualProfiles {

    enum class Profile(val labelRes: Int) {
        MORNING(R.string.profile_morning),
        WORK(R.string.profile_work),
        NIGHT(R.string.profile_night),
        WEEKEND(R.string.profile_weekend),
    }

    private const val PREFS_NAME = "contextual_profiles"
    private const val KEY_LAST_APPLIED = "last_applied"

    fun isEnabled(context: Context): Boolean = runCatching {
        PreferenceManager2.getInstance(context).contextualProfilesEnabled.firstCached()
    }.getOrDefault(false)

    fun resolve(context: Context): Profile {
        val mode = runCatching {
            PreferenceManager2.getInstance(context).contextualProfileMode.firstCached()
        }.getOrDefault("auto")
        if (mode != "auto") {
            Profile.entries.firstOrNull { it.name.equals(mode, ignoreCase = true) }?.let { return it }
        }
        val calendar = Calendar.getInstance()
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK)
        val isWeekendDay = dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY
        return when {
            hour >= 22 || hour < 5 -> Profile.NIGHT
            isWeekendDay -> Profile.WEEKEND
            hour in 5..11 -> Profile.MORNING
            hour in 12..17 -> Profile.WORK
            else -> Profile.NIGHT
        }
    }

    fun pageFor(context: Context, profile: Profile): Int {
        val prefs = PreferenceManager2.getInstance(context)
        return runCatching {
            when (profile) {
                Profile.MORNING -> prefs.profileMorningPage.firstCached()
                Profile.WORK -> prefs.profileWorkPage.firstCached()
                Profile.NIGHT -> prefs.profileNightPage.firstCached()
                Profile.WEEKEND -> prefs.profileWeekendPage.firstCached()
            }
        }.getOrDefault(0)
    }

    /** Stable small offset used for per-profile wallpaper rotation. */
    fun wallpaperOffset(context: Context, profile: Profile = resolve(context)): Int = profile.ordinal

    /**
     * Moves the workspace to [profile]'s page (clamped to reality) and shows a
     * short toast. Persists the applied profile so the same moment is not
     * re-applied on every resume.
     */
    fun apply(context: Context, launcher: LawnchairLauncher, profile: Profile = resolve(context), toast: Boolean = true): Profile {
        val workspace = launcher.workspace ?: return profile
        val pageCount = workspace.childCount
        if (pageCount > 0) {
            val target = pageFor(context, profile).coerceIn(0, pageCount - 1)
            workspace.moveToScreen(target)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_APPLIED, profile.name)
            .apply()
        if (toast) {
            Toast.makeText(
                context,
                context.getString(R.string.profile_mode_label) + ": " + context.getString(profile.labelRes),
                Toast.LENGTH_SHORT,
            ).show()
        }
        return profile
    }

    /** Applies the current profile only when it changed since the last apply. */
    fun maybeApply(context: Context, launcher: LawnchairLauncher) {
        if (!isEnabled(context)) return
        val current = resolve(context)
        val last = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_APPLIED, null)
        if (last != current.name) {
            apply(context, launcher, current, toast = false)
        }
    }

    /** Next profile in rotation — used by the shake/edge gesture actions. */
    fun cycle(context: Context, launcher: LawnchairLauncher): Profile {
        val current = resolve(context)
        val next = Profile.entries[(current.ordinal + 1) % Profile.entries.size]
        return apply(context, launcher, next)
    }
}
