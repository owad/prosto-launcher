package pl.prosto.launcher

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/** Wynik sesji PackageInstaller (aktualizacja Prosto). */
class UpdateReceiver : BroadcastReceiver() {

    @SuppressLint("UnsafeIntentLaunch") // intencja potwierdzenia pochodzi od PackageInstaller, odbiornik nie jest eksportowany
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_STATUS) return
        val prefs = Prefs(context)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Android chce potwierdzenia (np. Android 11 i starsze albo brak zgody na instalowanie).
                prefs.updateNeedsConfirm = true
                prefs.updateStatus = "Czeka na potwierdzenie: ${prefs.updateReadyName ?: "nowa wersja"}"
                val confirm = confirmIntent(intent)
                if (confirm != null && Updater.visibleScreens.get() > 0) {
                    try {
                        context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: Exception) {
                        // Zostaje napis na ekranie głównym — instalacja po dotknięciu.
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                // Zwykle proces i tak zostaje zamknięty przez system przed tym miejscem.
                Updater.refreshState(context)
            }
            else -> {
                val detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                prefs.updateStatus = failureText(status) + (if (detail.isNullOrBlank()) "" else " ($detail)")
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun confirmIntent(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        else intent.getParcelableExtra(Intent.EXTRA_INTENT)

    private fun failureText(status: Int): String = when (status) {
        PackageInstaller.STATUS_FAILURE_ABORTED -> "Instalację przerwano"
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "System zablokował instalację"
        PackageInstaller.STATUS_FAILURE_CONFLICT ->
            "Zainstalowana wersja ma inny podpis. Odinstaluj Prosto raz i zainstaluj wersję z wydań"
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Ta wersja nie pasuje do telefonu"
        PackageInstaller.STATUS_FAILURE_INVALID -> "Plik aktualizacji jest uszkodzony"
        PackageInstaller.STATUS_FAILURE_STORAGE -> "Za mało miejsca na instalację"
        else -> "Instalacja nie powiodła się"
    }

    companion object {
        const val ACTION_STATUS = "pl.prosto.launcher.UPDATE_STATUS"
    }
}
