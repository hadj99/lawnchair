/*
 * Copyright 2021, Lawnchair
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

package app.lawnchair.gestures

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.view.MotionEvent
import androidx.lifecycle.lifecycleScope
import app.lawnchair.LawnchairApp
import app.lawnchair.LawnchairLauncher
import app.lawnchair.gestures.config.GestureHandlerConfig
import app.lawnchair.gestures.handlers.GestureHandler
import app.lawnchair.gestures.handlers.NoOpGestureHandler
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import com.android.launcher3.util.MSDLPlayerWrapper
import com.android.launcher3.util.VibratorWrapper
import com.google.android.msdl.data.model.MSDLToken
import com.patrykmichalik.opto.domain.Preference
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch

class GestureController(private val launcher: LawnchairLauncher) {
    private val prefs = PreferenceManager2.getInstance(launcher)
    private val scope = launcher.lifecycleScope

    private val doubleTapHandler = handler(prefs.doubleTapGestureHandler)
    private val swipeUpHandler = handler(prefs.swipeUpGestureHandler)
    private val swipeDownHandler = handler(prefs.swipeDownGestureHandler)
    private val twoFingerSwipeUpHandler = handler(prefs.twoFingerSwipeUpGestureHandler)
    private val twoFingerSwipeDownHandler = handler(prefs.twoFingerSwipeDownGestureHandler)
    private val homePressHandler = handler(prefs.homePressGestureHandler)
    private val backPressHandler = handler(prefs.backPressGestureHandler)
    private val mMSDLPlayerWrapper = MSDLPlayerWrapper.INSTANCE.get(launcher)

    // Gesture Lab (#9): shake-to-trigger and physical edge swipes..sensor listener
    // stays registered only while LawnchairLauncher is resumed and the opt-in
    // preference is on, so there is no background sensor cost.
    private val sensorManager = launcher.getSystemService(SensorManager::class.java)
    private val shakePeakTimes = mutableListOf<Long>()
    private var lastShakePeakAt = 0L
    private var lastShakeTriggerAt = 0L
    private val shakeListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            onShakeSensorChanged(event)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private var edgeActive = false
    private var edgeTriggered = false
    private var edgeSide = 0
    private var edgeStartX = 0f
    private var edgeStartY = 0f

    /** Starts shake listening when enabled. Safe to call on every resume. */
    fun startGestureLab() {
        if (!prefs.shakeGestureEnabled.firstCached()) {
            sensorManager?.unregisterListener(shakeListener)
            shakePeakTimes.clear()
            return
        }
        val manager = sensorManager ?: return
        val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        manager.unregisterListener(shakeListener)
        manager.registerListener(shakeListener, accelerometer, SensorManager.SENSOR_DELAY_GAME)
    }

    /** Stops shake listening and clears any partial edge gesture. */
    fun stopGestureLab() {
        sensorManager?.unregisterListener(shakeListener)
        shakePeakTimes.clear()
        edgeActive = false
        edgeTriggered = false
        edgeSide = 0
    }

    /**
     * Observes touches for an inward swipe that starts in the physical left or
     * right screen edge. Returns true only after the configured action has been
     * triggered, so ordinary touches keep their existing handling.
     */
    fun handleEdgeGesture(ev: MotionEvent): Boolean {
        if (!prefs.edgeGesturesEnabled.firstCached()) {
            edgeActive = false
            edgeTriggered = false
            return false
        }
        val density = launcher.resources.displayMetrics.density
        val edgeWidth = EDGE_WIDTH_DP * density
        val threshold = EDGE_TRIGGER_DISTANCE_DP * density
        val screenWidth = launcher.resources.displayMetrics.widthPixels.toFloat()
        return when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                edgeSide = when {
                    ev.x <= edgeWidth -> -1
                    ev.x >= screenWidth - edgeWidth -> 1
                    else -> 0
                }
                edgeStartX = ev.x
                edgeStartY = ev.y
                edgeTriggered = false
                edgeActive = edgeSide != 0
                false
            }

            MotionEvent.ACTION_MOVE -> {
                if (!edgeActive) {
                    false
                } else if (edgeTriggered) {
                    true
                } else {
                    val inwardDistance = if (edgeSide < 0) {
                        ev.x - edgeStartX
                    } else {
                        edgeStartX - ev.x
                    }
                    val verticalDistance = abs(ev.y - edgeStartY)
                    if (inwardDistance >= threshold && verticalDistance <= inwardDistance * 1.25f) {
                        val config = if (edgeSide < 0) {
                            prefs.edgeLeftGestureHandler.firstCached()
                        } else {
                            prefs.edgeRightGestureHandler.firstCached()
                        }
                        if (config != GestureHandlerConfig.NoOp) {
                            edgeTriggered = true
                            handle(config)
                            true
                        } else {
                            false
                        }
                    } else {
                        false
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val consumed = edgeTriggered
                edgeActive = false
                edgeTriggered = false
                edgeSide = 0
                consumed
            }

            else -> edgeTriggered
        }
    }

    private fun onShakeSensorChanged(event: SensorEvent) {
        if (!prefs.shakeGestureEnabled.firstCached()) {
            sensorManager?.unregisterListener(shakeListener)
            shakePeakTimes.clear()
            return
        }
        if (event.values.size < 3) return
        val gravity = SensorManager.GRAVITY_EARTH
        val x = event.values[0] / gravity
        val y = event.values[1] / gravity
        val z = event.values[2] / gravity
        val gForce = sqrt(x * x + y * y + z * z) - 1f
        if (gForce < SHAKE_G_FORCE_THRESHOLD) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastShakePeakAt < SHAKE_PEAK_INTERVAL_MS) return
        if (now - lastShakeTriggerAt < SHAKE_COOLDOWN_MS) return
        lastShakePeakAt = now

        shakePeakTimes.removeAll { now - it > SHAKE_WINDOW_MS }
        shakePeakTimes += now
        if (shakePeakTimes.size >= SHAKE_PEAK_COUNT) {
            shakePeakTimes.clear()
            lastShakeTriggerAt = now
            val config = prefs.shakeGestureHandler.firstCached()
            if (config != GestureHandlerConfig.NoOp) {
                handle(config)
            }
        }
    }

    fun onDoubleTap() {
        triggerHandler(doubleTapHandler)
    }

    fun onSwipeUp() {
        triggerHandler(swipeUpHandler)
    }

    fun onSwipeDown() {
        triggerHandler(swipeDownHandler)
    }

    fun onTwoFingerSwipeUp() {
        triggerHandler(twoFingerSwipeUpHandler)
    }

    fun onTwoFingerSwipeDown() {
        triggerHandler(twoFingerSwipeDownHandler)
    }

    fun onHomePressed() {
        triggerHandler(homePressHandler, LawnchairApp.isRecentsEnabled)
    }

    fun onBackPressed() {
        triggerHandler(backPressHandler, false)
    }

    fun handle(handler: GestureHandlerConfig) {
        launcher.lifecycleScope.launch {
            val handler = handler.createHandler(launcher)
            handler.onTrigger(launcher)
        }
    }

    private fun triggerHandler(handlerFlow: Flow<GestureHandler>, withHaptic: Boolean = true) {
        launcher.lifecycleScope.launch {
            val handler = handlerFlow.first()
            if (handler is NoOpGestureHandler) {
                return@launch
            }
            handler.onTrigger(launcher)
            if (withHaptic) {
                mMSDLPlayerWrapper.playToken(MSDLToken.SWIPE_THRESHOLD_INDICATOR)
            }
        }
    }

    private fun handler(pref: Preference<GestureHandlerConfig, String, *>) = pref.get()
        .distinctUntilChanged()
        .map { it.createHandler(launcher) }
        .shareIn(
            scope,
            SharingStarted.Lazily,
            replay = 1,
        )

    private companion object {
        const val EDGE_WIDTH_DP = 28f
        const val EDGE_TRIGGER_DISTANCE_DP = 72f
        const val SHAKE_G_FORCE_THRESHOLD = 1.8f
        const val SHAKE_PEAK_INTERVAL_MS = 120L
        const val SHAKE_WINDOW_MS = 1_000L
        const val SHAKE_PEAK_COUNT = 3
        const val SHAKE_COOLDOWN_MS = 2_000L
    }
}
