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
import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import app.lawnchair.LawnchairLauncher
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import com.android.launcher3.BubbleTextView
import com.android.launcher3.R
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.views.BaseDragLayer

/**
 * Predicted Apps Row (#5): a strip of contextual app predictions sitting
 * above the dock (hotseat), bound from the same
 * [com.android.launcher3.model.data.PredictedContainerInfo] that feeds the
 * hotseat gap-filler. When the row is enabled it replaces gap-filling —
 * predictions live in their own row instead of borrowing dock slots.
 */
class PredictedAppsRowView(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_HORIZONTAL
        clipChildren = false
        clipToPadding = false
        val pad = (8 * resources.displayMetrics.density).toInt()
        setPadding(pad, pad, pad, pad)
        visibility = View.GONE
    }

    constructor(context: Context) : this(context, null)

    fun bind(launcher: LawnchairLauncher, items: List<ItemInfo>) {
        updateBottomMargin(launcher)
        val prefs2 = PreferenceManager2.getInstance(context)
        val count = runCatching { prefs2.predictedAppsRowCount.firstCached() }.getOrDefault(4)
            .coerceIn(1, 8)
        val contextual = runCatching { prefs2.predictedAppsRowContextual.firstCached() }.getOrDefault(true)

        var apps = items.filterIsInstance<WorkspaceItemInfo>()
        if (contextual && apps.size > 1) {
            val ranked = UsageCore.contextualRankedPackages(context)
            if (ranked.isNotEmpty()) {
                val rankIndex = ranked.withIndex().associate { (i, pkg) -> pkg to i }
                apps = apps.sortedBy { item ->
                    val pkg = item.targetPackage ?: item.intent?.component?.packageName ?: ""
                    rankIndex[pkg] ?: Int.MAX_VALUE
                }
            }
        }
        apps = apps.take(count)

        removeAllViews()
        if (apps.isEmpty()) {
            visibility = View.GONE
            return
        }
        val inflater = LayoutInflater.from(context)
        val iconSize = launcher.deviceProfile.iconSizePx.takeIf { it > 0 }
            ?: (76 * resources.displayMetrics.density).toInt()
        val margin = (6 * resources.displayMetrics.density).toInt()
        apps.forEach { item ->
            val icon = inflater.inflate(R.layout.predicted_app_icon, this, false) as BubbleTextView
            icon.applyFromWorkspaceItem(item)
            icon.setOnClickListener(launcher.itemOnClickListener)
            icon.setOnLongClickListener(launcher.allAppsItemLongClickListener)
            val lp = LayoutParams(iconSize, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.setMargins(margin, 0, margin, 0)
            icon.layoutParams = lp
            addView(icon)
        }
        visibility = View.VISIBLE
    }

    fun hide() {
        removeAllViews()
        visibility = View.GONE
    }

    private fun updateBottomMargin(launcher: LawnchairLauncher) {
        val params = layoutParams as? BaseDragLayer.LayoutParams ?: return
        val hotseatHeight = launcher.deviceProfile.hotseatBarSizePx
        val indicatorHeight = resources.getDimensionPixelSize(R.dimen.workspace_page_indicator_height)
        val margin = hotseatHeight + indicatorHeight
        if (params.bottomMargin != margin) {
            params.bottomMargin = margin
            layoutParams = params
        }
    }
}

/** Entry point used by the hotseat prediction controller when new predictions arrive. */
object PredictedAppsRowManager {

    /** Last prediction set handed to [bind], so settings changes can rebind instantly. */
    @Volatile
    private var lastItems: List<ItemInfo> = emptyList()

    fun isEnabled(context: Context): Boolean = runCatching {
        PreferenceManager2.getInstance(context).predictedAppsRowEnabled.firstCached()
    }.getOrDefault(false)

    fun bind(context: Context, items: List<ItemInfo>) {
        lastItems = items.toList()
        val activity = context as? Activity ?: return
        val row = activity.findViewById<PredictedAppsRowView>(R.id.predicted_apps_row) ?: return
        if (!isEnabled(context)) {
            row.hide()
            return
        }
        val launcher = context as? LawnchairLauncher ?: return
        row.bind(launcher, lastItems)
    }

    /**
     * Re-applies the row from the cached prediction set: hides it while the
     * feature is off, otherwise rebinds with the current count/contextual
     * settings. Called on resume and after predicted-row settings change.
     */
    fun refresh(launcher: LawnchairLauncher) {
        val row = launcher.findViewById<PredictedAppsRowView>(R.id.predicted_apps_row) ?: return
        if (!isEnabled(launcher)) {
            row.hide()
            return
        }
        if (lastItems.isNotEmpty()) {
            row.bind(launcher, lastItems)
        }
    }

    fun hide(context: Context) {
        (context as? Activity)?.findViewById<PredictedAppsRowView>(R.id.predicted_apps_row)?.hide()
    }
}
