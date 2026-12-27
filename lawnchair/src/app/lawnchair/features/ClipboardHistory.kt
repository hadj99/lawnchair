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

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.core.content.getSystemService
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import com.patrykmichalik.opto.core.setBlocking
import org.json.JSONArray

/**
 * Local clipboard history for search (#21). Only plain text up to
 * [MAX_SNIPPET_CHARS] is kept, the history is capped at [MAX_HISTORY] entries,
 * and everything stays in private app storage. Capturing happens from the
 * search provider while the launcher is in the foreground, which is the only
 * time Android lets an app read the clipboard anyway.
 */
object ClipboardHistory {

    private const val PREFS_NAME = "clipboard_history"
    private const val KEY_HISTORY = "history_json"
    private const val MAX_HISTORY = 20
    private const val MAX_SNIPPET_CHARS = 500

    fun isEnabled(context: Context): Boolean = runCatching {
        PreferenceManager2.getInstance(context).clipboardSearchEnabled.firstCached()
    }.getOrDefault(false)

    fun currentClipText(context: Context): String? {
        val manager = context.getSystemService<ClipboardManager>() ?: return null
        val clip: ClipData = manager.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(context)?.toString()
    }

    fun pinned(context: Context): List<String> = runCatching {
        PreferenceManager2.getInstance(context).clipboardPinnedSnippets.firstCached()
            .sorted()
    }.getOrDefault(emptyList())

    fun pinCurrent(context: Context): Boolean {
        val text = currentClipText(context)?.trim()?.take(MAX_SNIPPET_CHARS) ?: return false
        if (text.isEmpty()) return false
        val prefs = PreferenceManager2.getInstance(context)
        val updated = prefs.clipboardPinnedSnippets.firstCached() + text
        return runCatching {
            prefs.clipboardPinnedSnippets.setBlocking(updated)
            true
        }.getOrDefault(false)
    }

    fun history(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    array.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    /** Records the current clipboard text (if new) at the front of the history. */
    fun captureCurrent(context: Context) {
        if (!isEnabled(context)) return
        val text = currentClipText(context)?.trim()?.take(MAX_SNIPPET_CHARS) ?: return
        if (text.isEmpty()) return
        val existing = history(context)
        if (existing.firstOrNull() == text) return
        val updated = (listOf(text) + existing.filter { it != text }).take(MAX_HISTORY)
        save(context, updated)
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_HISTORY)
            .apply()
    }

    /**
     * Snippets matching [query] (pinned first, then history). A blank query
     * returns the most recent few so typing "clipboard …" feels instant.
     */
    fun matches(context: Context, query: String): List<String> {
        val pinned = pinned(context)
        val recent = history(context)
        val all = (pinned + recent.filter { it !in pinned })
        if (query.isBlank()) return all.take(5)
        return all.filter { it.contains(query, ignoreCase = true) }.take(8)
    }

    private fun save(context: Context, snippets: List<String>) {
        val array = JSONArray()
        snippets.forEach { array.put(it) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_HISTORY, array.toString())
            .apply()
    }
}
