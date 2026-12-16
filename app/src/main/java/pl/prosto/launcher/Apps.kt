package pl.prosto.launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** Jedna aktywność startowa: aplikacja (także z profilu służbowego). */
class AppEntry(
    val key: String,
    val pkg: String,
    val cls: String,
    val user: UserHandle,
    val originalLabel: String,
    val label: String,
    val isWork: Boolean,
) {
    val searchKey: String = Apps.normalize(label)
}

object Apps {
    private val MARKS = Regex("\\p{Mn}+")

    /** Klucz trwały między uruchomieniami: pakiet/klasa#numer seryjny profilu. */
    fun keyOf(pkg: String, cls: String, serial: Long) = "$pkg/$cls#$serial"

    fun parseKey(key: String): Triple<String, String, Long>? {
        val slash = key.indexOf('/')
        val hash = key.lastIndexOf('#')
        if (slash <= 0 || hash <= slash) return null
        val serial = key.substring(hash + 1).toLongOrNull() ?: return null
        return Triple(key.substring(0, slash), key.substring(slash + 1, hash), serial)
    }

    fun load(context: Context): List<AppEntry> {
        val prefs = Prefs(context)
        val launcherApps = context.getSystemService(LauncherApps::class.java)
        val userManager = context.getSystemService(UserManager::class.java)
        val me = Process.myUserHandle()
        val out = ArrayList<AppEntry>()
        for (user in userManager.userProfiles) {
            val serial = userManager.getSerialNumberForUser(user)
            val activities = try {
                launcherApps.getActivityList(null, user)
            } catch (e: Exception) {
                emptyList()
            }
            for (info in activities) {
                val component = info.componentName
                val key = keyOf(component.packageName, component.className, serial)
                val original = info.label?.toString()?.trim().orEmpty().ifEmpty { component.packageName }
                out += AppEntry(
                    key = key,
                    pkg = component.packageName,
                    cls = component.className,
                    user = user,
                    originalLabel = original,
                    label = prefs.customLabel(key) ?: original,
                    isWork = user != me,
                )
            }
        }
        val collator = Collator.getInstance()
        out.sortWith { a, b -> collator.compare(a.label, b.label) }
        return out
    }

    fun launch(context: Context, app: AppEntry, bounds: Rect? = null): Boolean = try {
        context.getSystemService(LauncherApps::class.java)
            .startMainActivity(ComponentName(app.pkg, app.cls), app.user, bounds, null)
        true
    } catch (e: Exception) {
        false
    }

    fun launchKey(context: Context, key: String): Boolean {
        val (pkg, cls, serial) = parseKey(key) ?: return false
        val user = context.getSystemService(UserManager::class.java).getUserForSerialNumber(serial)
            ?: return false
        return try {
            context.getSystemService(LauncherApps::class.java)
                .startMainActivity(ComponentName(pkg, cls), user, null, null)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Małe litery bez polskich znaków: „Łódź” → „lodz”. */
    fun normalize(s: String): String {
        val lower = s.lowercase(Locale.ROOT).replace('ł', 'l')
        return Normalizer.normalize(lower, Normalizer.Form.NFD).replace(MARKS, "")
    }
}
