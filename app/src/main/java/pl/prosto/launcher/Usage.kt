package pl.prosto.launcher

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import java.util.Calendar

/** Czas przed ekranem z UsageStatsManager (wymaga dostępu do danych o użyciu). */
object Usage {
    // Wartości stałych UsageEvents.Event (ACTIVITY_RESUMED/PAUSED/STOPPED) — działają też przed API 29.
    private const val RESUMED = 1
    private const val PAUSED = 2
    private const val STOPPED = 23

    @Suppress("DEPRECATION")
    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        if (mode == AppOpsManager.MODE_DEFAULT) {
            return context.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) ==
                PackageManager.PERMISSION_GRANTED
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /**
     * Czas na pierwszym planie od północy w ms (bez samego launchera).
     * Gdy [onlyPkg] jest podany — tylko ta aplikacja. Null, gdy brak dostępu.
     */
    fun today(context: Context, onlyPkg: String? = null): Long? {
        if (!hasAccess(context)) return null
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(start, now) ?: return null
        val event = UsageEvents.Event()
        val openSince = HashMap<String, Long>()
        val seen = HashSet<String>()
        val self = context.packageName
        var total = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg == self || (onlyPkg != null && pkg != onlyPkg)) continue
            val key = pkg + "/" + event.className
            when (event.eventType) {
                RESUMED -> openSince[key] = event.timeStamp
                PAUSED, STOPPED -> {
                    val since = openSince.remove(key)
                    if (since != null) {
                        total += event.timeStamp - since
                    } else if (event.eventType == PAUSED && key !in seen) {
                        total += event.timeStamp - start // otwarta jeszcze przed północą
                    }
                }
            }
            seen += key
        }
        openSince.values.maxOrNull()?.let { total += now - it }
        return total
    }

    fun format(ms: Long): String {
        val minutes = ms / 60_000
        return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
    }
}
