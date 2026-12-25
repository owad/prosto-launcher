package pl.prosto.launcher

import android.content.Context
import android.content.SharedPreferences

/** Wszystkie ustawienia launchera (SharedPreferences „prosto”). */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("prosto", Context.MODE_PRIVATE)

    private fun edit(block: SharedPreferences.Editor.() -> Unit) = sp.edit().apply(block).apply()

    /** Klucze aplikacji na ekranie głównym, w kolejności wyświetlania. */
    var homeApps: List<String>
        get() = sp.getString("home_apps", "").orEmpty().split('\n').filter { it.isNotBlank() }
        set(value) = edit { putString("home_apps", value.joinToString("\n")) }

    fun customLabel(key: String): String? = sp.getString("label:$key", null)

    fun setCustomLabel(key: String, label: String?) = edit {
        if (label.isNullOrBlank()) remove("label:$key") else putString("label:$key", label.trim())
    }

    /** Klucze aplikacji ukrytych na liście. */
    var hidden: Set<String>
        get() = sp.getStringSet("hidden", null)?.toSet() ?: emptySet()
        set(value) = edit { putStringSet("hidden", value.toSet()) }

    /** Nazwy pakietów „rozpraszaczy” (przed nimi pokazuje się przerwa). */
    var distracting: Set<String>
        get() = sp.getStringSet("distracting", null)?.toSet() ?: emptySet()
        set(value) = edit { putStringSet("distracting", value.toSet()) }

    fun graceUntil(pkg: String): Long = sp.getLong("grace:$pkg", 0L)
    fun setGraceUntil(pkg: String, time: Long) = edit { putLong("grace:$pkg", time) }

    var pauseSeconds: Int
        get() = sp.getInt("pause_seconds", 5)
        set(value) = edit { putInt("pause_seconds", value) }

    var graceMinutes: Int
        get() = sp.getInt("grace_minutes", 10)
        set(value) = edit { putInt("grace_minutes", value) }

    var swipeLeft: String?
        get() = sp.getString("swipe_left", null)
        set(value) = edit { putString("swipe_left", value) }

    var swipeRight: String?
        get() = sp.getString("swipe_right", null)
        set(value) = edit { putString("swipe_right", value) }

    var city: String?
        get() = sp.getString("city", null)
        set(value) = edit { putString("city", value) }

    var latitude: Double?
        get() = sp.getString("lat", null)?.toDoubleOrNull()
        set(value) = edit { putString("lat", value?.toString()) }

    var longitude: Double?
        get() = sp.getString("lon", null)?.toDoubleOrNull()
        set(value) = edit { putString("lon", value?.toString()) }

    var showWeather: Boolean
        get() = sp.getBoolean("show_weather", true)
        set(value) = edit { putBoolean("show_weather", value) }

    var weatherJson: String?
        get() = sp.getString("weather_json", null)
        set(value) = edit { putString("weather_json", value) }

    var weatherTime: Long
        get() = sp.getLong("weather_time", 0L)
        set(value) = edit { putLong("weather_time", value) }

    var showScreenTime: Boolean
        get() = sp.getBoolean("show_screen_time", false)
        set(value) = edit { putBoolean("show_screen_time", value) }

    var showWallpaper: Boolean
        get() = sp.getBoolean("show_wallpaper", true)
        set(value) = edit { putBoolean("show_wallpaper", value) }

    /** 0 = do lewej, 1 = do środka, 2 = do prawej. */
    var alignment: Int
        get() = sp.getInt("alignment", 0)
        set(value) = edit { putInt("alignment", value) }

    /** Aplikacje na ekranie głównym: 0 = u góry, 1 = na środku, 2 = na dole. */
    var verticalAlignment: Int
        get() = sp.getInt("vertical_alignment", 1)
        set(value) = edit { putInt("vertical_alignment", value) }

    var autoKeyboard: Boolean
        get() = sp.getBoolean("auto_keyboard", true)
        set(value) = edit { putBoolean("auto_keyboard", value) }

    var autoOpen: Boolean
        get() = sp.getBoolean("auto_open", true)
        set(value) = edit { putBoolean("auto_open", value) }

    var doubleTapLock: Boolean
        get() = sp.getBoolean("double_tap_lock", true)
        set(value) = edit { putBoolean("double_tap_lock", value) }

    /** Updater.MODE_OFF / MODE_ASK / MODE_AUTO. */
    var updateMode: Int
        get() = sp.getInt("update_mode", Updater.MODE_AUTO)
        set(value) = edit { putInt("update_mode", value) }

    var updateWifiOnly: Boolean
        get() = sp.getBoolean("update_wifi_only", true)
        set(value) = edit { putBoolean("update_wifi_only", value) }

    var updateLastCheck: Long
        get() = sp.getLong("update_last_check", 0L)
        set(value) = edit { putLong("update_last_check", value) }

    /** Ostatni komunikat o aktualizacjach (pokazywany w ustawieniach). */
    var updateStatus: String?
        get() = sp.getString("update_status", null)
        set(value) = edit { putString("update_status", value) }

    /** Kod pobranej, jeszcze niezainstalowanej wersji (−1 = brak). */
    var updateReadyCode: Long
        get() = sp.getLong("update_ready_code", -1L)
        set(value) = edit { putLong("update_ready_code", value) }

    var updateReadyName: String?
        get() = sp.getString("update_ready_name", null)
        set(value) = edit { putString("update_ready_name", value) }

    /** System poprosił o potwierdzenie instalacji — pokaż napis na ekranie głównym. */
    var updateNeedsConfirm: Boolean
        get() = sp.getBoolean("update_needs_confirm", false)
        set(value) = edit { putBoolean("update_needs_confirm", value) }

    var widgetId: Int
        get() = sp.getInt("widget_id", -1)
        set(value) = edit { putInt("widget_id", value) }
}
