package dev.tvhome.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.Log
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

/**
 * A one-line weather readout, e.g. "☀️ 22°  Clear · H 25° L 9°   San Miguel de Allende".
 * Uses Open-Meteo (free, no API key). The city is picked on the TV: select the
 * weather line on Home Base to choose a preset, search for any city, or switch
 * between °F (default) and °C.
 */
object Weather {

    data class City(val name: String, val lat: Double, val lon: Double)

    /** Shown first in the picker. Add a line here for another one-click city. */
    val PRESETS = listOf(
        City("San Miguel de Allende", 20.9144, -100.7452),
        City("Mexico City", 19.4326, -99.1332),
        City("Denver", 39.7392, -104.9903),
    )
    private val DEFAULT_CITY = PRESETS.first()

    private const val PREFS = "weather"
    private const val REFRESH_MS = 30 * 60 * 1000L
    private const val TAG = "HomeBaseWeather"
    private var lastText: String? = null
    private var lastFetch = 0L
    private var lastKey: String? = null
    private val main = Handler(Looper.getMainLooper())

    fun city(context: Context): City {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val name = p.getString("name", null) ?: return DEFAULT_CITY
        return City(
            name,
            p.getFloat("lat", 0f).toDouble(),
            p.getFloat("lon", 0f).toDouble(),
        )
    }

    /** °F unless switched to °C in the weather menu. */
    fun fahrenheit(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("units_f", true)

    private fun setFahrenheit(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("units_f", on).apply()
        lastFetch = 0L
    }

    private fun setCity(context: Context, city: City) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("name", city.name)
            .putFloat("lat", city.lat.toFloat())
            .putFloat("lon", city.lon.toFloat())
            .apply()
        lastFetch = 0L // force a refresh
    }

    /** Shows the cached reading right away and refreshes it if it's older than 30 minutes. */
    fun showIn(view: TextView) {
        val city = city(view.context)
        val f = fahrenheit(view.context)
        val key = "${city.name}|$f"
        if (key == lastKey) lastText?.let { view.text = it } else view.text = city.name
        val fresh = key == lastKey && SystemClock.elapsedRealtime() - lastFetch < REFRESH_MS
        if (fresh) return
        Thread {
            val text = try {
                fetch(city, f)
            } catch (e: Exception) {
                Log.w(TAG, "weather fetch failed", e)
                null
            }
            if (text != null) {
                lastText = text
                lastKey = key
                lastFetch = SystemClock.elapsedRealtime()
                main.post { view.text = text }
            }
        }.start()
    }

    /** Dialog to choose the weather city: presets, or search any city by name. */
    fun showPicker(activity: Activity, onChanged: () -> Unit) {
        val current = city(activity)
        val f = fahrenheit(activity)
        val names = PRESETS.map { if (it.name == current.name) "✓ ${it.name}" else it.name } +
            activity.getString(R.string.weather_search) +
            activity.getString(if (f) R.string.weather_use_c else R.string.weather_use_f)
        AlertDialog.Builder(activity)
            .setTitle(R.string.weather_pick_title)
            .setItems(names.toTypedArray()) { _, which ->
                when {
                    which < PRESETS.size -> {
                        setCity(activity, PRESETS[which])
                        onChanged()
                    }
                    which == PRESETS.size -> showSearch(activity, onChanged)
                    else -> {
                        setFahrenheit(activity, !f)
                        onChanged()
                    }
                }
            }
            .show()
    }

    private fun showSearch(activity: Activity, onChanged: () -> Unit) {
        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            hint = activity.getString(R.string.weather_search_hint)
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.weather_search)
            .setView(input)
            .setPositiveButton(android.R.string.search_go) { _, _ ->
                val query = input.text.toString().trim()
                if (query.isNotEmpty()) search(activity, query, onChanged)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Looks the name up with Open-Meteo's geocoding API and lets you pick a match. */
    private fun search(activity: Activity, query: String, onChanged: () -> Unit) {
        Thread {
            val results = try {
                geocode(query)
            } catch (e: Exception) {
                Log.w(TAG, "geocoding failed", e)
                emptyList()
            }
            main.post {
                if (activity.isFinishing) return@post
                if (results.isEmpty()) {
                    Toast.makeText(activity, R.string.weather_no_results, Toast.LENGTH_LONG).show()
                    return@post
                }
                AlertDialog.Builder(activity)
                    .setTitle(R.string.weather_pick_title)
                    .setItems(results.map { it.second }.toTypedArray()) { _, which ->
                        setCity(activity, results[which].first)
                        onChanged()
                    }
                    .show()
            }
        }.start()
    }

    private fun geocode(query: String): List<Pair<City, String>> {
        val url = URL(
            "https://geocoding-api.open-meteo.com/v1/search?count=8&language=en&format=json&name=" +
                URLEncoder.encode(query, "UTF-8")
        )
        val json = JSONObject(get(url))
        val arr = json.optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val r = arr.getJSONObject(i)
            val name = r.getString("name")
            val label = listOf(name, r.optString("admin1"), r.optString("country"))
                .filter { it.isNotBlank() }.joinToString(", ")
            City(name, r.getDouble("latitude"), r.getDouble("longitude")) to label
        }
    }

    private fun fetch(city: City, fahrenheit: Boolean): String {
        val unit = if (fahrenheit) "&temperature_unit=fahrenheit" else ""
        val url = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=${city.lat}&longitude=${city.lon}" +
                "&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min" +
                "&timezone=auto&forecast_days=1$unit"
        )
        val json = JSONObject(get(url))
        val current = json.getJSONObject("current")
        val daily = json.getJSONObject("daily")
        val temp = current.getDouble("temperature_2m").roundToInt()
        val code = current.getInt("weather_code")
        val hi = daily.getJSONArray("temperature_2m_max").getDouble(0).roundToInt()
        val lo = daily.getJSONArray("temperature_2m_min").getDouble(0).roundToInt()
        val (icon, words) = describe(code)
        val u = if (fahrenheit) "F" else "C"
        return "$icon $temp°$u  $words · H $hi° L $lo°   ${city.name}"
    }

    private fun get(url: URL): String {
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        return try {
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** WMO weather codes, as used by Open-Meteo. */
    private fun describe(code: Int): Pair<String, String> = when (code) {
        0 -> "☀️" to "Clear"
        1, 2 -> "🌤️" to "Partly cloudy"
        3 -> "☁️" to "Cloudy"
        45, 48 -> "🌫️" to "Fog"
        in 51..57 -> "🌦️" to "Drizzle"
        in 61..67, in 80..82 -> "🌧️" to "Rain"
        in 71..77, 85, 86 -> "❄️" to "Snow"
        in 95..99 -> "⛈️" to "Thunderstorms"
        else -> "🌡️" to "—"
    }
}
