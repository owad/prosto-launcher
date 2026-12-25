package pl.prosto.launcher

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.AlarmClock
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import java.util.Collections
import java.util.concurrent.Executors
import kotlin.math.abs

/** Ekran główny: zegar, pogoda, widżet, kilka aplikacji tekstem; w górę — lista z wyszukiwaniem. */
class HomeActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var launcherApps: LauncherApps
    private lateinit var widgetManager: AppWidgetManager
    private lateinit var widgetHost: AppWidgetHost
    private lateinit var gestures: GestureDetector

    private lateinit var root: FrameLayout
    private lateinit var homePanel: LinearLayout
    private lateinit var clock: TextClock
    private lateinit var date: TextClock
    private lateinit var weather: TextView
    private lateinit var screenTime: TextView
    private lateinit var updateLine: TextView
    private lateinit var widgetBox: FrameLayout
    private lateinit var homeApps: LinearLayout
    private lateinit var emptyHint: TextView
    private lateinit var drawer: LinearLayout
    private lateinit var search: EditText
    private lateinit var list: ListView
    private val adapter = AppAdapter()

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var apps: List<AppEntry> = emptyList()
    private var appsLoaded = false
    private var pendingWidgetId = -1
    private var lastWeatherAttempt = 0L
    private var listAtTopOnDown = true

    /** Przeciąganie wiersza na ekranie głównym (zmiana kolejności); null, gdy nic nie przeciągamy. */
    private var drag: HomeDrag? = null
    private var lastDownRawY = 0f

    private val drawerOpen: Boolean get() = drawer.visibility == View.VISIBLE

    private val packageCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = loadApps()
        override fun onPackageAdded(packageName: String, user: UserHandle) = loadApps()
        override fun onPackageChanged(packageName: String, user: UserHandle) = loadApps()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = loadApps()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = loadApps()
    }

    private class Item(val title: String, val action: () -> Unit)

    // ---------------------------------------------------------------- cykl życia

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.edgeToEdge(this)
        setContentView(R.layout.activity_home)
        prefs = Prefs(this)
        pendingWidgetId = savedInstanceState?.getInt(STATE_PENDING_WIDGET, -1) ?: -1

        root = findViewById(R.id.root)
        homePanel = findViewById(R.id.homePanel)
        clock = findViewById(R.id.clock)
        date = findViewById(R.id.date)
        weather = findViewById(R.id.weather)
        screenTime = findViewById(R.id.screenTime)
        updateLine = findViewById(R.id.updateLine)
        widgetBox = findViewById(R.id.widgetBox)
        homeApps = findViewById(R.id.homeApps)
        emptyHint = findViewById(R.id.emptyHint)
        drawer = findViewById(R.id.drawer)
        search = findViewById(R.id.search)
        list = findViewById(R.id.appList)
        Ui.applyInsets(root)

        launcherApps = getSystemService(LauncherApps::class.java)
        launcherApps.registerCallback(packageCallback)
        widgetManager = AppWidgetManager.getInstance(this)
        widgetHost = AppWidgetHost(applicationContext, WIDGET_HOST_ID)

        list.adapter = adapter
        list.setOnItemClickListener { _, view, position, _ -> open(adapter.getItem(position), view) }
        list.setOnItemLongClickListener { _, _, position, _ ->
            appMenu(adapter.getItem(position))
            true
        }
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView, scrollState: Int) {
                if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) hideKeyboard()
            }

            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {}
        })

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = onQuery(s?.toString().orEmpty())
        })
        search.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                adapter.first()?.let { open(it, null) }
                true
            } else {
                false
            }
        }

        homePanel.setOnLongClickListener {
            homeMenu()
            true
        }
        clock.setOnClickListener { startSafely(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
        date.setOnClickListener {
            startSafely(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
        }

        gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                listAtTopOnDown = !list.canScrollVertically(-1)
                return false
            }

            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                val start = e1 ?: return false
                if (!drawerOpen && isOverWidget(start)) return false
                val dx = e2.rawX - start.rawX
                val dy = e2.rawY - start.rawY
                if (abs(dy) > abs(dx)) {
                    if (abs(dy) < dp(60) || abs(velocityY) < 400) return false
                    if (drawerOpen) {
                        if (dy > 0 && listAtTopOnDown) closeDrawer()
                    } else if (dy < 0) {
                        openDrawer()
                    } else {
                        expandNotifications()
                    }
                } else if (!drawerOpen) {
                    if (abs(dx) < dp(80) || abs(velocityX) < 400) return false
                    openKey(if (dx < 0) prefs.swipeLeft else prefs.swipeRight)
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (drawerOpen || !prefs.doubleTapLock || isOverWidget(e)) return false
                lockScreen()
                return true
            }
        })

        updateLine.setOnClickListener { installUpdateNow() }

        showWidget()
        loadApps()
        Updater.refreshState(this)
        try {
            UpdateJobService.schedule(this)
        } catch (e: Exception) {
            // Błąd planowania aktualizacji nie może zamknąć ekranu.
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // Podczas przeciągania wiersza gesty (lista w górę, powiadomienia) są wyłączone.
        if (drag == null) gestures.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onStart() {
        super.onStart()
        Updater.visibleScreens.incrementAndGet()
        try {
            widgetHost.startListening()
        } catch (e: Exception) {
        }
    }

    override fun onResume() {
        super.onResume()
        applyLook()
        if (appsLoaded) {
            adapter.refresh()
            renderHome()
        }
        updateWeather()
        updateScreenTime()
        updateUpdateLine()
    }

    override fun onStop() {
        super.onStop()
        Updater.visibleScreens.decrementAndGet()
        try {
            widgetHost.stopListening()
        } catch (e: Exception) {
        }
        drag?.cancel()
        // Po powrocie z aplikacji zawsze ekran główny, nie lista.
        if (drawerOpen) closeDrawer(animate = false)
        // Tryb „Instaluj samodzielnie”: aktualizacja, gdy żaden ekran Prosto nie jest widoczny
        // (ustawienia i przerwa startują przed tym onStop, więc są już policzone).
        if (prefs.updateMode == Updater.MODE_AUTO && !prefs.updateNeedsConfirm &&
            Updater.visibleScreens.get() == 0 &&
            !Updater.isDebugBuild(this) && Updater.readyName(this) != null && !io.isShutdown
        ) {
            io.execute { Updater.installReady(applicationContext) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (drawerOpen) closeDrawer()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (drawerOpen) closeDrawer()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_PENDING_WIDGET, pendingWidgetId)
    }

    override fun onDestroy() {
        launcherApps.unregisterCallback(packageCallback)
        io.shutdown()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- aplikacje

    private fun loadApps() {
        if (io.isShutdown) return
        io.execute {
            val loaded = Apps.load(applicationContext)
            main.post {
                if (isDestroyed) return@post
                apps = loaded
                appsLoaded = true
                adapter.refresh()
                renderHome()
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility") // klik obsługuje widok; dotyk tylko podczas przeciągania
    private fun renderHome() {
        drag?.cancel()
        homeApps.removeAllViews()
        val byKey = apps.associateBy { it.key }
        val entries = prefs.homeApps.mapNotNull { byKey[it] }
        val gravity = rowGravity()
        for (app in entries) {
            val row = layoutInflater.inflate(R.layout.item_home_app, homeApps, false) as TextView
            row.text = app.label
            row.gravity = gravity
            row.tag = app.key
            row.setOnClickListener { open(app, it) }
            // Przytrzymaj i przesuń: zmiana kolejności. Przytrzymaj i puść w miejscu: menu aplikacji.
            row.setOnLongClickListener {
                startDrag(row, app)
                true
            }
            row.setOnTouchListener { view, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) lastDownRawY = event.rawY
                val active = drag
                if (active != null && active.row === view) active.onTouch(event) else false
            }
            homeApps.addView(row)
        }
        emptyHint.gravity = gravity
        emptyHint.visibility = if (appsLoaded && entries.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun open(app: AppEntry, source: View?) {
        hideKeyboard()
        Mindful.open(this, app, source)
    }

    private fun openKey(key: String?) {
        if (key == null) return
        val app = apps.firstOrNull { it.key == key } ?: return toast("Tej aplikacji już nie ma")
        open(app, null)
    }

    // ---------------------------------------------------------------- lista (szuflada)

    private fun openDrawer() {
        if (drawerOpen) return
        search.setText("")
        adapter.setQuery("")
        list.setSelection(0)
        homePanel.visibility = View.INVISIBLE
        drawer.visibility = View.VISIBLE
        drawer.alpha = 0f
        drawer.translationY = dp(48).toFloat()
        drawer.animate().alpha(1f).translationY(0f).setDuration(180).start()
        if (prefs.autoKeyboard) showKeyboard()
    }

    private fun closeDrawer(animate: Boolean = true) {
        hideKeyboard()
        drawer.animate().cancel()
        drawer.visibility = View.GONE
        search.setText("")
        homePanel.visibility = View.VISIBLE
        if (animate) {
            homePanel.alpha = 0f
            homePanel.animate().alpha(1f).setDuration(150).start()
        } else {
            homePanel.alpha = 1f
        }
    }

    private fun onQuery(text: String) {
        adapter.setQuery(text)
        if (drawerOpen && prefs.autoOpen && text.isNotBlank() && adapter.count == 1) open(adapter.getItem(0), null)
    }

    private fun showKeyboard() {
        search.requestFocus()
        search.postDelayed({
            if (Build.VERSION.SDK_INT >= 30) {
                search.windowInsetsController?.show(WindowInsets.Type.ime())
            } else {
                getSystemService(InputMethodManager::class.java).showSoftInput(search, InputMethodManager.SHOW_IMPLICIT)
            }
        }, 80)
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(search.windowToken, 0)
        search.clearFocus()
    }

    private inner class AppAdapter : BaseAdapter() {
        private var shown: List<AppEntry> = emptyList()
        private var query = ""

        fun setQuery(q: String) {
            query = q
            refresh()
        }

        fun refresh() {
            val hidden = prefs.hidden
            val q = Apps.normalize(query.trim())
            val visible = apps.filter { it.key !in hidden }
            shown = if (q.isEmpty()) {
                visible
            } else {
                visible.filter { it.searchKey.contains(q) }.sortedBy { rank(it.searchKey, q) }
            }
            notifyDataSetChanged()
        }

        private fun rank(name: String, q: String): Int = when {
            name.startsWith(q) -> 0
            name.contains(" $q") -> 1
            else -> 2
        }

        fun first(): AppEntry? = shown.firstOrNull()

        override fun getCount(): Int = shown.size

        override fun getItem(position: Int): AppEntry = shown[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = (convertView as? TextView)
                ?: layoutInflater.inflate(R.layout.item_app, parent, false) as TextView
            val app = shown[position]
            view.text = if (app.isWork) "${app.label}  (praca)" else app.label
            view.gravity = rowGravity()
            return view
        }
    }

    // ---------------------------------------------------------------- przeciąganie na ekranie głównym

    private fun startDrag(row: View, app: AppEntry) {
        if (homeApps.childCount < 2) {
            homeAppMenu(app)
            return
        }
        row.isPressed = false
        drag = HomeDrag(row, app, homeApps.indexOfChild(row), lastDownRawY)
    }

    /**
     * Jedno przeciąganie: wiersz jedzie za palcem, pozostałe robią mu miejsce.
     * Puszczenie bez ruchu = menu aplikacji (jak dotąd przy przytrzymaniu).
     */
    private inner class HomeDrag(val row: View, val app: AppEntry, val from: Int, val startRawY: Float) {
        private val count = homeApps.childCount
        private val tops = IntArray(count) { homeApps.getChildAt(it).top }
        private val heights = IntArray(count) { homeApps.getChildAt(it).height }
        private val keys = List(count) { homeApps.getChildAt(it).tag as String }
        private val slop = ViewConfiguration.get(this@HomeActivity).scaledTouchSlop
        private var moved = false
        private var to = from

        init {
            row.pivotX = when (prefs.alignment) {
                1 -> row.width / 2f
                2 -> row.width.toFloat()
                else -> 0f
            }
            row.pivotY = row.height / 2f
            row.animate().scaleX(1.08f).scaleY(1.08f).setDuration(120).start()
            forOthers { it.animate().alpha(0.45f).setDuration(120).start() }
        }

        fun onTouch(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> move(event.rawY)
                MotionEvent.ACTION_UP -> finish()
                MotionEvent.ACTION_CANCEL -> cancel()
            }
            return true
        }

        private fun move(rawY: Float) {
            if (abs(rawY - startRawY) > slop) moved = true
            val minDy = (tops[0] - tops[from]).toFloat()
            val maxDy = (tops[count - 1] + heights[count - 1] - tops[from] - heights[from]).toFloat()
            val dy = (rawY - startRawY).coerceIn(minDy, maxDy)
            row.translationY = dy
            val target = Reorder.targetIndex(tops, heights, from, tops[from] + heights[from] / 2f + dy)
            if (target != to) {
                to = target
                val gap = heights[from].toFloat()
                for (i in 0 until count) {
                    if (i == from) continue
                    val shift = when {
                        from < to && i in (from + 1)..to -> -gap
                        to < from && i in to until from -> gap
                        else -> 0f
                    }
                    homeApps.getChildAt(i).animate().translationY(shift).setDuration(120).start()
                }
            }
        }

        private fun finish() {
            drag = null
            if (!moved) {
                restore()
                homeAppMenu(app)
                return
            }
            if (to == from) {
                restore()
                return
            }
            // Dosuń wiersz na nowe miejsce, zapisz kolejność i narysuj ekran od nowa.
            val finalDy = if (to > from) {
                (tops[to] + heights[to] - tops[from] - heights[from]).toFloat()
            } else {
                (tops[to] - tops[from]).toFloat()
            }
            row.animate().translationY(finalDy).scaleX(1f).scaleY(1f).setDuration(120).withEndAction {
                if (isDestroyed) return@withEndAction
                prefs.homeApps = Reorder.reorderHome(prefs.homeApps, keys, from, to)
                renderHome()
            }.start()
        }

        fun cancel() {
            if (drag === this) drag = null
            restore()
        }

        private fun restore() {
            row.animate().translationY(0f).scaleX(1f).scaleY(1f).setDuration(120).start()
            forOthers { it.animate().translationY(0f).alpha(1f).setDuration(120).start() }
        }

        private fun forOthers(action: (View) -> Unit) {
            for (i in 0 until homeApps.childCount) {
                val child = homeApps.getChildAt(i)
                if (child !== row) action(child)
            }
        }
    }

    // ---------------------------------------------------------------- aktualizacje

    private fun updateUpdateLine() {
        val name = Updater.readyName(this)
        val show = name != null && (prefs.updateMode != Updater.MODE_AUTO || prefs.updateNeedsConfirm)
        updateLine.visibility = if (show) View.VISIBLE else View.GONE
        if (show) updateLine.text = "Nowa wersja Prosto $name · dotknij, aby zainstalować"
    }

    private fun installUpdateNow() {
        toast("Instaluję aktualizację…")
        if (io.isShutdown) return
        io.execute {
            val started = Updater.installReady(applicationContext)
            main.post {
                if (isDestroyed) return@post
                if (!started) toast(prefs.updateStatus ?: "Nie udało się zainstalować aktualizacji", long = true)
                updateUpdateLine()
            }
        }
    }

    // ---------------------------------------------------------------- menu

    private fun menu(title: String, items: List<Item>) {
        AlertDialog.Builder(this, DIALOG_THEME)
            .setTitle(title)
            .setItems(items.map { it.title }.toTypedArray()) { _, which -> items[which].action() }
            .show()
    }

    private fun appMenu(app: AppEntry) {
        val onHome = app.key in prefs.homeApps
        menu(
            app.label,
            listOf(
                if (onHome) Item("Usuń z ekranu głównego") { removeFromHome(app) }
                else Item("Dodaj do ekranu głównego") { addToHome(app) },
                Item("Zmień nazwę") { rename(app) },
                distractingItem(app),
                if (app.key in prefs.hidden) Item("Pokaż na liście") { setHidden(app, false) }
                else Item("Ukryj na liście") { setHidden(app, true) },
                Item("Informacje o aplikacji") { appInfo(app) },
                Item("Odinstaluj") { uninstall(app) },
            ),
        )
    }

    private fun homeAppMenu(app: AppEntry) {
        val keys = prefs.homeApps
        val index = keys.indexOf(app.key)
        val items = mutableListOf<Item>()
        if (index > 0) items += Item("Przesuń wyżej") { moveHome(app, -1) }
        if (index >= 0 && index < keys.size - 1) items += Item("Przesuń niżej") { moveHome(app, 1) }
        items += Item("Zmień nazwę") { rename(app) }
        items += distractingItem(app)
        items += Item("Usuń z ekranu głównego") { removeFromHome(app) }
        items += Item("Informacje o aplikacji") { appInfo(app) }
        menu(app.label, items)
    }

    private fun homeMenu() {
        val items = mutableListOf<Item>()
        val hasWidget = prefs.widgetId != -1
        items += Item(if (hasWidget) "Zmień widżet" else "Dodaj widżet") { pickWidget() }
        if (hasWidget) items += Item("Usuń widżet") { removeWidget() }
        items += Item("Tapeta") { startSafely(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Tapeta")) }
        items += Item("Ustawienia Prosto") { startActivity(Intent(this, SettingsActivity::class.java)) }
        menu(getString(R.string.app_name), items)
    }

    private fun distractingItem(app: AppEntry): Item =
        if (app.pkg in prefs.distracting) Item("Nie rób przerwy przed tą aplikacją") { setDistracting(app, false) }
        else Item("Rozpraszacz: przerwa przed otwarciem") { setDistracting(app, true) }

    private fun addToHome(app: AppEntry) {
        val keys = prefs.homeApps
        if (keys.size >= MAX_HOME_APPS) return toast("Na ekranie głównym mieści się $MAX_HOME_APPS aplikacji")
        prefs.homeApps = keys + app.key
        renderHome()
        toast("Dodano: ${app.label}")
    }

    private fun removeFromHome(app: AppEntry) {
        prefs.homeApps = prefs.homeApps - app.key
        renderHome()
    }

    private fun moveHome(app: AppEntry, delta: Int) {
        val keys = prefs.homeApps.toMutableList()
        val from = keys.indexOf(app.key)
        val to = from + delta
        if (from < 0 || to !in keys.indices) return
        Collections.swap(keys, from, to)
        prefs.homeApps = keys
        renderHome()
    }

    private fun rename(app: AppEntry) {
        val input = EditText(this).apply {
            setText(app.label)
            setSelection(text.length)
            setSingleLine()
        }
        val box = FrameLayout(this).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(input)
        }
        AlertDialog.Builder(this, DIALOG_THEME)
            .setTitle("Zmień nazwę")
            .setView(box)
            .setPositiveButton("Zapisz") { _, _ ->
                val name = input.text.toString().trim()
                prefs.setCustomLabel(app.key, name.takeIf { it.isNotEmpty() && it != app.originalLabel })
                loadApps()
            }
            .setNeutralButton("Oryginalna") { _, _ ->
                prefs.setCustomLabel(app.key, null)
                loadApps()
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun setHidden(app: AppEntry, hide: Boolean) {
        prefs.hidden = if (hide) prefs.hidden + app.key else prefs.hidden - app.key
        adapter.refresh()
    }

    private fun setDistracting(app: AppEntry, on: Boolean) {
        prefs.distracting = if (on) prefs.distracting + app.pkg else prefs.distracting - app.pkg
        if (!on) return
        if (FocusService.instance != null) {
            toast("Przed otwarciem „${app.label}” będzie chwila przerwy")
        } else {
            toast("Przerwa zadziała przy otwieraniu z Prosto. Włącz usługę Prosto w ustawieniach, by działała wszędzie.", long = true)
        }
    }

    private fun appInfo(app: AppEntry) {
        try {
            launcherApps.startAppDetailsActivity(ComponentName(app.pkg, app.cls), app.user, null, null)
        } catch (e: Exception) {
            toast("Nie da się otworzyć informacji o aplikacji")
        }
    }

    private fun uninstall(app: AppEntry) {
        startSafely(
            Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}"))
                .putExtra(Intent.EXTRA_USER, app.user)
        )
    }

    // ---------------------------------------------------------------- gesty systemowe

    private fun lockScreen() {
        if (FocusService.instance?.lockScreen() == true) return
        if (Build.VERSION.SDK_INT < 28) return toast("Blokada dwuklikiem wymaga Androida 9 lub nowszego")
        AlertDialog.Builder(this, DIALOG_THEME)
            .setTitle("Blokada dwuklikiem")
            .setMessage("Żeby dwuklik wyłączał ekran, włącz usługę „Prosto” w ustawieniach dostępności.")
            .setPositiveButton("Otwórz ustawienia") { _, _ -> startSafely(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNeutralButton("Wyłącz dwuklik") { _, _ -> prefs.doubleTapLock = false }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    @SuppressLint("WrongConstant", "PrivateApi")
    private fun expandNotifications() {
        if (FocusService.instance?.openNotifications() == true) return
        try {
            val statusBar = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(statusBar)
        } catch (e: Exception) {
        }
    }

    // ---------------------------------------------------------------- widżet

    private fun isOverWidget(e: MotionEvent): Boolean {
        if (widgetBox.visibility != View.VISIBLE) return false
        val location = IntArray(2)
        widgetBox.getLocationOnScreen(location)
        return e.rawX >= location[0] && e.rawX < location[0] + widgetBox.width &&
            e.rawY >= location[1] && e.rawY < location[1] + widgetBox.height
    }

    private fun pickWidget() {
        val providers = widgetManager.installedProviders
            .map { it to widgetTitle(it) }
            .sortedBy { it.second.lowercase() }
        if (providers.isEmpty()) return toast("Brak dostępnych widżetów")
        AlertDialog.Builder(this, DIALOG_THEME)
            .setTitle("Wybierz widżet")
            .setItems(providers.map { it.second }.toTypedArray()) { _, which -> bindWidget(providers[which].first) }
            .show()
    }

    @Suppress("DEPRECATION")
    private fun widgetTitle(info: AppWidgetProviderInfo): String {
        val label = info.loadLabel(packageManager).orEmpty()
        val appName = try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(info.provider.packageName, 0)
            ).toString()
        } catch (e: Exception) {
            info.provider.packageName
        }
        return if (label.isBlank() || label == appName) appName else "$appName — $label"
    }

    private fun bindWidget(info: AppWidgetProviderInfo) {
        val id = widgetHost.allocateAppWidgetId()
        pendingWidgetId = id
        if (widgetManager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) {
            configureWidget(id)
        } else {
            startActivityForResult(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile),
                REQ_BIND,
            )
        }
    }

    private fun configureWidget(id: Int) {
        val info = widgetManager.getAppWidgetInfo(id)
        if (info?.configure != null) {
            try {
                widgetHost.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIGURE, null)
                return
            } catch (e: Exception) {
                // Konfiguracja niedostępna — wstaw widżet bez niej.
            }
        }
        placeWidget(id)
    }

    private fun placeWidget(id: Int) {
        val old = prefs.widgetId
        if (old != -1 && old != id) widgetHost.deleteAppWidgetId(old)
        prefs.widgetId = id
        pendingWidgetId = -1
        showWidget()
    }

    private fun discardWidget(id: Int) {
        if (id != -1 && id != prefs.widgetId) widgetHost.deleteAppWidgetId(id)
        pendingWidgetId = -1
    }

    private fun removeWidget() {
        val id = prefs.widgetId
        if (id != -1) widgetHost.deleteAppWidgetId(id)
        prefs.widgetId = -1
        showWidget()
    }

    @Suppress("DEPRECATION")
    private fun showWidget() {
        widgetBox.removeAllViews()
        val id = prefs.widgetId
        val info = if (id != -1) widgetManager.getAppWidgetInfo(id) else null
        if (info == null) {
            if (id != -1) prefs.widgetId = -1
            widgetBox.visibility = View.GONE
            return
        }
        val view = widgetHost.createView(applicationContext, id, info)
        val metrics = resources.displayMetrics
        val height = info.minHeight.coerceIn(dp(56), metrics.heightPixels * 2 / 5)
        widgetBox.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height))
        widgetBox.visibility = View.VISIBLE
        val widthDp = ((metrics.widthPixels - dp(64)) / metrics.density).toInt()
        val heightDp = (height / metrics.density).toInt()
        view.updateAppWidgetSize(Bundle(), widthDp, heightDp, widthDp, heightDp)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId) ?: pendingWidgetId
        when (requestCode) {
            REQ_BIND -> if (resultCode == RESULT_OK) configureWidget(id) else discardWidget(id)
            REQ_CONFIGURE -> if (resultCode == RESULT_OK) placeWidget(id) else discardWidget(id)
        }
    }

    // ---------------------------------------------------------------- wygląd, pogoda, czas

    private fun rowGravity(): Int = Gravity.CENTER_VERTICAL or when (prefs.alignment) {
        1 -> Gravity.CENTER_HORIZONTAL
        2 -> Gravity.END
        else -> Gravity.START
    }

    private fun applyLook() {
        if (prefs.showWallpaper) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            root.setBackgroundColor(getColor(R.color.scrim))
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            root.setBackgroundColor(Color.BLACK)
        }
        val gravity = rowGravity()
        for (view in listOf(clock, date, weather, screenTime, updateLine)) view.gravity = gravity
        homeApps.gravity = when (prefs.verticalAlignment) {
            0 -> Gravity.TOP
            2 -> Gravity.BOTTOM
            else -> Gravity.CENTER_VERTICAL
        }
    }

    private fun updateWeather() {
        val lat = prefs.latitude
        val lon = prefs.longitude
        if (!prefs.showWeather || lat == null || lon == null) {
            weather.visibility = View.GONE
            return
        }
        showWeatherText()
        val now = System.currentTimeMillis()
        if (now - prefs.weatherTime < WEATHER_TTL || now - lastWeatherAttempt < WEATHER_RETRY) return
        lastWeatherAttempt = now
        if (io.isShutdown) return
        io.execute {
            try {
                val raw = Weather.fetch(lat, lon)
                prefs.weatherJson = raw
                prefs.weatherTime = System.currentTimeMillis()
                main.post { if (!isDestroyed) showWeatherText() }
            } catch (e: Exception) {
                // Brak sieci — zostaje ostatnia znana pogoda.
            }
        }
    }

    private fun showWeatherText() {
        val text = prefs.weatherJson?.let { Weather.describe(it) }
        weather.text = text.orEmpty()
        weather.visibility = if (text == null) View.GONE else View.VISIBLE
    }

    private fun updateScreenTime() {
        if (!prefs.showScreenTime || io.isShutdown) {
            screenTime.visibility = View.GONE
            return
        }
        io.execute {
            val ms = try {
                Usage.today(applicationContext)
            } catch (e: Exception) {
                null
            }
            main.post {
                if (isDestroyed) return@post
                if (ms == null) {
                    screenTime.visibility = View.GONE
                } else {
                    screenTime.text = "Dziś przed ekranem: ${Usage.format(ms)}"
                    screenTime.visibility = View.VISIBLE
                }
            }
        }
    }

    // ---------------------------------------------------------------- drobiazgi

    private fun dp(value: Int): Int = Ui.dp(this, value)

    private fun toast(message: String, long: Boolean = false) {
        Toast.makeText(this, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }

    private fun startSafely(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            toast("Nie da się tego otworzyć")
        }
    }

    companion object {
        val DIALOG_THEME = android.R.style.Theme_Material_Dialog_Alert
        private const val WIDGET_HOST_ID = 1024
        private const val REQ_BIND = 11
        private const val REQ_CONFIGURE = 12
        private const val MAX_HOME_APPS = 10
        private const val STATE_PENDING_WIDGET = "pending_widget"
        private const val WEATHER_TTL = 30 * 60_000L
        private const val WEATHER_RETRY = 5 * 60_000L
    }
}
