package dev.tvhome.launcher

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * A one-line weather readout for the home screen, e.g. "☀️ 22°  Clear · H 25° L 9°  Mexico City".
 * Uses Open-Meteo (free, no API key). The city follows the TV's time zone,
 * so it switches between Mexico City and Denver when you change the TV's time zone.
 */
object Weather {

    private data class City(val name: String, val lat: Double, val lon: Double, val fahrenheit: Boolean)

    /** Add a line here to support another place. Keys are TV time zones. */
    private val CITIES = mapOf(
        "America/Mexico_City" to City("Mexico City", 19.4326, -99.1332, fahrenheit = false),
        "America/Denver" to City("Denver", 39.7392, -104.9903, fahrenheit = true),
    )
    private val DEFAULT_CITY = CITIES.getValue("America/Mexico_City")

    private const val REFRESH_MS = 30 * 60 * 1000L
    private var lastText: String? = null
    private var lastFetch = 0L
    private var lastCity: City? = null
    private val main = Handler(Looper.getMainLooper())

    /** Shows the cached reading right away and refreshes it if it's older than 30 minutes. */
    fun showIn(view: TextView) {
        val city = CITIES[TimeZone.getDefault().id] ?: DEFAULT_CITY
        lastText?.takeIf { city == lastCity }?.let { view.text = it }
        val fresh = city == lastCity && SystemClock.elapsedRealtime() - lastFetch < REFRESH_MS
        if (fresh) return
        Thread {
            val text = try {
                fetch(city)
            } catch (e: Exception) {
                Log.w("HomeBaseWeather", "weather fetch failed", e)
                null
            }
            if (text != null) {
                lastText = text
                lastCity = city
                lastFetch = SystemClock.elapsedRealtime()
                main.post { view.text = text }
            }
        }.start()
    }

    private fun fetch(city: City): String {
        val unit = if (city.fahrenheit) "&temperature_unit=fahrenheit" else ""
        val url = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=${city.lat}&longitude=${city.lon}" +
                "&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min" +
                "&timezone=auto&forecast_days=1$unit"
        )
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        val body = try {
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
        val json = JSONObject(body)
        val current = json.getJSONObject("current")
        val daily = json.getJSONObject("daily")
        val temp = current.getDouble("temperature_2m").roundToInt()
        val code = current.getInt("weather_code")
        val hi = daily.getJSONArray("temperature_2m_max").getDouble(0).roundToInt()
        val lo = daily.getJSONArray("temperature_2m_min").getDouble(0).roundToInt()
        val (icon, words) = describe(code)
        return "$icon $temp°  $words · H $hi° L $lo°   ${city.name}"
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
