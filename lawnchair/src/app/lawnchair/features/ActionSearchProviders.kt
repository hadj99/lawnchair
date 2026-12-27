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
import android.net.Uri
import android.provider.Settings
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import app.lawnchair.search.algorithms.engine.SearchProvider
import app.lawnchair.search.algorithms.engine.SearchResult
import app.lawnchair.search.algorithms.engine.provider.CalculatorSearchProvider
import app.lawnchair.search.algorithms.engine.provider.ContactsSearchProvider
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

/**
 * Action Search (#8): turns the search box into a command line.
 *
 * - "call/message Alice" (and plain contact names) → dial / SMS actions.
 * - curated settings deep links ("wifi", "battery", "data usage", …).
 * - calculator results as an explicit "copy result" action.
 * - unit conversions ("5 km to miles", "100 f to c") as copyable results.
 * - alarms by typing ("alarm 7:30", "set alarm for 6 am").
 */
object ActionSearchProvider : SearchProvider {

    override val id: String = "action_search"

    override fun search(context: Context, query: String): Flow<List<SearchResult>> = flow {
        val prefs2 = PreferenceManager2.getInstance(context)
        if (!prefs2.actionSearchEnabled.firstCached() || query.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val results = mutableListOf<SearchResult.Action>()
        val lowerQuery = query.lowercase(Locale.getDefault())

        // Contacts: explicit call / message actions.
        runCatching {
            ContactsSearchProvider.search(context, query).first()
        }.getOrNull().orEmpty()
            .filterIsInstance<SearchResult.Contact>()
            .take(2)
            .forEach { contactResult ->
                val contact = contactResult.data
                val number = contact.number?.trim().orEmpty()
                if (number.isNotEmpty()) {
                    results.add(SearchResult.Action.CallContact(contact.name ?: number, number))
                    results.add(SearchResult.Action.MessageContact(contact.name ?: number, number))
                }
            }

        // Alarm by typing.
        parseAlarm(query)?.let { results.add(it) }

        // Calculator copy action.
        runCatching {
            CalculatorSearchProvider.search(context, query).first()
        }.getOrNull().orEmpty()
            .filterIsInstance<SearchResult.Calculation>()
            .firstOrNull()
            ?.let { calculation ->
                results.add(
                    SearchResult.Action.CopyText(
                        title = calculation.data.result,
                        text = calculation.data.result,
                        subtitle = calculation.data.equation,
                    ),
                )
            }

        // Unit conversions.
        parseConversion(query)?.let { (title, text) ->
            results.add(SearchResult.Action.CopyText(title = title, text = text, subtitle = query))
        }

        // Curated settings deep links.
        SETTING_DEEP_LINKS.forEach { deepLink ->
            if (lowerQuery == deepLink.keyword || lowerQuery.contains(deepLink.keyword)) {
                results.add(
                    SearchResult.Action.OpenSetting(
                        title = deepLink.title,
                        action = deepLink.action,
                    ),
                )
            }
        }

        emit(results.distinct().take(8))
    }

    internal data class SettingDeepLink(val keyword: String, val title: String, val action: String)

    internal val SETTING_DEEP_LINKS = listOf(
        SettingDeepLink("wi-fi", "Wi-Fi settings", Settings.ACTION_WIFI_SETTINGS),
        SettingDeepLink("wifi", "Wi-Fi settings", Settings.ACTION_WIFI_SETTINGS),
        SettingDeepLink("bluetooth", "Bluetooth settings", Settings.ACTION_BLUETOOTH_SETTINGS),
        SettingDeepLink("battery", "Battery settings", Settings.ACTION_BATTERY_SAVER_SETTINGS),
        SettingDeepLink("display", "Display settings", Settings.ACTION_DISPLAY_SETTINGS),
        SettingDeepLink("sound", "Sound settings", Settings.ACTION_SOUND_SETTINGS),
        SettingDeepLink("volume", "Sound settings", Settings.ACTION_SOUND_SETTINGS),
        SettingDeepLink("apps", "Apps settings", Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS),
        SettingDeepLink("security", "Security settings", Settings.ACTION_SECURITY_SETTINGS),
        SettingDeepLink("accessibility", "Accessibility settings", Settings.ACTION_ACCESSIBILITY_SETTINGS),
        SettingDeepLink("data usage", "Mobile data settings", Settings.ACTION_DATA_USAGE_SETTINGS),
        SettingDeepLink("mobile data", "Mobile data settings", Settings.ACTION_DATA_USAGE_SETTINGS),
        SettingDeepLink("storage", "Storage settings", Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
        SettingDeepLink("about phone", "About phone", Settings.ACTION_DEVICE_INFO_SETTINGS),
        SettingDeepLink("language", "Languages & input", Settings.ACTION_LOCALE_SETTINGS),
        SettingDeepLink("keyboard", "Languages & input", Settings.ACTION_LOCALE_SETTINGS),
        SettingDeepLink("all settings", "Settings", Settings.ACTION_SETTINGS),
    )

    private val ALARM_REGEX = Regex(
        """(?:set\s+alarm\s+for|set\s+alarm|alarm\s+for|alarm)\s+(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm)?""",
        RegexOption.IGNORE_CASE,
    )

    private fun parseAlarm(query: String): SearchResult.Action.SetAlarm? {
        val trimmed = query.trim()
        if (trimmed.equals("alarm", ignoreCase = true) || trimmed.contains("show alarms", ignoreCase = true)) {
            return SearchResult.Action.SetAlarm(hour = -1, minute = 0, label = "Alarms")
        }
        val match = ALARM_REGEX.find(trimmed) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        val amPm = match.groupValues.getOrNull(3).orEmpty()
        if (minute !in 0..59) return null
        if (amPm.isNotEmpty()) {
            if (hour !in 1..12) return null
            hour = when {
                amPm.equals("pm", ignoreCase = true) && hour != 12 -> hour + 12
                amPm.equals("am", ignoreCase = true) && hour == 12 -> 0
                else -> hour
            }
        } else if (hour !in 0..23) {
            return null
        }
        val label = String.format(Locale.getDefault(), "%02d:%02d", hour, minute)
        return SearchResult.Action.SetAlarm(hour = hour, minute = minute, label = label)
    }

    private data class UnitDef(val base: String, val toBase: Double)

    private val LENGTH_UNITS = mapOf(
        "mm" to 0.001, "cm" to 0.01, "m" to 1.0, "meter" to 1.0, "meters" to 1.0,
        "km" to 1000.0, "kilometer" to 1000.0, "kilometers" to 1000.0,
        "in" to 0.0254, "inch" to 0.0254, "inches" to 0.0254,
        "ft" to 0.3048, "foot" to 0.3048, "feet" to 0.3048,
        "yd" to 0.9144, "yard" to 0.9144, "yards" to 0.9144,
        "mi" to 1609.344, "mile" to 1609.344, "miles" to 1609.344,
    )
    private val WEIGHT_UNITS = mapOf(
        "g" to 1.0, "gram" to 1.0, "grams" to 1.0,
        "kg" to 1000.0, "kilogram" to 1000.0, "kilograms" to 1000.0,
        "oz" to 28.349523125, "ounce" to 28.349523125, "ounces" to 28.349523125,
        "lb" to 453.59237, "lbs" to 453.59237, "pound" to 453.59237, "pounds" to 453.59237,
        "t" to 1_000_000.0, "ton" to 1_000_000.0, "tons" to 1_000_000.0,
    )

    private val CONVERSION_REGEX = Regex(
        """^\s*([0-9]+(?:[.,][0-9]+)?)\s*([a-zA-Z°]+)\s+(?:to|in)\s+([a-zA-Z°]+)\s*$""",
        RegexOption.IGNORE_CASE,
    )

    private fun parseConversion(query: String): Pair<String, String>? {
        val match = CONVERSION_REGEX.find(query.trim()) ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val from = normalizeUnit(match.groupValues[2])
        val to = normalizeUnit(match.groupValues[3])
        if (from == to) return null

        // Temperature is affine, handled separately from linear units.
        val tempUnits = setOf("c", "°c", "celsius", "f", "°f", "fahrenheit", "k", "kelvin")
        if (from in tempUnits && to in tempUnits) {
            val converted = convertTemperature(value, from, to)
            val result = formatNumber(converted)
            return "$result ${displayUnit(to)}" to result
        }
        val table = when {
            from in LENGTH_UNITS && to in LENGTH_UNITS -> LENGTH_UNITS
            from in WEIGHT_UNITS && to in WEIGHT_UNITS -> WEIGHT_UNITS
            else -> return null
        }
        val fromFactor = table[from] ?: return null
        val toFactor = table[to] ?: return null
        if (kotlin.math.abs(toFactor) < Double.MIN_VALUE) return null
        val converted = value * fromFactor / toFactor
        val result = formatNumber(converted)
        return "$result ${displayUnit(to)}" to result
    }

    private fun normalizeUnit(unit: String): String {
        val normalized = unit.trim().lowercase(Locale.US)
        return when (normalized) {
            "metre", "metres" -> "m"
            "kilometre", "kilometres" -> "km"
            "centimetre", "centimetres" -> "cm"
            "millimetre", "millimetres" -> "mm"
            else -> normalized
        }
    }

    private fun displayUnit(unit: String): String = when (unit) {
        "c" -> "°C"
        "f" -> "°F"
        "k" -> "K"
        "celsius" -> "°C"
        "fahrenheit" -> "°F"
        "kelvin" -> "K"
        else -> unit
    }

    private fun convertTemperature(value: Double, from: String, to: String): Double {
        fun toCelsius(v: Double, unit: String): Double = when (unit) {
            "f", "°f", "fahrenheit" -> (v - 32) * 5 / 9
            "k", "kelvin" -> v - 273.15
            else -> v
        }
        fun fromCelsius(v: Double, unit: String): Double = when (unit) {
            "f", "°f", "fahrenheit" -> v * 9 / 5 + 32
            "k", "kelvin" -> v + 273.15
            else -> v
        }
        return fromCelsius(toCelsius(value, from), to)
    }

    private fun formatNumber(value: Double): String {
        if (kotlin.math.abs(value) >= 10000 || value == value.toLong().toDouble()) {
            return value.toLong().toString()
        }
        val formatted = String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
        return formatted.ifEmpty { "0" }
    }

    /** Encodes a phone number for tel:/smsto: URIs. */
    fun encodePhoneNumber(number: String): String = Uri.encode(number.filter { it.isDigit() || it == '+' || it == '*' || it == '#' })

    fun dialUri(number: String): Uri = Uri.parse("tel:${encodePhoneNumber(number)}")

    fun smsUri(number: String): Uri = Uri.parse("smsto:${encodePhoneNumber(number)}")
}

/**
 * Clipboard Manager in Search (#21): surfaces pinned snippets and recent
 * clipboard history as copyable actions while searching.
 */
object ClipboardSearchProvider : SearchProvider {

    override val id: String = "clipboard_search"

    override fun search(context: Context, query: String): Flow<List<SearchResult>> = flow {
        if (!ClipboardHistory.isEnabled(context)) {
            emit(emptyList())
            return@flow
        }
        // Capture whatever is currently on the clipboard (foreground-only API).
        runCatching { ClipboardHistory.captureCurrent(context) }
        val pinned = ClipboardHistory.pinned(context).toSet()
        val matches = ClipboardHistory.matches(context, query)
        val results = matches.map { snippet ->
            val isPinned = snippet in pinned
            SearchResult.Action.CopyText(
                title = snippet.lineSequence().firstOrNull()?.take(80) ?: snippet.take(80),
                text = snippet,
                subtitle = if (isPinned) "Pinned · tap to copy" else "Tap to copy",
            )
        }
        emit(results)
    }
}
