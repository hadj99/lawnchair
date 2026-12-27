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
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.widget.Toast
import app.lawnchair.LawnchairLauncher
import app.lawnchair.deck.AddFoldersWithItemsTask
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import app.lawnchair.util.categorizeAppsWithSystemAndGoogle
import com.android.launcher3.LauncherAppState
import com.android.launcher3.R
import com.android.launcher3.model.AllAppsList
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.ModelTaskController
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.patrykmichalik.opto.core.setBlocking
import java.util.Locale

/** Folder contents ordering strategies for Smart Decks 2.0 (#3). */
enum class SmartDeckSortMode(val labelKey: String) {
    CATEGORY("category"),
    USAGE("usage"),
    INSTALL_DATE("install_date"),
    NAME("name"),
}

/**
 * Smart Decks 2.0 (#3): rebuilds the categorized home layout with a chosen
 * sort inside each folder, a dedicated "New" folder for recently installed
 * apps, an in-place rename/merge path for existing category folders, and an
 * optional weekly self-refresh (checked from the launcher lifecycle).
 */
object SmartDecksManager {

    private const val PREFS_NAME = "smart_decks"
    private const val KEY_LAST_WEEKLY_REFRESH = "last_weekly_refresh_ms"
    private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000L
    private const val NEW_FOLDER_WINDOW_DAYS = 14

    fun sortMode(context: Context): SmartDeckSortMode = runCatching {
        val raw = PreferenceManager2.getInstance(context).smartDeckSortMode.firstCached()
        SmartDeckSortMode.entries.firstOrNull { it.labelKey == raw } ?: SmartDeckSortMode.CATEGORY
    }.getOrDefault(SmartDeckSortMode.CATEGORY)

    fun setSortMode(context: Context, mode: SmartDeckSortMode) {
        runCatching {
            PreferenceManager2.getInstance(context).smartDeckSortMode.setBlocking(mode.labelKey)
        }
    }

    fun weeklyRefreshEnabled(context: Context): Boolean = runCatching {
        PreferenceManager2.getInstance(context).smartDecksWeeklyRefresh.firstCached()
    }.getOrDefault(false)

    fun showNewFolder(context: Context): Boolean = runCatching {
        PreferenceManager2.getInstance(context).smartDecksShowNewFolder.firstCached()
    }.getOrDefault(true)

    /** Rebuilds categorized folders, optionally refreshing stale ones weekly. */
    fun maybeWeeklyRefresh(context: Context) {
        if (!weeklyRefreshEnabled(context)) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_WEEKLY_REFRESH, 0L)
        val now = System.currentTimeMillis()
        if (last == 0L || now - last >= WEEK_MS) {
            prefs.edit().putLong(KEY_LAST_WEEKLY_REFRESH, now).apply()
            applySmartDecks(context)
        }
    }

    /**
     * Applies the current sort mode: category folders keep their members but
     * get re-ordered (usage / install date / name), and a "New" folder is
     * created from apps installed in the last [NEW_FOLDER_WINDOW_DAYS] days.
     */
    fun applySmartDecks(context: Context) {
        val appContext = context.applicationContext
        LauncherAppState.getInstance(appContext).model.enqueueModelUpdateTask(
            ApplySmartDecksTask(appContext),
        )
    }

    private class ApplySmartDecksTask(private val context: Context) : com.android.launcher3.LauncherModel.ModelUpdateTask {

        override fun execute(taskController: ModelTaskController, dataModel: BgDataModel, apps: AllAppsList) {
            val allApps = apps.data.mapNotNull { it as? AppInfo }
            if (allApps.isEmpty()) return
            val mode = sortMode(context)
            val writer = taskController.getModelWriter()

            val usageToday = UsageCore.todayMinutesMap(context)
            val usageWeek = UsageCore.minutesMapSinceDays(context, 7)
            val installTimes = installTimes(context, allApps.mapNotNull { it.targetPackage })
            val now = System.currentTimeMillis()

            val newApps = allApps.filter { app ->
                val installedAt = installTimes[app.targetPackage] ?: 0L
                installedAt > 0 && now - installedAt <= NEW_FOLDER_WINDOW_DAYS * 24 * 60 * 60 * 1000L
            }

            synchronized(dataModel) {
                // 1) Re-sort every existing workspace folder in place.
                dataModel.itemsIdMap.filterIsInstance<FolderInfo>().forEach { folder ->
                    val items = folder.getContents().filterIsInstance<WorkspaceItemInfo>().toList()
                    if (items.size < 2) return@forEach
                    val sorted = when (mode) {
                        SmartDeckSortMode.CATEGORY -> items

                        // already grouped by rebuild
                        SmartDeckSortMode.USAGE -> items.sortedByDescending { item ->
                            val pkg = item.targetPackage ?: item.intent?.component?.packageName ?: ""
                            (usageToday[pkg] ?: 0L) + (usageWeek[pkg] ?: 0L)
                        }

                        SmartDeckSortMode.INSTALL_DATE -> items.sortedByDescending { item ->
                            val pkg = item.targetPackage ?: item.intent?.component?.packageName ?: ""
                            installTimes[pkg] ?: 0L
                        }

                        SmartDeckSortMode.NAME -> items.sortedBy { item ->
                            item.title?.toString()?.lowercase(Locale.getDefault()) ?: ""
                        }
                    }
                    if (sorted != items) {
                        folder.getContents().clear()
                        folder.getContents().addAll(sorted)
                        sorted.forEachIndexed { index, item ->
                            writer.addOrMoveItemInDatabase(item, folder.id, 0, index % 4, index / 4)
                        }
                    }
                }
            }

            // 2) Ensure the "New" folder exists with recent installs.
            if (showNewFolder(context) && newApps.isNotEmpty()) {
                val newTitle = context.getString(R.string.smart_deck_new_folder_title)
                val existingNew = synchronized(dataModel) {
                    dataModel.itemsIdMap.filterIsInstance<FolderInfo>()
                        .firstOrNull { it.title?.toString() == newTitle }
                }
                if (existingNew == null) {
                    val folder = FolderInfo().apply { title = newTitle }
                    newApps.forEach { app ->
                        app.makeWorkspaceItem(context)?.let { folder.add(it) }
                    }
                    if (folder.getContents().isNotEmpty()) {
                        taskController.model.enqueueModelUpdateTask(
                            AddFoldersWithItemsTask(listOf(folder)) { },
                        )
                    }
                }
            }

            // 3) Fresh-install path: when the workspace has no category folders
            // yet, build them from scratch using the category engine.
            val hasCategoryFolders = synchronized(dataModel) {
                dataModel.itemsIdMap.filterIsInstance<FolderInfo>().any {
                    it.title?.toString()?.let { title ->
                        title != context.getString(R.string.smart_deck_new_folder_title)
                    } ?: false
                }
            }
            if (!hasCategoryFolders) {
                val categorized = categorizeAppsWithSystemAndGoogle(allApps, context)
                val folders = categorized.entries.mapNotNull { (category, categoryApps) ->
                    if (categoryApps.size < 2) return@mapNotNull null
                    val sortedApps = when (mode) {
                        SmartDeckSortMode.USAGE -> categoryApps.sortedByDescending {
                            (usageToday[it.targetPackage] ?: 0L) + (usageWeek[it.targetPackage] ?: 0L)
                        }

                        SmartDeckSortMode.INSTALL_DATE -> categoryApps.sortedByDescending {
                            installTimes[it.targetPackage] ?: 0L
                        }

                        SmartDeckSortMode.NAME -> categoryApps.sortedBy {
                            it.title?.toString()?.lowercase(Locale.getDefault()) ?: ""
                        }

                        else -> categoryApps
                    }
                    val folder = FolderInfo().apply { title = category }
                    sortedApps.forEach { app ->
                        app.makeWorkspaceItem(context)?.let { folder.add(it) }
                    }
                    folder.takeIf { it.getContents().isNotEmpty() }
                }
                if (folders.isNotEmpty()) {
                    taskController.model.enqueueModelUpdateTask(
                        AddFoldersWithItemsTask(folders) { },
                    )
                }
            }
        }

        private fun installTimes(context: Context, packages: List<String>): Map<String, Long> {
            val pm = context.packageManager
            val result = mutableMapOf<String, Long>()
            val unresolved = packages.toMutableList()
            try {
                val all = pm.getInstalledPackages(PackageManager.GET_META_DATA)
                val byPackage = all.associateBy { it.packageName }
                unresolved.forEach { pkg ->
                    val info: PackageInfo? = byPackage[pkg]
                    if (info != null) result[pkg] = info.firstInstallTime
                }
            } catch (_: Exception) {
                unresolved.forEach { pkg ->
                    result[pkg] = runCatching {
                        pm.getPackageInfo(pkg, 0).firstInstallTime
                    }.getOrDefault(0L)
                }
            }
            return result
        }
    }

    /**
     * Renames a category folder in place (preview → confirm is handled by the
     * caller passing the final preview string). Returns the applied title.
     */
    fun renameFolder(context: Context, launcher: LawnchairLauncher, folder: FolderInfo, newTitle: String): String {
        val trimmed = newTitle.trim().ifEmpty { folder.title?.toString().orEmpty() }
        folder.setTitle(trimmed, launcher.modelWriter)
        Toast.makeText(context, R.string.smart_deck_renamed, Toast.LENGTH_SHORT).show()
        return trimmed
    }

    /** Merges [source] folder contents into [target], then deletes [source]. */
    fun mergeFolders(launcher: LawnchairLauncher, source: FolderInfo, target: FolderInfo) {
        val writer = launcher.modelWriter
        val items = source.getContents().filterIsInstance<WorkspaceItemInfo>().toList()
        items.forEach { item ->
            val index = target.getContents().size
            writer.addOrMoveItemInDatabase(item, target.id, 0, index % 4, index / 4)
        }
        writer.deleteItemFromDatabase(source, "Smart Decks merge")
        Toast.makeText(launcher, R.string.smart_deck_merged, Toast.LENGTH_SHORT).show()
    }

    /** Entry point used by the settings screen's "Apply now" action. */
    fun applyNow(launcher: LawnchairLauncher) {
        applySmartDecks(launcher)
        maybeWeeklyRefresh(launcher)
        Toast.makeText(launcher, R.string.smart_decks_applied, Toast.LENGTH_SHORT).show()
    }
}
