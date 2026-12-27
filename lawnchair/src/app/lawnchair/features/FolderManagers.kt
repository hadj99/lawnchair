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

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.core.content.getSystemService
import app.lawnchair.BlankActivity
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import com.android.launcher3.LauncherAppState
import com.android.launcher3.R
import com.android.launcher3.model.AllAppsList
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.ModelTaskController
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Living Folders (#23): folders flagged [FolderInfo.FLAG_LIVING] continuously
 * rotate their contents (and therefore their cover app) toward the apps you
 * need most right now — top usage today, refreshed on a throttle from the
 * launcher lifecycle.
 */
object LivingFoldersManager {

    private const val PREFS_NAME = "living_folders"
    private const val KEY_LAST_REFRESH = "last_refresh_elapsed"
    private const val REFRESH_INTERVAL_MS = 15 * 60 * 1000L
    private const val MAX_ITEMS = 12

    fun isEnabled(context: Context): Boolean = runCatching {
        PreferenceManager2.getInstance(context).livingFoldersEnabled.firstCached()
    }.getOrDefault(false)

    fun maybeRefresh(context: Context) {
        if (!isEnabled(context)) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_REFRESH, 0L)
        if (SystemClock.elapsedRealtime() - last < REFRESH_INTERVAL_MS && last != 0L) return
        prefs.edit().putLong(KEY_LAST_REFRESH, SystemClock.elapsedRealtime()).apply()
        refresh(context)
    }

    fun refreshNow(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_REFRESH, SystemClock.elapsedRealtime())
            .apply()
        refresh(context)
    }

    private fun refresh(context: Context) {
        val appContext = context.applicationContext
        LauncherAppState.getInstance(appContext).model.enqueueModelUpdateTask(
            LivingFolderRefreshTask(appContext),
        )
    }

    private class LivingFolderRefreshTask(private val context: Context) : LauncherModelTask {
        override fun execute(taskController: ModelTaskController, dataModel: BgDataModel, apps: AllAppsList) {
            if (!isEnabled(context)) return
            val desiredPackages = UsageCore.topPackages(context, 1)
                .map { it.first }
                .take(MAX_ITEMS)
            if (desiredPackages.isEmpty()) return
            val writer = taskController.getModelWriter()
            synchronized(dataModel) {
                val folders = dataModel.itemsIdMap.filterIsInstance<FolderInfo>()
                    .filter { it.hasOption(FolderInfo.FLAG_LIVING) }
                folders.forEach { folder ->
                    refreshFolder(folder, desiredPackages, apps, writer)
                }
            }
        }

        private fun refreshFolder(
            folder: FolderInfo,
            desiredPackages: List<String>,
            apps: AllAppsList,
            writer: com.android.launcher3.model.ModelWriter,
        ) {
            val existingByPackage = folder.getContents()
                .filterIsInstance<WorkspaceItemInfo>()
                .associateBy { it.intent?.component?.packageName ?: it.targetPackage ?: "" }
            val desiredItems = mutableListOf<WorkspaceItemInfo>()
            desiredPackages.forEach { packageName ->
                val existing = existingByPackage[packageName]
                if (existing != null) {
                    desiredItems.add(existing)
                    return@forEach
                }
                val appInfo = apps.data.firstOrNull {
                    (it as? AppInfo)?.targetPackage == packageName
                } as? AppInfo ?: return@forEach
                val item = appInfo.makeWorkspaceItem(context) ?: return@forEach
                desiredItems.add(item)
            }
            if (desiredItems.isEmpty()) return

            // Remove stale contents, then re-add in the desired order. The first
            // item becomes the folder's cover app (see FolderCoverMode).
            folder.getContents().filterIsInstance<WorkspaceItemInfo>()
                .filter { it !in desiredItems }
                .forEach { writer.deleteItemFromDatabase(it, "Living Folders refresh") }

            val contents = folder.getContents()
            contents.clear()
            contents.addAll(desiredItems)
            desiredItems.forEachIndexed { index, item ->
                writer.addOrMoveItemInDatabase(
                    item,
                    folder.id,
                    0,
                    index % 4,
                    index / 4,
                )
            }
        }
    }
}

/**
 * Locked Folders (#11): folders flagged [FolderInfo.FLAG_LOCKED] ask for the
 * device credential (screen lock / biometric enrolled with the system
 * lockscreen) before opening. No biometric library is bundled — the system
 * credential prompt is the secure, OEM-supported path. A successful unlock
 * is remembered for a short session window so the vault is not annoying.
 */
object FolderLock {

    private const val SESSION_UNLOCK_MS = 60_000L

    @Volatile
    private var unlockedUntilElapsed: Long = 0L

    fun isEnabled(context: Context): Boolean = runCatching {
        PreferenceManager2.getInstance(context).lockedFoldersEnabled.firstCached()
    }.getOrDefault(false)

    fun isLocked(info: FolderInfo): Boolean = info.hasOption(FolderInfo.FLAG_LOCKED)

    fun isSessionUnlocked(): Boolean = SystemClock.elapsedRealtime() < unlockedUntilElapsed

    fun markUnlocked() {
        unlockedUntilElapsed = SystemClock.elapsedRealtime() + SESSION_UNLOCK_MS
    }

    /**
     * Runs [onUnlocked] immediately when the session is already unlocked or no
     * device credential exists; otherwise shows the system credential prompt
     * and only opens the folder when the user authenticates.
     */
    fun requestUnlock(activity: Activity, onUnlocked: Runnable) {
        if (isSessionUnlocked()) {
            onUnlocked.run()
            return
        }
        val keyguard = activity.getSystemService<KeyguardManager>()
        if (keyguard == null || !keyguard.isDeviceSecure) {
            Toast.makeText(activity, R.string.locked_folder_needs_lock, Toast.LENGTH_LONG).show()
            return
        }
        val intent = keyguard.createConfirmDeviceCredentialIntent(
            activity.getString(R.string.locked_folder_unlock_title),
            activity.getString(R.string.locked_folder_unlock_subtitle),
        )
        if (intent == null) {
            // Device reports secure but cannot present a credential prompt;
            // fail closed rather than leaking the folder contents.
            Toast.makeText(activity, R.string.locked_folder_needs_lock, Toast.LENGTH_LONG).show()
            return
        }
        CoroutineScope(Dispatchers.Main).launch {
            val result = BlankActivity.startBlankActivityForResult(activity, intent)
            if (result.resultCode == Activity.RESULT_OK) {
                markUnlocked()
                onUnlocked.run()
            }
        }
    }
}

// The model task base type lives in launcher3; this alias keeps the task
// declaration above readable without another import site.
typealias LauncherModelTask = com.android.launcher3.LauncherModel.ModelUpdateTask
