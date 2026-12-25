package pl.prosto.launcher

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

/** Sprawdzanie aktualizacji co 12 h, gdy jest sieć (zadanie przeżywa restart telefonu). */
class UpdateJobService : JobService() {
    @Volatile
    private var worker: Thread? = null

    override fun onStartJob(params: JobParameters): Boolean {
        worker = Thread {
            try {
                Updater.runScheduled(applicationContext)
            } catch (e: Exception) {
                // Stan błędu zapisuje Updater; kolejna próba za 12 h.
            }
            jobFinished(params, false)
        }.also { it.start() }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        worker?.interrupt()
        return true // spróbuj ponownie później
    }

    companion object {
        private const val JOB_ID = 4201
        private const val PERIOD_MS = 12 * 60 * 60 * 1000L

        /** Planuje albo odwołuje zadanie zgodnie z ustawieniami. Bezpieczne do wołania przy każdym starcie. */
        @Suppress("DEPRECATION")
        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            val prefs = Prefs(context)
            if (prefs.updateMode == Updater.MODE_OFF || Updater.isDebugBuild(context)) {
                scheduler.cancel(JOB_ID)
                return
            }
            val network = if (prefs.updateWifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
            val pending = scheduler.getPendingJob(JOB_ID)
            // Ponowne zaplanowanie zeruje licznik okresu — rób to tylko przy zmianie ustawień.
            if (pending != null && pending.networkType == network && pending.intervalMillis == PERIOD_MS) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, UpdateJobService::class.java))
                .setRequiredNetworkType(network)
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build()
            scheduler.schedule(job)
        }
    }
}
