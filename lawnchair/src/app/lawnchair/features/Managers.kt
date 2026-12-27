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
import android.view.View
import app.lawnchair.LawnchairLauncher
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import app.lawnchair.util.isPackageInstalled
import com.android.launcher3.util.ComponentKey
import com.patrykmichalik.opto.core.setBlocking

private fun prefs2(context: Context): PreferenceManager2 = PreferenceManager2.getInstance(context)

/** One-handed mode (#14): shrink the workspace + hotseat toward a thumb corner. */
object OneHandedManager {

    fun isEnabled(context: Context): Boolean = runCatching { prefs2(context).oneHandedEnabled.firstCached() }.getOrDefault(false)

    fun toggle(context: Context): Boolean {
        val next = !isEnabled(context)
        runCatching { prefs2(context).oneHandedEnabled.setBlocking(next) }
        lawnchairLauncherOrNull()?.let { apply(it) }
        return next
    }

    fun apply(launcher: LawnchairLauncher) {
        val context = launcher
        if (!isEnabled(context)) {
            reset(launcher)
            return
        }
        val workspace = launcher.workspace ?: return
        val hotseat = launcher.hotseat ?: return
        val scale = runCatching { prefs2(context).oneHandedScale.firstCached() }.getOrDefault(0.85f)
        val leftSide = runCatching { prefs2(context).oneHandedSide.firstCached() }.getOrDefault("right") == "left"
        listOf<View>(workspace, hotseat).forEach { view ->
            view.pivotX = if (leftSide) 0f else view.width.toFloat().coerceAtLeast(1f)
            view.pivotY = view.height.toFloat().coerceAtLeast(1f)
            view.scaleX = scale
            view.scaleY = scale
        }
    }

    fun reset(launcher: LawnchairLauncher) {
        listOfNotNull(launcher.workspace as? View, launcher.hotseat as? View).forEach { view ->
            view.scaleX = 1f
            view.scaleY = 1f
        }
    }
}

/** Focus Mode (#13): packages over their daily budget are greyed/faded. */
object FocusModeManager {

    data class Summary(val overBudget: Int, val total: Int, val worstPackage: String?, val worstMinutes: Long)

    fun isEnabled(context: Context): Boolean = runCatching { prefs2(context).focusModeEnabled.firstCached() }.getOrDefault(false)

    fun toggle(context: Context): Boolean {
        val next = !isEnabled(context)
        runCatching { prefs2(context).focusModeEnabled.setBlocking(next) }
        UsageCore.clearCache()
        return next
    }

    fun distractorPackages(context: Context): Set<String> {
        val raw = runCatching { prefs2(context).focusDistractorPackages.firstCached() }.getOrDefault("")
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun dailyBudgetMinutes(context: Context): Int = runCatching { prefs2(context).focusDailyBudgetMinutes.firstCached() }.getOrDefault(30)

    fun hideStrongly(context: Context): Boolean = runCatching { prefs2(context).focusHideDistractors.firstCached() }.getOrDefault(false)

    fun isOverBudget(context: Context, packageName: String?): Boolean {
        if (!isEnabled(context) || packageName.isNullOrEmpty()) return false
        if (packageName !in distractorPackages(context)) return false
        return UsageCore.minutesToday(context, packageName) > dailyBudgetMinutes(context)
    }

    fun summary(context: Context): Summary {
        val distractors = distractorPackages(context)
        if (distractors.isEmpty()) return Summary(0, 0, null, 0L)
        val budget = dailyBudgetMinutes(context)
        var over = 0
        var worst: String? = null
        var worstMinutes = 0L
        distractors.forEach { pkg ->
            val minutes = UsageCore.minutesToday(context, pkg)
            if (minutes > worstMinutes) {
                worstMinutes = minutes
                worst = pkg
            }
            if (minutes > budget) over++
        }
        return Summary(over, distractors.size, worst, worstMinutes)
    }
}

/**
 * Icon Pack Mixer (#10): per-app pack assignments layered on top of the global
 * icon pack, plus an optional recolor tint for overridden icons. Assignments
 * are recorded whenever the user picks an icon in the per-app icon editor.
 */
object IconMixerManager {

    private const val PREFS_NAME = "icon_mixer_assignments"
    private const val KEY_ASSIGNMENTS = "assignments"

    @Volatile
    private var cachedAssignments: Map<String, String>? = null

    fun isEnabled(context: Context): Boolean = runCatching { prefs2(context).iconMixerEnabled.firstCached() }.getOrDefault(false)

    fun defaultPack(context: Context): String = runCatching { prefs2(context).iconMixerDefaultPack.firstCached() }.getOrDefault("")

    fun tintEnabled(context: Context): Boolean = runCatching { prefs2(context).iconMixerTintEnabled.firstCached() }.getOrDefault(false)

    fun tintColor(context: Context): Int = runCatching { prefs2(context).iconMixerTintColor.firstCached() }.getOrDefault(0)

    private fun assignments(context: Context): Map<String, String> {
        cachedAssignments?.let { return it }
        val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_ASSIGNMENTS, emptySet()).orEmpty()
        val map = stored.mapNotNull { entry ->
            val split = entry.indexOf('=')
            if (split <= 0) null else entry.substring(0, split) to entry.substring(split + 1)
        }.toMap()
        cachedAssignments = map
        return map
    }

    fun packFor(context: Context, key: ComponentKey): String? = assignments(context)[key.toString()]?.takeIf { it.isNotBlank() }

    fun setAssignment(context: Context, key: ComponentKey, packPackageName: String) {
        val updated = assignments(context).toMutableMap()
        if (packPackageName.isBlank()) updated.remove(key.toString()) else updated[key.toString()] = packPackageName
        cachedAssignments = updated
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putStringSet(KEY_ASSIGNMENTS, updated.entries.map { "${it.key}=${it.value}" }.toSet())
            .apply()
    }

    fun clearAssignment(context: Context, key: ComponentKey) = setAssignment(context, key, "")

    fun isPackageInstalledSafe(context: Context, packageName: String): Boolean = runCatching { context.packageManager.isPackageInstalled(packageName) }.getOrDefault(false)
}

private fun lawnchairLauncherOrNull(): LawnchairLauncher? = runCatching {
    app.lawnchair.LawnchairApp.launcher
}.getOrNull()
