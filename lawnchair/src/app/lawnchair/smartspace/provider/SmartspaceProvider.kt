package app.lawnchair.smartspace.provider

import android.app.Activity
import android.content.Context
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import app.lawnchair.smartspace.model.SmartspaceAction
import app.lawnchair.smartspace.model.SmartspaceTarget
import app.lawnchair.ui.preferences.PreferenceActivity
import app.lawnchair.ui.preferences.navigation.Smartspace
import app.lawnchair.util.dropWhileBusy
import com.android.launcher3.R
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.util.DaggerSingletonObject
import com.android.launcher3.util.SafeCloseable
import java.util.Calendar
import javax.inject.Inject
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn

@LauncherAppSingleton
class SmartspaceProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : SafeCloseable {

    val dataSources = listOf(
        SmartspaceWidgetReader(context),
        NativeWeatherProvider(context),
        NextEventProvider(context),
        BatteryStatusProvider(context),
        TorchProvider(context),
        NowPlayingProvider(context),
        UsageDigestProvider(context),
        SunsetSunriseProvider(context),
        NextAlarmProvider(context),
        FocusBudgetProvider(context),
        StepsProvider(context),
        RainSoonProvider(context),
        OnboardingProvider(context),
    )

    private val state = dataSources
        .map { it.targets }
        .reduce { acc, flow -> flow.combine(acc) { a, b -> a + b } }
        .shareIn(
            MainScope(),
            SharingStarted.WhileSubscribed(),
            replay = 1,
        )
    val targets = state
        .map { state ->
            val targets = if (state.requiresSetup.isNotEmpty()) {
                listOf(setupTarget) + state.targets
            } else {
                state.targets
            }
            filterGlanceTargets(targets)
        }

    fun restartAll() {
        dataSources.forEach { it.restart() }
    }

    private fun filterGlanceTargets(targets: List<SmartspaceTarget>): List<SmartspaceTarget> {
        var filtered = targets
        val snoozed = SmartspaceSnooze.snoozedIds(context)
        if (snoozed.isNotEmpty()) {
            filtered = filtered.filterNot { it.id in snoozed }
        }
        if (isQuietHours()) {
            filtered = filtered.filterNot {
                it.id.startsWith("usageDigest") || it.id.startsWith("focusBudget")
            }
        }
        // Native providers replace the equivalent Google widget cards so the
        // same information is never shown twice.
        val ids = filtered.map { it.id }.toSet()
        val hasNativeEvent = ids.any { it.startsWith("nextEvent-") }
        val hasNativeWeather = "nativeWeather" in ids
        if (hasNativeEvent || hasNativeWeather) {
            filtered = filtered.filterNot { target ->
                (hasNativeEvent && target.id == "smartspaceWidgetCard") ||
                    (hasNativeWeather && target.id == "smartspaceWidgetWeather")
            }
        }
        return filtered
    }

    private fun isQuietHours(): Boolean {
        val prefs = PreferenceManager2.getInstance(context)
        if (!prefs.smartspaceQuietHoursEnabled.firstCached()) return false
        val start = prefs.smartspaceQuietStartHour.firstCached()
        val end = prefs.smartspaceQuietEndHour.firstCached()
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (start <= end) hour in start until end else hour >= start || hour < end
    }
    val previewTargets = state
        .map { it.targets }

    private val setupTarget = SmartspaceTarget(
        id = "smartspaceSetup",
        headerAction = SmartspaceAction(
            id = "smartspaceSetupAction",
            title = context.getString(R.string.smartspace_requires_setup),
            intent = PreferenceActivity.createIntent(context, Smartspace),
        ),
        score = 999f,
        featureType = SmartspaceTarget.FeatureType.FEATURE_TIPS,
    )

    suspend fun startSetup(activity: Activity) {
        state
            .map { it.requiresSetup }
            .dropWhileBusy()
            .collect { sources ->
                sources.forEach {
                    it.startSetup(activity)
                    it.onSetupDone()
                }
            }
    }

    override fun close() {
        TODO("Not yet implemented")
    }

    companion object {
        @JvmField val INSTANCE = DaggerSingletonObject(LauncherAppComponent::getSmartspaceProvider)
    }
}
