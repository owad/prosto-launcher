package pl.prosto.launcher

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

/** Pogoda z Open-Meteo (bez klucza API). Wywołania sieciowe — tylko poza wątkiem UI. */
object Weather {
    class Place(val name: String, val lat: Double, val lon: Double)

    fun geocode(city: String): Place? {
        val url = "https://geocoding-api.open-meteo.com/v1/search?count=1&language=pl&format=json&name=" +
            URLEncoder.encode(city, "UTF-8")
        val results = JSONObject(get(url)).optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val r = results.getJSONObject(0)
        return Place(r.getString("name"), r.getDouble("latitude"), r.getDouble("longitude"))
    }

    /** Surowy JSON prognozy (zapisywany jako cache w ustawieniach). */
    fun fetch(lat: Double, lon: Double): String = get(
        String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                "&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min" +
                "&timezone=auto&forecast_days=1",
            lat, lon,
        )
    )

    /** „−3° · pochmurno · ↑1° ↓−5°” albo null, gdy cache jest nieczytelny. */
    fun describe(raw: String): String? = try {
        val json = JSONObject(raw)
        val current = json.getJSONObject("current")
        val daily = json.optJSONObject("daily")
        val max = daily?.optJSONArray("temperature_2m_max")?.optDouble(0) ?: Double.NaN
        val min = daily?.optJSONArray("temperature_2m_min")?.optDouble(0) ?: Double.NaN
        buildString {
            append(degrees(current.getDouble("temperature_2m")))
            append(" · ")
            append(codeText(current.getInt("weather_code")))
            if (!max.isNaN() && !min.isNaN()) append(" · ↑").append(degrees(max)).append(" ↓").append(degrees(min))
        }
    } catch (e: Exception) {
        null
    }

    private fun degrees(v: Double): String {
        val r = v.roundToInt()
        return (if (r < 0) "−${-r}" else "$r") + "°"
    }

    /** Kody pogody WMO używane przez Open-Meteo. */
    fun codeText(code: Int): String = when (code) {
        0 -> "bezchmurnie"
        1 -> "przeważnie bezchmurnie"
        2 -> "częściowe zachmurzenie"
        3 -> "pochmurno"
        45, 48 -> "mgła"
        51, 53, 55 -> "mżawka"
        56, 57 -> "marznąca mżawka"
        61, 63, 65 -> "deszcz"
        66, 67 -> "marznący deszcz"
        71, 73, 75 -> "śnieg"
        77 -> "ziarnisty śnieg"
        80, 81, 82 -> "przelotny deszcz"
        85, 86 -> "przelotny śnieg"
        95 -> "burza"
        96, 99 -> "burza z gradem"
        else -> "—"
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("User-Agent", "Prosto-Launcher")
        try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
