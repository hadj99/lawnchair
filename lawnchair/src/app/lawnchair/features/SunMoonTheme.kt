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
import app.lawnchair.theme.PictureTheme

/**
 * Sun & Moon auto theme switch (#7): while enabled, the effective picture
 * theme follows the sun — the configured day theme between sunrise and
 * sunset, the night theme otherwise. The day/night verdict is cached for a
 * minute so Compose and the view theme path can consult it freely.
 */
object SunMoonTheme {

    private const val CACHE_MS = 60_000L

    @Volatile
    private var cachedNight: Boolean = false

    @Volatile
    private var cachedAtElapsedMs: Long = 0L

    fun isNightCached(context: Context): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (cachedAtElapsedMs != 0L && now - cachedAtElapsedMs < CACHE_MS) {
            return cachedNight
        }
        val night = runCatching { AstroCore.isNight(context.applicationContext) }.getOrDefault(false)
        cachedNight = night
        cachedAtElapsedMs = now
        return night
    }

    fun invalidate() {
        cachedAtElapsedMs = 0L
    }

    fun resolve(
        context: Context,
        manual: PictureTheme,
        enabled: Boolean,
        dayThemeId: String,
        nightThemeId: String,
    ): PictureTheme {
        if (!enabled) return manual
        return if (isNightCached(context)) {
            PictureTheme.fromString(nightThemeId)
        } else {
            PictureTheme.fromString(dayThemeId)
        }
    }
}
