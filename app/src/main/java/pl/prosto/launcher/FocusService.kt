package pl.prosto.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityEvent

/**
 * Usługa dostępności: blokada ekranu (dwuklik), rozwijanie powiadomień (gest w dół)
 * i przerwa przed rozpraszaczem otwartym spoza launchera (np. z powiadomienia).
 * Dostaje tylko zdarzenia zmiany okna — nazwę pakietu na wierzchu, bez treści ekranu.
 */
class FocusService : AccessibilityService() {
    private var lastPkg: String? = null
    private var lastTrigger = 0L

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || !Mindful.shouldPause(this, pkg)) return
        val now = System.currentTimeMillis()
        if (pkg == lastPkg && now - lastTrigger < 3_000) return
        lastPkg = pkg
        lastTrigger = now
        startActivity(
            Intent(this, PauseActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(PauseActivity.EXTRA_PKG, pkg)
        )
    }

    fun lockScreen(): Boolean =
        Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)

    fun openNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    companion object {
        @Volatile
        var instance: FocusService? = null
            private set
    }
}
