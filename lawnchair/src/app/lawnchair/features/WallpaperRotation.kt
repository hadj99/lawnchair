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

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.core.content.getSystemService
import androidx.core.graphics.scale
import app.lawnchair.data.wallpaper.Wallpaper
import app.lawnchair.data.wallpaper.service.WallpaperService
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Daily Wallpaper Engine (#12): rotates through the wallpapers Lawnchair has
 * saved (see [WallpaperService]) on a configurable schedule, with an optional
 * per-contextual-profile offset and an optional softening blur. Scheduling
 * uses an inexact alarm that re-arms itself after every rotation, so no
 * persistent service is needed.
 */
object WallpaperRotationManager {

    private const val PREFS_NAME = "wallpaper_rotation"
    private const val KEY_LAST_ROTATION = "last_rotation_elapsed"
    private const val KEY_LAST_INDEX = "last_index"
    private const val REQUEST_CODE = 7841
    private const val TAG = "WallpaperRotation"

    fun isEnabled(context: Context): Boolean = runCatching {
        PreferenceManager2.getInstance(context).dailyWallpaperEnabled.firstCached()
    }.getOrDefault(false)

    fun intervalHours(context: Context): Int = runCatching {
        PreferenceManager2.getInstance(context).dailyWallpaperIntervalHours.firstCached()
    }.getOrDefault(24).coerceAtLeast(1)

    fun savedWallpapers(context: Context): List<Wallpaper> = runCatching {
        WallpaperService.INSTANCE.get(context)?.getTopWallpapers().orEmpty()
    }.getOrDefault(emptyList())

    /** Rotates to the next saved wallpaper. Returns true when one was applied. */
    fun rotateNow(context: Context): Boolean {
        val wallpapers = savedWallpapers(context)
        if (wallpapers.isEmpty()) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastIndex = prefs.getInt(KEY_LAST_INDEX, -1)
        var nextIndex = (lastIndex + 1) % wallpapers.size
        if (runCatching {
                PreferenceManager2.getInstance(context).dailyWallpaperPerProfile.firstCached()
            }.getOrDefault(false)
        ) {
            nextIndex = (nextIndex + ContextualProfiles.wallpaperOffset(context)) % wallpapers.size
        }
        val target = wallpapers[nextIndex]
        val bitmap = decodeWallpaper(target.imagePath) ?: return false
        return try {
            val manager = WallpaperManager.getInstance(context)
            val toApply = if (runCatching {
                    PreferenceManager2.getInstance(context).dailyWallpaperAutoBlur.firstCached()
                }.getOrDefault(false)
            ) {
                soften(bitmap)
            } else {
                bitmap
            }
            manager.setBitmap(toApply, null, true, WallpaperManager.FLAG_SYSTEM)
            prefs.edit()
                .putInt(KEY_LAST_INDEX, nextIndex)
                .putLong(KEY_LAST_ROTATION, SystemClock.elapsedRealtime())
                .apply()
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to rotate wallpaper", e)
            false
        }
    }

    /** Rotates when the configured interval has elapsed since the last rotation. */
    fun maybeRotate(context: Context): Boolean {
        if (!isEnabled(context)) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_ROTATION, 0L)
        val intervalMs = TimeUnit.HOURS.toMillis(intervalHours(context).toLong())
        val now = SystemClock.elapsedRealtime()
        if (last == 0L || now - last >= intervalMs) {
            val rotated = rotateNow(context)
            schedule(context)
            return rotated
        }
        schedule(context)
        return false
    }

    fun schedule(context: Context) {
        val alarmManager = context.getSystemService<AlarmManager>() ?: return
        val intent = Intent(context, WallpaperRotationReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val triggerAt = SystemClock.elapsedRealtime() +
            TimeUnit.HOURS.toMillis(intervalHours(context).toLong())
        runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent)
        }.onFailure { Log.w(TAG, "Failed to schedule wallpaper rotation", it) }
    }

    private fun decodeWallpaper(path: String): Bitmap? {
        val file = File(path)
        if (!file.canRead()) return null
        return runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
    }

    /** Cheap blur: aggressively downscale then upscale with filtering. */
    private fun soften(source: Bitmap): Bitmap {
        val smallWidth = (source.width / 12).coerceAtLeast(1)
        val smallHeight = (source.height / 12).coerceAtLeast(1)
        val small = source.scale(smallWidth, smallHeight)
        return small.scale(source.width, source.height)
    }
}

class WallpaperRotationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (WallpaperRotationManager.isEnabled(context)) {
            // Decoding + applying a wallpaper must not block the broadcast;
            // run it on a short-lived thread and finish async via goAsync.
            val pending = goAsync()
            Thread {
                try {
                    WallpaperRotationManager.rotateNow(context)
                    WallpaperRotationManager.schedule(context)
                } finally {
                    pending.finish()
                }
            }.start()
        }
    }
}

/** Helper for thumbnails in settings (kept tiny to avoid loading full bitmaps). */
fun Wallpaper.previewBitmap(maxSize: Int = 256): Bitmap? {
    val file = File(imagePath)
    if (!file.canRead()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(imagePath, bounds)
    val longest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
    var sample = 1
    while (longest / sample > maxSize) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(imagePath, options)
        ?.let { if (it.width > maxSize || it.height > maxSize) it.scale(maxSize, maxSize) else it }
}

fun Bitmap.toPreviewDrawableBitmap(): Bitmap = this

/** Re-arms the rotation alarm after reboot (#12). */
class WallpaperBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (WallpaperRotationManager.isEnabled(context)) {
            WallpaperRotationManager.schedule(context)
        }
    }
}
