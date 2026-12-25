package pl.prosto.launcher

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Aktualizacje z wydań GitHub (owad/prosto-launcher). CI publikuje przy każdym pushu na main
 * wydanie `v<numer>` z plikami `prosto.apk` i `version.json`. Android sam pilnuje, żeby nowa
 * wersja była podpisana tym samym kluczem — inaczej instalacja kończy się błędem konfliktu.
 */
object Updater {
    const val MODE_OFF = 0
    const val MODE_ASK = 1
    const val MODE_AUTO = 2

    private const val REPO = "owad/prosto-launcher"
    private const val LATEST_URL = "https://github.com/$REPO/releases/latest/download/version.json"
    private const val DOWNLOAD_PREFIX = "https://github.com/$REPO/releases/download/"

    /**
     * Liczba widocznych ekranów Prosto (główny, ustawienia, przerwa). Przy zera instalujemy po cichu
     * (instalacja zamyka proces); powyżej zera wolno pokazać systemowe okno potwierdzenia.
     */
    val visibleScreens = AtomicInteger(0)

    class Release(
        val versionCode: Long,
        val versionName: String,
        val apkUrl: String,
        val sha256: String,
        val notes: String,
    )

    sealed class Outcome {
        object UpToDate : Outcome()
        class Ready(val versionName: String, val notes: String) : Outcome()
        class Failed(val message: String) : Outcome()
    }

    // ---------------------------------------------------------------- wersje

    @Suppress("DEPRECATION")
    fun installedVersionCode(context: Context): Long {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }

    @Suppress("DEPRECATION")
    fun installedVersionName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    /** Wersja testowa (debug) ma inny podpis niż wydania — nie aktualizujemy jej w tle. */
    fun isDebugBuild(context: Context): Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    fun silentInstallPossible(): Boolean = Build.VERSION.SDK_INT >= 31

    // ---------------------------------------------------------------- sprawdzanie i pobieranie

    fun fetchLatest(): Release {
        val json = JSONObject(Http.get(LATEST_URL))
        val apk = json.getString("apk")
        require(apk.startsWith(DOWNLOAD_PREFIX)) { "nieoczekiwany adres pliku" }
        return Release(
            versionCode = json.getLong("versionCode"),
            versionName = json.optString("versionName", "?"),
            apkUrl = apk,
            sha256 = json.getString("sha256").lowercase(Locale.ROOT),
            notes = json.optString("notes", ""),
        )
    }

    /** Sprawdza wydania i — jeśli jest nowsza wersja — pobiera ją. Zapisuje stan w ustawieniach. */
    fun checkAndPrepare(context: Context): Outcome {
        val prefs = Prefs(context)
        prefs.updateLastCheck = System.currentTimeMillis()
        val release = try {
            fetchLatest()
        } catch (e: Exception) {
            return failed(prefs, "Nie udało się sprawdzić (${describe(e)})")
        }
        if (release.versionCode <= installedVersionCode(context)) {
            clearReady(context)
            prefs.updateStatus = "Masz najnowszą wersję · sprawdzono ${now()}"
            return Outcome.UpToDate
        }
        try {
            val file = fileFor(context, release.versionCode)
            val ready = file.exists() && Http.sha256(file) == release.sha256
            if (!ready) {
                cleanDownloads(context, keep = null)
                val sha = Http.download(release.apkUrl, file)
                if (sha != release.sha256) {
                    file.delete()
                    return failed(prefs, "Pobrany plik ${release.versionName} jest uszkodzony (zła suma kontrolna)")
                }
            }
            cleanDownloads(context, keep = file)
        } catch (e: Exception) {
            return failed(prefs, "Nie udało się pobrać ${release.versionName} (${describe(e)})")
        }
        prefs.updateReadyCode = release.versionCode
        prefs.updateReadyName = release.versionName
        prefs.updateNeedsConfirm = false
        prefs.updateStatus = "Gotowa do instalacji: ${release.versionName}"
        return Outcome.Ready(release.versionName, release.notes)
    }

    /** Zadanie w tle (JobScheduler). */
    fun runScheduled(context: Context) {
        val prefs = Prefs(context)
        if (prefs.updateMode == MODE_OFF || isDebugBuild(context)) return
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        if (prefs.updateWifiOnly && connectivity.isActiveNetworkMetered) return
        val outcome = checkAndPrepare(context)
        if (outcome is Outcome.Ready && prefs.updateMode == MODE_AUTO && visibleScreens.get() == 0) installReady(context)
    }

    // ---------------------------------------------------------------- stan „gotowa do instalacji”

    private fun fileFor(context: Context, versionCode: Long): File {
        val dir = File(context.cacheDir, "updates")
        dir.mkdirs()
        return File(dir, "prosto-$versionCode.apk")
    }

    private fun cleanDownloads(context: Context, keep: File?) {
        File(context.cacheDir, "updates").listFiles()?.forEach { if (it != keep) it.delete() }
    }

    /** Nazwa pobranej, jeszcze niezainstalowanej wersji albo null. */
    fun readyName(context: Context): String? {
        val prefs = Prefs(context)
        val code = prefs.updateReadyCode
        if (code <= installedVersionCode(context) || !fileFor(context, code).exists()) return null
        return prefs.updateReadyName ?: "?"
    }

    fun clearReady(context: Context) {
        val prefs = Prefs(context)
        prefs.updateReadyCode = -1L
        prefs.updateReadyName = null
        prefs.updateNeedsConfirm = false
        cleanDownloads(context, keep = null)
    }

    /** Wywoływane przy starcie ekranów: po udanej aktualizacji sprząta i zapisuje komunikat. */
    fun refreshState(context: Context) {
        val prefs = Prefs(context)
        val code = prefs.updateReadyCode
        if (code > 0 && code <= installedVersionCode(context)) {
            clearReady(context)
            prefs.updateStatus = "Zaktualizowano do ${installedVersionName(context)} · ${now()}"
        }
    }

    // ---------------------------------------------------------------- instalacja

    /** Instaluje pobraną wersję. False, gdy nie ma czego instalować albo zapis sesji się nie udał. */
    fun installReady(context: Context): Boolean {
        val prefs = Prefs(context)
        val code = prefs.updateReadyCode
        val file = fileFor(context, code)
        if (code <= installedVersionCode(context) || !file.exists()) return false
        return try {
            install(context, file)
            true
        } catch (e: Exception) {
            failed(prefs, "Nie udało się rozpocząć instalacji (${describe(e)})")
            false
        }
    }

    private fun install(context: Context, file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= 31) {
            // Android 12+: aplikacja może zaktualizować samą siebie bez pytania (patrz manifest).
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            file.inputStream().use { input ->
                session.openWrite("prosto.apk", 0, file.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            val intent = Intent(context, UpdateReceiver::class.java).setAction(UpdateReceiver.ACTION_STATUS)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            session.commit(pending.intentSender)
        }
    }

    // ---------------------------------------------------------------- drobiazgi

    fun modeName(mode: Int): String = when (mode) {
        MODE_OFF -> "Wyłączone"
        MODE_ASK -> "Pobierz i zapytaj"
        else -> "Instaluj samodzielnie"
    }

    private fun failed(prefs: Prefs, message: String): Outcome.Failed {
        prefs.updateStatus = "$message · ${now()}"
        return Outcome.Failed(message)
    }

    private fun describe(e: Exception): String = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName

    private fun now(): String = SimpleDateFormat("d.MM, HH:mm", Locale.getDefault()).format(Date())
}
