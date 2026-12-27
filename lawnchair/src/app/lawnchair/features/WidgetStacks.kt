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

import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import app.lawnchair.HeadlessWidgetsManager
import app.lawnchair.LawnchairLauncher
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import com.android.launcher3.R
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * A swipeable stack of widgets in a single cell (#2). The primary widget is
 * the real home-screen widget; secondary widgets are hosted headlessly (their
 * ids persist in device prefs via [HeadlessWidgetsManager]) and layered into
 * the same container. Swipe horizontally across the widget to cycle, or let
 * it auto-rotate when the preference is on.
 */
class WidgetStackContainer(context: Context) : FrameLayout(context) {

    private val widgetViews = mutableListOf<View>()
    private var currentIndex = 0
    private val indicator: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val autoRotateRunnable = object : Runnable {
        override fun run() {
            if (widgetViews.size > 1) show((currentIndex + 1) % widgetViews.size)
            handler.postDelayed(this, AUTO_ROTATE_MS)
        }
    }

    init {
        clipChildren = true
        val density = resources.displayMetrics.density
        indicator = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(4f, 0f, 1f, Color.BLACK)
            val pad = (6 * density).toInt()
            setPadding(pad, pad, pad, pad)
            visibility = View.GONE
        }
        val indicatorParams = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
        )
        addView(indicator, indicatorParams)

        val detector = GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                    if (widgetViews.size < 2 || e1 == null) return false
                    val dx = e2.x - e1.x
                    val threshold = 48 * resources.displayMetrics.density
                    if (abs(dx) < threshold) return false
                    val next = if (dx < 0) currentIndex + 1 else currentIndex - 1
                    show((next + widgetViews.size) % widgetViews.size)
                    return true
                }
            },
        )
        @SuppressLint("ClickableViewAccessibility")
        setOnTouchListener { _, event ->
            detector.onTouchEvent(event)
            false
        }
    }

    fun addWidgetView(view: View) {
        val params = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        view.layoutParams = params
        widgetViews.add(view)
        addView(view, widgetViews.size - 1)
        view.visibility = if (widgetViews.size == 1) View.VISIBLE else View.GONE
        updateIndicator()
    }

    fun show(index: Int) {
        if (widgetViews.isEmpty()) return
        currentIndex = index.coerceIn(0, widgetViews.size - 1)
        widgetViews.forEachIndexed { i, view ->
            view.visibility = if (i == currentIndex) View.VISIBLE else View.GONE
        }
        updateIndicator()
    }

    private fun updateIndicator() {
        if (widgetViews.size < 2) {
            indicator.visibility = View.GONE
            return
        }
        indicator.visibility = View.VISIBLE
        indicator.text = widgetViews.indices.joinToString("") { if (it == currentIndex) "●" else "○" }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (WidgetStacksManager.autoRotateEnabled(context)) {
            handler.removeCallbacks(autoRotateRunnable)
            handler.postDelayed(autoRotateRunnable, AUTO_ROTATE_MS)
        }
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(autoRotateRunnable)
        super.onDetachedFromWindow()
    }

    companion object {
        private const val AUTO_ROTATE_MS = 30_000L
    }
}

/**
 * Builds and manages [WidgetStackContainer] instances. A home widget becomes a
 * stack by setting [LauncherAppWidgetInfo.OPTION_WIDGET_STACK] and storing the
 * secondary provider component names under its app widget id; inflation (see
 * ItemInflater) then wraps it.
 */
object WidgetStacksManager {

    private const val PREFS_NAME = "widget_stacks"
    private const val MAX_SECONDARY = 3

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun isEnabled(context: Context): Boolean = runCatching {
        PreferenceManager2.getInstance(context).widgetStacksEnabled.firstCached()
    }.getOrDefault(false)

    fun autoRotateEnabled(context: Context): Boolean = runCatching {
        PreferenceManager2.getInstance(context).widgetStackAutoRotate.firstCached()
    }.getOrDefault(false)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun secondaryProviders(context: Context, primaryAppWidgetId: Int): List<AppWidgetProviderInfo> {
        val flattened = prefs(context)
            .getString("providers_$primaryAppWidgetId", null)
            ?.split('\n')
            ?.mapNotNull { ComponentName.unflattenFromString(it.trim()) }
            ?.takeIf { it.isNotEmpty() }
            ?: return emptyList()
        val manager = AppWidgetManager.getInstance(context)
        return flattened.mapNotNull { component ->
            manager.getInstalledProvidersForPackage(component.packageName, null)
                .firstOrNull { it.provider == component }
        }
    }

    /** Layers headless secondary widgets into [container]. */
    fun populate(context: Context, container: WidgetStackContainer, primary: LauncherAppWidgetInfo) {
        val secondaries = secondaryProviders(context, primary.appWidgetId)
        if (secondaries.isEmpty()) return
        val headless = HeadlessWidgetsManager.INSTANCE.get(context) ?: return
        secondaries.forEach { info ->
            val key = "stack_${primary.appWidgetId}_${info.provider.flattenToString()}"
            val widget = headless.getWidget(info, key)
            scope.launch {
                try {
                    val view = widget.updates.first()
                    container.addWidgetView(view)
                } catch (_: Exception) {
                    // Widget not bound (needs user approval) — the stack simply
                    // keeps the widgets that could be hosted.
                }
            }
        }
    }

    /**
     * Turns the first home-screen widget into a stack with the next installed
     * widget providers. Returns a user-facing status string.
     */
    fun registerStackOnFirstWidget(launcher: LawnchairLauncher): String {
        val context: Context = launcher
        var primary: LauncherAppWidgetInfo? = null
        launcher.workspace?.mapOverItems { info, _ ->
            if (primary == null && info is LauncherAppWidgetInfo) {
                primary = info
            }
            primary != null
        }
        val primaryInfo = primary ?: return context.getString(R.string.widget_stacks_no_widget)
        val manager = AppWidgetManager.getInstance(context)
        val all = manager.installedProviders
            .filter { it.provider != primaryInfo.providerName }
            .sortedBy { it.provider.flattenToString() }
        val secondaries = all.take(MAX_SECONDARY)
        if (secondaries.isEmpty()) return context.getString(R.string.widget_stacks_no_widget)
        prefs(context).edit()
            .putString(
                "providers_${primaryInfo.appWidgetId}",
                secondaries.joinToString("\n") { it.provider.flattenToString() },
            )
            .apply()
        primaryInfo.options = primaryInfo.options or LauncherAppWidgetInfo.OPTION_WIDGET_STACK
        runCatching { launcher.modelWriter.updateItemInDatabase(primaryInfo) }
        Toast.makeText(context, R.string.widget_stacks_created, Toast.LENGTH_SHORT).show()
        // Re-inflate so the stack appears immediately.
        launcher.recreate()
        return context.getString(R.string.widget_stacks_created)
    }
}
