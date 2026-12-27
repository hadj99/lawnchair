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
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherSettings
import com.android.launcher3.R
import com.android.launcher3.model.AllAppsList
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.ModelTaskController
import com.android.launcher3.model.data.AppPairInfo
import com.android.launcher3.util.Executors

/**
 * App Pairs in the Dock (#6): creates a one-tap split-screen pair from the two
 * most-used apps and pins it into the first free hotseat slot. Launching uses
 * the platform AppPairsController already wired into ItemClickHandler, so this
 * manager only has to build the [AppPairInfo] and persist it.
 */
object AppPairsManager {

    fun isEnabled(context: Context): Boolean = runCatching {
        PreferenceManager2.getInstance(context).dockAppPairsEnabled.firstCached()
    }.getOrDefault(false)

    /** The two packages that form the suggested pair: most used this week. */
    fun suggestedPairPackages(context: Context): Pair<String, String>? {
        val top = UsageCore.topPackages(context, 7).map { it.first }
        if (top.size < 2) return null
        return top[0] to top[1]
    }

    fun createTopPairInDock(context: Context) {
        val appContext = context.applicationContext
        LauncherAppState.getInstance(appContext).model.enqueueModelUpdateTask(
            CreateDockPairTask(appContext),
        )
    }

    private class CreateDockPairTask(private val context: Context) : com.android.launcher3.LauncherModel.ModelUpdateTask {

        override fun execute(taskController: ModelTaskController, dataModel: BgDataModel, apps: AllAppsList) {
            val pair = suggestedPairPackages(context)
            if (pair == null) {
                toast(R.string.dock_app_pair_need_apps)
                return
            }
            val items = listOf(pair.first, pair.second).mapNotNull { packageName ->
                val appInfo = apps.data.firstOrNull { it.targetPackage == packageName } ?: return@mapNotNull null
                appInfo.makeWorkspaceItem(context)
            }
            if (items.size < 2) {
                toast(R.string.dock_app_pair_need_apps)
                return
            }
            val pairInfo = AppPairInfo(items)
            pairInfo.generateTitle(context)

            val idp = InvariantDeviceProfile.INSTANCE.get(context)
            val perPage = idp.numShownHotseatIcons.coerceAtLeast(1)
            val occupied = mutableSetOf<Pair<Int, Int>>()
            synchronized(dataModel) {
                dataModel.itemsIdMap.forEach { item ->
                    if (item.container == LauncherSettings.Favorites.CONTAINER_HOTSEAT) {
                        occupied.add(item.screenId to item.cellX)
                    }
                }
            }
            var page = 0
            var cellX = -1
            findSlot@ while (true) {
                for (x in 0 until perPage) {
                    if ((page to x) !in occupied) {
                        cellX = x
                        break@findSlot
                    }
                }
                page++
                if (page > 16) break
            }
            if (cellX < 0) {
                toast(R.string.dock_app_pair_dock_full)
                return
            }
            taskController.getModelWriter().addOrMoveItemInDatabase(
                pairInfo,
                LauncherSettings.Favorites.CONTAINER_HOTSEAT,
                page,
                cellX,
                0,
            )
            toast(R.string.dock_app_pair_created)
        }

        private fun toast(messageRes: Int) {
            Executors.MAIN_EXECUTOR.execute {
                Toast.makeText(context, messageRes, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
