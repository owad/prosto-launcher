package pl.prosto.launcher

import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Ustawienia — zwykła lista wierszy, bez bibliotek. Ikona „Prosto” w systemie otwiera ten ekran. */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var content: LinearLayout
    private var apps: List<AppEntry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.edgeToEdge(this)
        prefs = Prefs(this)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.BLACK)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(48))
        }
        scroll.addView(content)
        setContentView(scroll)
        Ui.applyInsets(scroll)
        Thread {
            val loaded = Apps.load(applicationContext)
            runOnUiThread {
                apps = loaded
                if (!isDestroyed) build()
            }
        }.start()
    }

    override fun onStart() {
        super.onStart()
        Updater.visibleScreens.incrementAndGet()
    }

    override fun onStop() {
        super.onStop()
        Updater.visibleScreens.decrementAndGet()
    }

    override fun onResume() {
        super.onResume()
        Updater.refreshState(this)
        build() // stan uprawnień mógł się zmienić w ustawieniach systemu
    }

    private fun build() {
        content.removeAllViews()
        header("Prosto")
        note("Minimalistyczny ekran główny. Bez reklam i bez subskrypcji.")

        section("Start")
        row(
            "Ekran główny",
            if (isDefaultHome()) "Prosto jest ekranem głównym" else "Dotknij, aby ustawić Prosto jako ekran główny",
        ) { requestHome() }
        row(
            "Usługa Prosto",
            if (FocusService.instance != null) "Włączona"
            else "Wyłączona. Potrzebna do blokady dwuklikiem i do przerwy przed rozpraszaczem otwieranym spoza Prosto",
        ) { explainService() }
        toggle("Dwuklik blokuje ekran", prefs.doubleTapLock) { prefs.doubleTapLock = it }

        section("Rozpraszacze")
        row("Aplikacje z przerwą", distractingSummary()) { pickDistracting() }
        row("Długość przerwy", "${prefs.pauseSeconds} s") {
            choose("Długość przerwy", listOf(3, 5, 10, 15, 30), prefs.pauseSeconds, { "$it s" }) {
                prefs.pauseSeconds = it
            }
        }
        row("Po otwarciu nie przerywaj przez", "${prefs.graceMinutes} min") {
            choose("Bez przerwy przez", listOf(1, 5, 10, 15, 30, 60), prefs.graceMinutes, { "$it min" }) {
                prefs.graceMinutes = it
            }
        }

        section("Ekran główny")
        toggle("Pogoda", prefs.showWeather) { prefs.showWeather = it }
        row("Miasto do pogody", prefs.city ?: "Nie ustawiono") { askCity() }
        toggle("Czas przed ekranem dziś", prefs.showScreenTime && Usage.hasAccess(this)) { on ->
            prefs.showScreenTime = on
            if (on && !Usage.hasAccess(this)) {
                toast("Zezwól Prosto na dostęp do danych o użyciu")
                startSafely(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
        }
        toggle("Tapeta systemowa w tle", prefs.showWallpaper) { prefs.showWallpaper = it }
        row("Wyrównanie w poziomie", alignName(prefs.alignment)) {
            choose("Wyrównanie w poziomie", listOf(0, 1, 2), prefs.alignment, { alignName(it) }) { prefs.alignment = it }
        }
        row("Wyrównanie w pionie", verticalAlignName(prefs.verticalAlignment)) {
            choose("Wyrównanie w pionie", listOf(0, 1, 2), prefs.verticalAlignment, { verticalAlignName(it) }) {
                prefs.verticalAlignment = it
            }
        }
        row("Przesunięcie w lewo otwiera", appName(prefs.swipeLeft)) {
            pickApp("Przesunięcie w lewo") { prefs.swipeLeft = it }
        }
        row("Przesunięcie w prawo otwiera", appName(prefs.swipeRight)) {
            pickApp("Przesunięcie w prawo") { prefs.swipeRight = it }
        }

        section("Lista aplikacji")
        toggle("Klawiatura od razu", prefs.autoKeyboard) { prefs.autoKeyboard = it }
        toggle("Otwieraj, gdy pasuje tylko jedna", prefs.autoOpen) { prefs.autoOpen = it }
        row("Ukryte aplikacje", if (prefs.hidden.isEmpty()) "Brak" else "${prefs.hidden.size}") { pickHidden() }

        section("Gesty")
        note(
            "W górę: lista aplikacji · w dół: powiadomienia · w lewo / w prawo: wybrane aplikacje · " +
                "dwuklik: blokada ekranu · przytrzymaj puste miejsce: widżet, tapeta, ustawienia · " +
                "przytrzymaj aplikację: jej opcje · przytrzymaj i przesuń aplikację na ekranie głównym: " +
                "zmiana kolejności · dotknij zegara: budzik, daty: kalendarz."
        )

        section("Aktualizacje")
        row("Wersja ${Updater.installedVersionName(this)}", prefs.updateStatus ?: "Jeszcze nie sprawdzano") {}
        if (Updater.isDebugBuild(this)) {
            note(
                "To wersja testowa, podpisana innym kluczem niż wydania — nie zaktualizuje się sama. " +
                    "Odinstaluj ją raz i zainstaluj Prosto z wydań (github.com/owad/prosto-launcher/releases); " +
                    "potem aktualizacje przyjdą same."
            )
        }
        row("Automatyczne aktualizacje", updateModeSummary()) {
            choose(
                "Automatyczne aktualizacje",
                listOf(Updater.MODE_AUTO, Updater.MODE_ASK, Updater.MODE_OFF),
                prefs.updateMode,
                { Updater.modeName(it) },
            ) {
                prefs.updateMode = it
                try {
                    UpdateJobService.schedule(this)
                } catch (e: Exception) {
                    // Błąd planowania aktualizacji nie może zamknąć ekranu.
                }
            }
        }
        toggle("Pobieraj tylko przez Wi-Fi", prefs.updateWifiOnly) {
            prefs.updateWifiOnly = it
            try {
                UpdateJobService.schedule(this)
            } catch (e: Exception) {
                // Błąd planowania aktualizacji nie może zamknąć ekranu.
            }
        }
        if (!packageManager.canRequestPackageInstalls()) {
            row(
                "Zezwól na instalowanie aktualizacji",
                "Bez tej zgody Android przy każdej aktualizacji odeśle do ustawień",
            ) {
                startSafely(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }
        }
        row("Sprawdź teraz", null) { checkNow() }
    }

    private fun updateModeSummary(): String {
        val mode = prefs.updateMode
        val base = Updater.modeName(mode)
        return when {
            mode == Updater.MODE_OFF -> base
            mode == Updater.MODE_AUTO && !Updater.silentInstallPossible() ->
                "$base (na Androidzie 11 i starszym system i tak zapyta) · co 12 h"
            else -> "$base · sprawdzanie co 12 h"
        }
    }

    private fun checkNow() {
        toast("Sprawdzam…")
        Thread {
            val outcome = Updater.checkAndPrepare(applicationContext)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                build()
                when (outcome) {
                    is Updater.Outcome.UpToDate -> toast("Masz najnowszą wersję")
                    is Updater.Outcome.Failed -> toast(outcome.message)
                    is Updater.Outcome.Ready -> askInstall(outcome)
                }
            }
        }.start()
    }

    private fun askInstall(ready: Updater.Outcome.Ready) {
        AlertDialog.Builder(this, HomeActivity.DIALOG_THEME)
            .setTitle("Nowa wersja ${ready.versionName}")
            .setMessage(ready.notes.ifBlank { "Zainstalować teraz? Prosto uruchomi się ponownie." })
            .setPositiveButton("Zainstaluj") { _, _ ->
                Thread {
                    val started = Updater.installReady(applicationContext)
                    runOnUiThread {
                        if (!started && !isDestroyed) {
                            toast(prefs.updateStatus ?: "Nie udało się zainstalować")
                            build()
                        }
                    }
                }.start()
            }
            .setNegativeButton("Później", null)
            .show()
    }

    // ---------------------------------------------------------------- akcje

    @Suppress("DEPRECATION")
    private fun isDefaultHome(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return info?.activityInfo?.packageName == packageName
    }

    @Suppress("DEPRECATION")
    private fun requestHome() {
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                try {
                    startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_HOME)
                    return
                } catch (e: Exception) {
                    // niżej: zwykłe ustawienia ekranu głównego
                }
            }
        }
        startSafely(Intent(Settings.ACTION_HOME_SETTINGS))
    }

    private fun explainService() {
        val message = buildString {
            append(
                "Usługa dostępności Prosto wyłącza ekran po dwukliku, rozwija powiadomienia gestem w dół " +
                    "i pokazuje przerwę, gdy rozpraszacz otworzysz spoza Prosto (np. z powiadomienia). " +
                    "Widzi tylko, która aplikacja jest na wierzchu. Nie czyta treści ekranu i niczego nie wysyła."
            )
            if (Build.VERSION.SDK_INT >= 33) {
                append(
                    "\n\nJeśli przełącznik jest wyszarzony: Informacje o aplikacji → ⋮ (prawy górny róg) → " +
                        "„Zezwól na ustawienia z ograniczeniami”, potem wróć do ustawień dostępności."
                )
            }
        }
        AlertDialog.Builder(this, HomeActivity.DIALOG_THEME)
            .setTitle("Usługa Prosto")
            .setMessage(message)
            .setPositiveButton("Dostępność") { _, _ -> startSafely(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNeutralButton("Informacje o aplikacji") { _, _ ->
                startSafely(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
            .setNegativeButton("Zamknij", null)
            .show()
    }

    private fun distractingSummary(): String {
        val set = prefs.distracting
        if (set.isEmpty()) return "Brak. Wybierz aplikacje, przed którymi chcesz chwilę pomyśleć"
        val names = apps.filter { it.pkg in set }.map { it.label }.distinct()
        return if (names.isEmpty()) "${set.size}" else names.joinToString(", ")
    }

    private fun pickDistracting() {
        if (apps.isEmpty()) return toast("Wczytuję aplikacje…")
        val byPkg = apps.distinctBy { it.pkg }.filter { it.pkg != packageName }
        val chosen = prefs.distracting.toMutableSet()
        val checked = BooleanArray(byPkg.size) { byPkg[it].pkg in chosen }
        AlertDialog.Builder(this, HomeActivity.DIALOG_THEME)
            .setTitle("Rozpraszacze")
            .setMultiChoiceItems(byPkg.map { it.label }.toTypedArray(), checked) { _, which, isChecked ->
                if (isChecked) chosen.add(byPkg[which].pkg) else chosen.remove(byPkg[which].pkg)
            }
            .setPositiveButton("Zapisz") { _, _ ->
                prefs.distracting = chosen
                build()
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun pickHidden() {
        val hidden = prefs.hidden
        val hiddenApps = apps.filter { it.key in hidden }
        if (hiddenApps.isEmpty()) return toast("Nie ma ukrytych aplikacji. Ukryjesz je, przytrzymując nazwę na liście.")
        val keep = hidden.toMutableSet()
        val checked = BooleanArray(hiddenApps.size) { true }
        AlertDialog.Builder(this, HomeActivity.DIALOG_THEME)
            .setTitle("Ukryte — odznacz, by pokazać")
            .setMultiChoiceItems(hiddenApps.map { it.label }.toTypedArray(), checked) { _, which, isChecked ->
                if (isChecked) keep.add(hiddenApps[which].key) else keep.remove(hiddenApps[which].key)
            }
            .setPositiveButton("Zapisz") { _, _ ->
                prefs.hidden = keep
                build()
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun pickApp(title: String, onPick: (String?) -> Unit) {
        if (apps.isEmpty()) return toast("Wczytuję aplikacje…")
        val labels = arrayOf("— nic —") + apps.map { it.label }
        AlertDialog.Builder(this, HomeActivity.DIALOG_THEME)
            .setTitle(title)
            .setItems(labels) { _, which ->
                onPick(if (which == 0) null else apps[which - 1].key)
                build()
            }
            .show()
    }

    private fun askCity() {
        val input = EditText(this).apply {
            setText(prefs.city.orEmpty())
            hint = "np. Rzeszów"
            setSingleLine()
        }
        val box = FrameLayout(this).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(input)
        }
        AlertDialog.Builder(this, HomeActivity.DIALOG_THEME)
            .setTitle("Miasto do pogody")
            .setView(box)
            .setPositiveButton("Szukaj") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                Thread {
                    val place = try {
                        Weather.geocode(name)
                    } catch (e: Exception) {
                        null
                    }
                    runOnUiThread {
                        if (place == null) {
                            toast("Nie znalazłem: $name (albo brak internetu)")
                        } else {
                            prefs.city = place.name
                            prefs.latitude = place.lat
                            prefs.longitude = place.lon
                            prefs.weatherJson = null
                            prefs.weatherTime = 0L
                            toast("Pogoda dla: ${place.name}")
                            if (!isDestroyed) build()
                        }
                    }
                }.start()
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun <T> choose(title: String, options: List<T>, current: T, label: (T) -> String, onPick: (T) -> Unit) {
        AlertDialog.Builder(this, HomeActivity.DIALOG_THEME)
            .setTitle(title)
            .setSingleChoiceItems(options.map(label).toTypedArray(), options.indexOf(current)) { dialog, which ->
                onPick(options[which])
                dialog.dismiss()
                build()
            }
            .show()
    }

    // ---------------------------------------------------------------- widoki

    private fun header(s: String) {
        content.addView(text(s, 34f, Color.WHITE).apply {
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setPadding(0, dp(24), 0, dp(4))
        })
    }

    private fun section(s: String) {
        content.addView(text(s.uppercase(), 13f, DIM).apply {
            letterSpacing = 0.12f
            setPadding(0, dp(28), 0, dp(4))
        })
    }

    private fun note(s: String) {
        content.addView(text(s, 14f, DIM).apply { setPadding(0, dp(8), 0, dp(8)) })
    }

    private fun row(title: String, summary: String?, onClick: () -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(12))
            background = selectableBackground()
            setOnClickListener { onClick() }
        }
        box.addView(text(title, 18f, Color.WHITE))
        if (!summary.isNullOrEmpty()) box.addView(text(summary, 14f, DIM))
        content.addView(box)
    }

    private fun toggle(title: String, value: Boolean, onChange: (Boolean) -> Unit) {
        val switch = Switch(this).apply {
            isChecked = value
            isClickable = false
            isFocusable = false
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(12))
            background = selectableBackground()
            setOnClickListener {
                onChange(!switch.isChecked)
                build()
            }
        }
        box.addView(text(title, 18f, Color.WHITE), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(switch)
        content.addView(box)
    }

    private fun text(s: String, size: Float, color: Int) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
    }

    private fun selectableBackground(): Drawable? {
        val value = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return if (value.resourceId != 0) getDrawable(value.resourceId) else null
    }

    // ---------------------------------------------------------------- drobiazgi

    private fun alignName(value: Int): String = when (value) {
        1 -> "Do środka"
        2 -> "Do prawej"
        else -> "Do lewej"
    }

    private fun verticalAlignName(value: Int): String = when (value) {
        0 -> "Do góry"
        2 -> "Do dołu"
        else -> "Do środka"
    }

    private fun appName(key: String?): String =
        if (key == null) "Nic" else apps.firstOrNull { it.key == key }?.label ?: "…"

    private fun dp(value: Int): Int = Ui.dp(this, value)

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun startSafely(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            toast("Nie da się tego otworzyć na tym telefonie")
        }
    }

    companion object {
        private const val REQ_HOME = 21
        private val DIM = 0x99FFFFFF.toInt()
    }
}
