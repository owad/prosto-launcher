package pl.prosto.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.view.View
import android.widget.Toast

/** Otwieranie aplikacji z chwilą przerwy przed „rozpraszaczami”. */
object Mindful {
    fun shouldPause(context: Context, pkg: String): Boolean {
        val prefs = Prefs(context)
        return pkg in prefs.distracting && System.currentTimeMillis() >= prefs.graceUntil(pkg)
    }

    fun open(activity: Activity, app: AppEntry, source: View?) {
        if (shouldPause(activity, app.pkg)) {
            activity.startActivity(
                Intent(activity, PauseActivity::class.java)
                    .putExtra(PauseActivity.EXTRA_PKG, app.pkg)
                    .putExtra(PauseActivity.EXTRA_KEY, app.key)
                    .putExtra(PauseActivity.EXTRA_LABEL, app.label)
            )
            return
        }
        val bounds = source?.let { v ->
            val location = IntArray(2)
            v.getLocationOnScreen(location)
            Rect(location[0], location[1], location[0] + v.width, location[1] + v.height)
        }
        if (!Apps.launch(activity, app, bounds)) {
            Toast.makeText(activity, "Nie udało się otworzyć: ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }
}
