package pl.prosto.launcher

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast

/** Chwila przerwy przed otwarciem rozpraszacza: odliczanie, potem „Otwórz na N min”. */
class PauseActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val tickRunnable = Runnable { tick() }
    private var remaining = 0
    private lateinit var countdown: TextView
    private lateinit var openButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.edgeToEdge(this)
        setContentView(R.layout.activity_pause)
        Ui.applyInsets(findViewById(R.id.pauseRoot))

        val pkg = intent.getStringExtra(EXTRA_PKG)
        if (pkg == null) {
            finish()
            return
        }
        val key = intent.getStringExtra(EXTRA_KEY)
        val prefs = Prefs(this)

        findViewById<TextView>(R.id.pauseApp).text = intent.getStringExtra(EXTRA_LABEL) ?: labelOf(pkg)

        val usage = findViewById<TextView>(R.id.pauseUsage)
        Thread {
            val ms = try {
                Usage.today(applicationContext, pkg)
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                if (ms != null && ms >= 60_000 && !isDestroyed) {
                    usage.text = "Dziś już ${Usage.format(ms)} w tej aplikacji"
                    usage.visibility = View.VISIBLE
                }
            }
        }.start()

        countdown = findViewById(R.id.pauseCountdown)
        openButton = findViewById(R.id.pauseOpen)
        openButton.text = "Otwórz na ${prefs.graceMinutes} min"
        openButton.setOnClickListener {
            prefs.setGraceUntil(pkg, System.currentTimeMillis() + prefs.graceMinutes * 60_000L)
            val opened = if (key != null) Apps.launchKey(this, key) else launchPackage(pkg)
            if (!opened) Toast.makeText(this, "Nie udało się otworzyć aplikacji", Toast.LENGTH_SHORT).show()
            finish()
        }
        findViewById<Button>(R.id.pauseLeave).setOnClickListener { goHome() }

        remaining = prefs.pauseSeconds
        tick()
    }

    private fun tick() {
        if (remaining <= 0) {
            countdown.text = ""
            openButton.visibility = View.VISIBLE
            openButton.alpha = 0f
            openButton.animate().alpha(1f).setDuration(250).start()
            return
        }
        countdown.text = remaining.toString()
        remaining--
        handler.postDelayed(tickRunnable, 1_000)
    }

    private fun goHome() {
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    private fun launchPackage(pkg: String): Boolean {
        val launch = packageManager.getLaunchIntentForPackage(pkg) ?: return false
        return try {
            startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun labelOf(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = goHome()

    override fun onStart() {
        super.onStart()
        Updater.visibleScreens.incrementAndGet()
    }

    override fun onStop() {
        super.onStop()
        Updater.visibleScreens.decrementAndGet()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PKG = "pkg"
        const val EXTRA_KEY = "key"
        const val EXTRA_LABEL = "label"
    }
}
